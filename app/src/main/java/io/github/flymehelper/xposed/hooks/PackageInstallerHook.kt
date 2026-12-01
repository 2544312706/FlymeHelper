package io.github.flymehelper.xposed.hooks

import android.os.Bundle
import io.github.flymehelper.config.PrefsKeys
import io.github.flymehelper.xposed.FeatureHook
import io.github.flymehelper.xposed.HookContext
import io.github.flymehelper.xposed.dexkit.DexKitHelper
import java.lang.reflect.Modifier

class PackageInstallerHook : FeatureHook {
    override val name = "PackageInstaller"
    override val targetPackages = setOf("com.android.packageinstaller")

    private val inInstallStart = ThreadLocal.withInitial { false }

    override fun onHook(ctx: HookContext) {
        // Scope native installer switch strictly to InstallStart#onCreate so uninstall toast/dialogs stay intact
        ctx.hookMethod(
            "com.android.packageinstaller.InstallStart",
            "onCreate",
            Bundle::class.java,
        ) { chain ->
            if (!ctx.getBoolean(PrefsKeys.ENABLE_NATIVE_INSTALLER)) {
                return@hookMethod chain.proceed()
            }
            inInstallStart.set(true)
            try {
                chain.proceed()
            } finally {
                inInstallStart.set(false)
            }
        }

        // Known Flyme 12.7 class path first; fall back to DexKit if jarjar prefix changes in future updates
        val directClass = ctx.findClassOrNull(
            "com.meizu.flyme.openidsdk.com.meizu.safe.security.utils.PermissionUtils",
        )
        val targetMethod = directClass?.let {
            HookContext.findMethodInHierarchy(it, "isCtsRunning")
        } ?: findIsCtsRunningWithDexKit(ctx)

        if (targetMethod != null) {
            ctx.hook(targetMethod) { chain ->
                if (ctx.getBoolean(PrefsKeys.ENABLE_NATIVE_INSTALLER) && inInstallStart.get() == true) {
                    true
                } else {
                    chain.proceed()
                }
            }
            ctx.logI("Hooked native installer switch: ${targetMethod.declaringClass.name}#${targetMethod.name}")
        } else {
            ctx.logW("Could not locate isCtsRunning method in PackageInstaller")
        }
    }

    private fun findIsCtsRunningWithDexKit(ctx: HookContext) =
        DexKitHelper.resolveWithCache(ctx, "packageinstaller_v1") { bridge ->
            val found = bridge.findMethod {
                matcher {
                    modifiers = Modifier.PUBLIC or Modifier.STATIC
                    returnType = "boolean"
                    paramCount = 0
                    usingStrings("persist.sys.cts_state")
                }
            }.firstOrNull()
            if (found != null) mapOf("isCtsRunning" to DexKitHelper.encodeMethod(found)) else emptyMap()
        }["isCtsRunning"]?.let { DexKitHelper.decodeMethod(it, ctx.classLoader) }
}
