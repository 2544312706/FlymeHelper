package io.github.flymehelper.xposed.hooks

import android.app.Activity
import android.os.Bundle
import io.github.flymehelper.config.PrefsKeys
import io.github.flymehelper.xposed.FeatureHook
import io.github.flymehelper.xposed.HookContext
import io.github.flymehelper.xposed.dexkit.DexKitHelper
import java.lang.reflect.Modifier

class SystemUpdateHook : FeatureHook {
    override val name = "SystemUpdate"
    override val targetPackages = setOf("com.meizu.flyme.update")

    override fun onHook(ctx: HookContext) {
        val map = DexKitHelper.resolveWithCache(ctx, "mzupdate_v1") { bridge ->
            buildMap {
                // 1. Central JSON response parser (a4.c#i(JSONObject) -> model.h)
                bridge.findMethod {
                    matcher {
                        modifiers = Modifier.PUBLIC or Modifier.STATIC
                        paramTypes("com.alibaba.fastjson.JSONObject")
                        declaredClass {
                            usingStrings("fw_upgrade_check", "fw_upgrade_switch_check")
                        }
                    }
                }.firstOrNull()?.let { put("parseResponse", DexKitHelper.encodeMethod(it)) }

                // 2. Local cached UpdateFirmware getter (a4.d#d() -> UpdateFirmware) controls Settings badge
                bridge.findMethod {
                    matcher {
                        returnType = "com.meizu.flyme.update.model.UpdateFirmware"
                        paramCount = 0
                        declaredClass {
                            usingStrings(
                                "key_check_new_upgrade_firmware_cache",
                                "key_check_current_firmware_cache",
                            )
                        }
                    }
                }.firstOrNull()?.let { put("getCachedFirmware", DexKitHelper.encodeMethod(it)) }

                // 3. NotificationBuilder#notify method (returns boolean, params int & NotificationBuilder$Builder)
                bridge.findMethod {
                    matcher {
                        returnType = "boolean"
                        paramTypes(
                            "int",
                            "com.meizu.flyme.update.notification.NotificationBuilder\$Builder",
                        )
                        declaredClass("com.meizu.flyme.update.notification.NotificationBuilder")
                    }
                }.firstOrNull()?.let { put("notifyUpdate", DexKitHelper.encodeMethod(it)) }
            }
        }

        // Hook 1: Response parser -> supports capturing OTA URL & seamlessly blocking update without infinite loading spinner
        DexKitHelper.decodeMethod(map["parseResponse"], ctx.classLoader)?.let { method ->
            ctx.hook(method) { chain ->
                val result = chain.proceed() ?: return@hook null
                val capture = ctx.getBoolean(PrefsKeys.CAPTURE_UPDATE_URL)
                val block = ctx.getBoolean(PrefsKeys.BLOCK_SYSTEM_UPDATE)

                if (capture) {
                    val upgrade = HookContext.getField<Any>(result, "upgradeFirmware")
                    val current = HookContext.getField<Any>(result, "currentFimware")
                    logFirmwareInfo(ctx, "UpgradeOTA", upgrade)
                    logFirmwareInfo(ctx, "CurrentOTA", current)
                }

                if (block) {
                    HookContext.setField(result, "upgradeFirmware", null)
                    ctx.logI("Blocked OTA upgradeFirmware in response parser")
                }
                result
            }
            ctx.logI("Hooked OTA response parser: ${method.declaringClass.name}#${method.name}")
        } ?: ctx.logW("DexKit did not locate OTA response parser")

        // Hook 2: Clear cached UpdateFirmware -> removes Settings red badge & cached update prompt
        DexKitHelper.decodeMethod(map["getCachedFirmware"], ctx.classLoader)?.let { method ->
            ctx.hook(method) { chain ->
                if (ctx.getBoolean(PrefsKeys.BLOCK_SYSTEM_UPDATE)) null else chain.proceed()
            }
            ctx.logI("Hooked cached UpdateFirmware getter: ${method.declaringClass.name}#${method.name}")
        }

        // Hook 3: Suppress update notifications via NotificationBuilder
        DexKitHelper.decodeMethod(map["notifyUpdate"], ctx.classLoader)?.let { method ->
            ctx.hook(method) { chain ->
                if (ctx.getBoolean(PrefsKeys.BLOCK_SYSTEM_UPDATE)) false else chain.proceed()
            }
            ctx.logI("Hooked NotificationBuilder notify: ${method.declaringClass.name}#${method.name}")
        }

        // Hook 4: Dismiss overnight auto-update countdown confirmation dialog (does NOT touch manual local update.zip)
        ctx.hookMethod(
            "com.meizu.flyme.update.activity.AutoUpdateConfirmActivity",
            "onCreate",
            Bundle::class.java,
        ) { chain ->
            val res = chain.proceed()
            if (ctx.getBoolean(PrefsKeys.BLOCK_SYSTEM_UPDATE)) {
                (chain.thisObject as? Activity)?.finish()
                ctx.logI("Auto-dismissed AutoUpdateConfirmActivity")
            }
            res
        }
    }

    private fun logFirmwareInfo(ctx: HookContext, label: String, fw: Any?) {
        if (fw == null) return
        val version = HookContext.callMethod(fw, "getSystemVersion") as? String ?: return
        val url = HookContext.callMethod(fw, "getUpdateUrl") as? String ?: ""
        val size = HookContext.callMethod(fw, "getFileSize") as? String ?: ""
        val date = HookContext.callMethod(fw, "getReleaseDate") as? String ?: ""
        val digest = HookContext.callMethod(fw, "getDigest") as? String ?: ""
        if (url.isNotEmpty()) {
            ctx.logI("[$label] version=$version | size=$size | date=$date | digest=$digest | url=$url")
        }
    }
}
