package io.github.flymehelper.xposed.hooks

import android.app.Activity
import android.os.Bundle
import io.github.flymehelper.config.PrefsKeys
import io.github.flymehelper.xposed.FeatureHook
import io.github.flymehelper.xposed.HookContext
import io.github.flymehelper.xposed.dexkit.DexKitHelper
import io.github.flymehelper.xposed.hooks.AdBlockHook.Companion.applyCommonMeizuAdHooks
import io.github.flymehelper.xposed.hooks.AdBlockHook.Companion.hookReturnNull
import io.github.flymehelper.xposed.hooks.AdBlockHook.Companion.putCommonMeizuAdMethods

/**
 * Ad-blocking and UI cleanup for CustomizeCenter (com.meizu.customizecenter).
 * Strictly limited to blocking splash, interstitial, feed, and mediation ads.
 */
class ThemeCenterHook : FeatureHook {
    override val name = "ThemeCenterAdBlock"
    override val targetPackages = setOf("com.meizu.customizecenter")

    override fun onHook(ctx: HookContext) {
        val enabledCheck: () -> Boolean = {
            ctx.getBoolean(PrefsKeys.ENABLE_THEME_CENTER_AD_BLOCK) ||
                ctx.getBoolean(PrefsKeys.ENABLE_GLOBAL_AD_BLOCK)
        }

        val map = DexKitHelper.resolveWithCache(ctx, "customizecenter_ad_v1") { bridge ->
            buildMap {
                putCommonMeizuAdMethods(bridge)

                val myAdCls = "com.meizu.customizecenter.manager.utilshelper.adhelper.MyAdManager"
                bridge.findMethod {
                    matcher {
                        declaredClass(myAdCls)
                        paramCount = 0
                        returnType = "void"
                        usingStrings("initAdSdk", "25356367350745")
                    }
                }.firstOrNull()?.let { put("myAdInit", DexKitHelper.encodeMethod(it)) }

                bridge.findMethod {
                    matcher {
                        declaredClass(myAdCls)
                        usingStrings("ad_request_event")
                    }
                }.firstOrNull()?.let { put("myAdNative", DexKitHelper.encodeMethod(it)) }

                bridge.findMethod {
                    matcher {
                        declaredClass(myAdCls)
                        invokeMethods {
                            add {
                                declaredClass("com.meizu.advertise.admediation.api.AdMediationManager")
                                name = "feedAdLoader"
                            }
                        }
                    }
                }.firstOrNull()?.let { put("myAdFeed", DexKitHelper.encodeMethod(it)) }

                bridge.findMethod {
                    matcher {
                        declaredClass(myAdCls)
                        invokeMethods {
                            add {
                                declaredClass("com.meizu.advertise.admediation.api.AdMediationManager")
                                name = "interactionAdLoader"
                            }
                        }
                    }
                }.firstOrNull()?.let { put("myAdInterstitial", DexKitHelper.encodeMethod(it)) }
            }
        }

        applyCommonMeizuAdHooks(ctx, map, enabledCheck)

        hookReturnNull(ctx, map["myAdInit"], "myAdInit", enabledCheck)
        hookReturnNull(ctx, map["myAdNative"], "myAdNative", enabledCheck)
        hookReturnNull(ctx, map["myAdFeed"], "myAdFeed", enabledCheck)
        hookReturnNull(ctx, map["myAdInterstitial"], "myAdInterstitial", enabledCheck)

        // Skip splash ad activity
        ctx.hookMethod(
            "com.meizu.customizecenter.frame.activity.StartAppAdActivity",
            "onCreate",
            Bundle::class.java,
        ) { chain ->
            val res = chain.proceed()
            if (enabledCheck()) {
                (chain.thisObject as? Activity)?.finish()
                ctx.logI("Auto-dismissed CustomizeCenter StartAppAdActivity")
            }
            res
        }

        // Unobfuscated lockscreen library ad manager
        ctx.findClassOrNull("com.meizu.net.lockscreenlibrary.manager.utilshelper.MyAdManager")?.let { cls ->
            for (methodName in listOf("initAd", "getAdData", "getAdDataFromNet")) {
                ctx.hookAllMethods(cls, methodName) { chain ->
                    if (enabledCheck()) null else chain.proceed()
                }
            }
        }
    }
}
