package io.github.flymehelper.xposed

import android.app.Application
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.util.Log
import io.github.flymehelper.BuildConfig
import io.github.flymehelper.config.PrefsKeys
import io.github.flymehelper.xposed.hooks.AdBlockHook
import io.github.flymehelper.xposed.hooks.LauncherHook
import io.github.flymehelper.xposed.hooks.PackageInstallerHook
import io.github.flymehelper.xposed.hooks.SystemUiHook
import io.github.flymehelper.xposed.hooks.SystemUpdateHook
import io.github.flymehelper.xposed.hooks.ThemeCenterHook
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.HotReloadedParam
import io.github.libxposed.api.XposedModuleInterface.HotReloadingParam
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam

class FlymeHelperModule : XposedModule() {

    private val hooks: List<FeatureHook> = listOf(
        SystemUiHook(),
        PackageInstallerHook(),
        LauncherHook(),
        SystemUpdateHook(),
        AdBlockHook(),
        ThemeCenterHook(),
    )

    @Volatile
    private var lastPackageName: String? = null

    @Volatile
    private var isSystemServerProcess: Boolean = false

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        isSystemServerProcess = param.isSystemServer
        log(
            Log.INFO,
            HookContext.TAG,
            "Module loaded v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) in ${param.processName} | " +
                "framework=$frameworkName($frameworkVersion) api=$apiVersion"
        )
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (!param.isFirstPackage) return
        lastPackageName = param.packageName
        dispatchHooks(
            packageName = param.packageName,
            classLoader = param.classLoader,
            appInfo = param.applicationInfo,
        )
    }

    override fun onHotReloading(param: HotReloadingParam): Boolean {
        log(Log.INFO, HookContext.TAG, "Preparing hot reload for pkg=$lastPackageName")
        val state = Bundle().apply {
            putString("pkg", lastPackageName)
            putBoolean("sys", isSystemServerProcess)
        }
        param.setSavedInstanceState(state)
        return true
    }

    override fun onHotReloaded(param: HotReloadedParam) {
        val oldCount = param.oldHookHandles.size
        param.oldHookHandles.forEach { it.unhook() }
        val state = param.savedInstanceState as? Bundle
        val pkg = state?.getString("pkg")
        val isSys = state?.getBoolean("sys", false) ?: param.isSystemServer
        isSystemServerProcess = isSys
        lastPackageName = pkg
        log(
            Log.INFO,
            HookContext.TAG,
            "Hot reloaded in ${param.processName} (pkg=$pkg), unhooked $oldCount old hooks"
        )
        if (!pkg.isNullOrEmpty() && !isSys) {
            val app = currentApplicationOrNull()
            val cl = app?.classLoader
            val appInfo = app?.applicationInfo
            if (cl != null) {
                dispatchHooks(pkg, cl, appInfo)
            } else {
                log(Log.WARN, HookContext.TAG, "Hot reload: could not resolve ClassLoader for $pkg")
            }
        }
    }

    private fun dispatchHooks(
        packageName: String,
        classLoader: ClassLoader,
        appInfo: ApplicationInfo?,
    ) {
        val matched = hooks.filter { packageName in it.targetPackages }
        if (matched.isEmpty()) return

        val prefs = runCatching { getRemotePreferences(PrefsKeys.PREF_GROUP) }
            .onFailure { log(Log.WARN, HookContext.TAG, "RemotePreferences unavailable: ${it.message}") }
            .getOrNull()

        val ctx = HookContext(
            module = this,
            packageName = packageName,
            classLoader = classLoader,
            appInfo = appInfo,
            prefs = prefs,
        )

        for (hook in matched) {
            runCatching {
                ctx.logI("Initializing hook module: ${hook.name}")
                hook.onHook(ctx)
            }.onFailure {
                ctx.logE("FeatureHook ${hook.name} threw during initialization", it)
            }
        }
        ctx.logI("Finished dispatching ${matched.size} feature(s), total active hooks=${ctx.hookedCount()}")
    }

    private fun currentApplicationOrNull(): Application? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        at.getMethod("currentApplication").invoke(null) as? Application
    }.getOrNull()
}
