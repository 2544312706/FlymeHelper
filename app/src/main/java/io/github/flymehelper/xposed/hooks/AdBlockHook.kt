package io.github.flymehelper.xposed.hooks

import android.content.Context
import android.webkit.WebView
import io.github.flymehelper.config.PrefsKeys
import io.github.flymehelper.xposed.FeatureHook
import io.github.flymehelper.xposed.HookContext
import io.github.flymehelper.xposed.dexkit.DexKitHelper
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.concurrent.CountDownLatch

class AdBlockHook : FeatureHook {
    override val name = "AdBlock"
    override val targetPackages = setOf(
        "com.android.browser",
        "com.meizu.flyme.weather",
    )

    override fun onHook(ctx: HookContext) {
        when (ctx.packageName) {
            "com.android.browser" -> hookBrowser(ctx)
            "com.meizu.flyme.weather" -> hookWeather(ctx)
        }
    }

    private fun isBrowserAdBlockOn(ctx: HookContext): Boolean =
        ctx.getBoolean(PrefsKeys.ENABLE_BROWSER_AD_BLOCK) || ctx.getBoolean(PrefsKeys.ENABLE_GLOBAL_AD_BLOCK)

    private fun isWeatherAdBlockOn(ctx: HookContext): Boolean =
        ctx.getBoolean(PrefsKeys.ENABLE_WEATHER_AD_BLOCK) || ctx.getBoolean(PrefsKeys.ENABLE_GLOBAL_AD_BLOCK)

    private fun hookBrowser(ctx: HookContext) {
        val map = DexKitHelper.resolveWithCache(ctx, "browser_ad_v2") { bridge ->
            buildMap {
                putCommonMeizuAdMethods(bridge)

                // BrowserUtils#isMeiZu18()
                bridge.findMethod {
                    searchPackages("com.android.browser")
                    matcher {
                        modifiers = Modifier.PUBLIC or Modifier.STATIC
                        returnType = "boolean"
                        paramCount = 0
                        usingStrings("meizu18", "2181", "meizu18Pro", "2191")
                    }
                }.firstOrNull()?.let { put("browserIsMz18", DexKitHelper.encodeMethod(it)) }

                // SplashAdManager#g(Intent) -> boolean
                bridge.findMethod {
                    searchPackages("com.android.browser")
                    matcher {
                        modifiers = Modifier.STATIC
                        returnType = "boolean"
                        paramTypes("android.content.Intent")
                        usingStrings("disable_splash_ad", "开屏广告开关", "没有缓存数据")
                    }
                }.firstOrNull()?.let { put("splashGate", DexKitHelper.encodeMethod(it)) }

                // SearchResultAdManager (outer class contains "updateResult searchUrl:")
                val searchAdClass = bridge.findClass {
                    searchPackages("com.android.browser")
                    matcher {
                        usingStrings("SearchResultAdManager", "updateResult searchUrl:")
                    }
                }.firstOrNull()
                if (searchAdClass != null) {
                    put("searchAdClass", searchAdClass.name)
                    searchAdClass.findMethod {
                        matcher {
                            returnType = "void"
                            paramTypes("java.lang.String", "java.lang.String")
                        }
                    }.firstOrNull()?.let { put("searchAdReq", DexKitHelper.encodeMethod(it)) }
                    searchAdClass.findMethod {
                        matcher {
                            returnType = "boolean"
                            paramCount = 0
                            name = "isSearchResultOk"
                        }
                    }.firstOrNull()?.let { put("searchAdOk", DexKitHelper.encodeMethod(it)) }
                }

                // NewsAdManagerImpl#getAdInfos & getAdInfosFromCache
                val newsAdClass = bridge.findClass {
                    searchPackages("com.meizu.flyme.media.news")
                    matcher {
                        usingStrings("NewsAdManager", "223385ff-d761-4d61-a38b-4a448740d5d7")
                    }
                }.firstOrNull()
                if (newsAdClass != null) {
                    newsAdClass.findMethod {
                        matcher {
                            paramTypes("int", "int")
                            usingStrings("getAdInfoByPos, adPos is unknown")
                        }
                    }.firstOrNull()?.let { put("newsAdObservable", DexKitHelper.encodeMethod(it)) }
                    newsAdClass.findMethod {
                        matcher {
                            paramTypes("int", "int")
                            returnType = "java.util.List"
                        }
                    }.firstOrNull()?.let { put("newsAdCache", DexKitHelper.encodeMethod(it)) }
                }
            }
        }

        val check: () -> Boolean = { isBrowserAdBlockOn(ctx) }
        applyCommonMeizuAdHooks(ctx, map, check)

        hookReturnTrue(ctx, map["browserIsMz18"], "browserIsMz18", check)
        hookReturnFalse(ctx, map["splashGate"], "splashGate", check)
        hookReturnNull(ctx, map["searchAdReq"], "searchAdReq", check)
        hookReturnFalse(ctx, map["searchAdOk"], "searchAdOk", check)

        DexKitHelper.decodeMethod(map["newsAdCache"], ctx.classLoader)?.let { m ->
            ctx.hook(m) { chain ->
                if (check()) Collections.emptyList<Any>() else chain.proceed()
            }
            ctx.logI("Hooked browser newsAdCache: ${m.declaringClass.name}#${m.name}")
        }

        DexKitHelper.decodeMethod(map["newsAdObservable"], ctx.classLoader)?.let { m ->
            val justMethodLazy = lazy(LazyThreadSafetyMode.PUBLICATION) {
                ctx.findClassOrNull("io.reactivex.Observable")?.let {
                    HookContext.findMethodInHierarchy(it, "just", Any::class.java)
                }
            }
            ctx.hook(m) { chain ->
                if (check()) {
                    val justMethod = justMethodLazy.value
                    if (justMethod != null) {
                        return@hook justMethod.invoke(null, Collections.emptyList<Any>())
                    }
                }
                chain.proceed()
            }
            ctx.logI("Hooked browser newsAdObservable: ${m.declaringClass.name}#${m.name}")
        }
    }

    private fun hookWeather(ctx: HookContext) {
        val map = DexKitHelper.resolveWithCache(ctx, "weather_ad_v1") { bridge ->
            buildMap {
                putCommonMeizuAdMethods(bridge)

                // Weather 18-series no-ad device check (com.hy.weather.mz.util.d#a)
                bridge.findMethod {
                    searchPackages("com.hy.weather.mz.util")
                    matcher {
                        modifiers = Modifier.PUBLIC or Modifier.STATIC
                        returnType = "boolean"
                        paramCount = 0
                        usingStrings("meizu18", "meizu18pro", "m2181", "m2191")
                    }
                }.firstOrNull()?.let { put("weatherIsMz18", DexKitHelper.encodeMethod(it)) }

                // Persisted high-device flag reader (y2.a#m(Context) -> boolean)
                bridge.findMethod {
                    matcher {
                        returnType = "boolean"
                        paramTypes("android.content.Context")
                        declaredClass {
                            usingStrings("is_high_device_key", "ad_switch_key", "news_switch_key")
                        }
                        usingStrings("is_high_device_key")
                    }
                }.firstOrNull()?.let { put("highDeviceSp", DexKitHelper.encodeMethod(it)) }

                // WeatherFeatureManager#f(WeatherFeature) -> boolean
                bridge.findMethod {
                    matcher {
                        declaredClass("com.hy.weather.mz.feature.WeatherFeatureManager")
                        paramTypes("com.hy.weather.mz.feature.WeatherFeature")
                        returnType = "boolean"
                    }
                }.firstOrNull()?.let { put("featureCheck", DexKitHelper.encodeMethod(it)) }

                // AdHelper#m (loadAd) & AdHelper#i (getAllAdConfig)
                bridge.findMethod {
                    matcher {
                        declaredClass("com.hy.weather.mz.advertise.AdHelper")
                        usingStrings("loadAd return, something is null")
                    }
                }.firstOrNull()?.let { put("adHelperLoad", DexKitHelper.encodeMethod(it)) }

                bridge.findMethod {
                    matcher {
                        declaredClass("com.hy.weather.mz.advertise.AdHelper")
                        paramCount = 0
                        usingStrings("sp_all_ad_config_json")
                    }
                }.firstOrNull()?.let { put("adHelperConfig", DexKitHelper.encodeMethod(it)) }

                // SplashAd freq / gate class (com.hy.weather.mz.advertise.b)
                bridge.findMethod {
                    searchPackages("com.hy.weather.mz.advertise")
                    matcher {
                        returnType = "boolean"
                        usingStrings(", canLoadAd result = ", ", frequency = ")
                    }
                }.firstOrNull()?.let { put("canLoadAd", DexKitHelper.encodeMethod(it)) }

                // SplashAdActivity launchers O(Context) & P(Fragment)
                bridge.findMethod {
                    matcher {
                        declaredClass("com.hy.weather.mz.modules.splashAd.SplashAdActivity")
                        modifiers = Modifier.STATIC
                        paramTypes("android.content.Context")
                        returnType = "void"
                    }
                }.firstOrNull()?.let { put("splashStartCtx", DexKitHelper.encodeMethod(it)) }

                bridge.findMethod {
                    matcher {
                        declaredClass("com.hy.weather.mz.modules.splashAd.SplashAdActivity")
                        modifiers = Modifier.STATIC
                        paramTypes("androidx.fragment.app.Fragment")
                        returnType = "void"
                        usingStrings("FOR_RESULT")
                    }
                }.firstOrNull()?.let { put("splashStartFrag", DexKitHelper.encodeMethod(it)) }

                // WeatherInfoRepository forecast articles
                bridge.findMethod {
                    matcher {
                        declaredClass("com.hy.weather.mz.cityWeather.WeatherInfoRepository")
                        paramTypes("android.content.Context")
                        usingStrings("From Cache WeatherForecast ArticleEntityBean is null")
                    }
                }.firstOrNull()?.let { put("forecastCache", DexKitHelper.encodeMethod(it)) }

                bridge.findMethod {
                    matcher {
                        declaredClass("com.hy.weather.mz.cityWeather.WeatherInfoRepository")
                        paramTypes("android.content.Context")
                        usingStrings("From Server WeatherForecast ArticleEntityBean is null")
                    }
                }.firstOrNull()?.let { put("forecastServer", DexKitHelper.encodeMethod(it)) }

                // NewsFullManager obfuscated methods
                val nfm = "com.meizu.flyme.media.news.lite.NewsFullManager"
                bridge.findMethod {
                    matcher {
                        declaredClass(nfm)
                        usingStrings("doFetchMeizuAdData: adIdList is null!")
                    }
                }.firstOrNull()?.let { put("nfmMeizuAd", DexKitHelper.encodeMethod(it)) }

                bridge.findMethod {
                    matcher {
                        declaredClass(nfm)
                        usingStrings("fetchAdData: adIdList is null!")
                    }
                }.firstOrNull()?.let { put("nfmFetchAd", DexKitHelper.encodeMethod(it)) }

                bridge.findMethod {
                    matcher {
                        declaredClass(nfm)
                        usingStrings("fetchArticles: data is null!")
                    }
                }.firstOrNull()?.let { put("nfmArticles", DexKitHelper.encodeMethod(it)) }

                bridge.findMethod {
                    matcher {
                        declaredClass(nfm)
                        usingStrings("requestCardArticles: fetch next page=%d, tryCount=%d")
                    }
                }.firstOrNull()?.let { put("nfmRetry", DexKitHelper.encodeMethod(it)) }

                bridge.findMethod {
                    matcher {
                        declaredClass(nfm)
                        usingStrings("fetchManualArticles", "hasMoreManual")
                    }
                }.firstOrNull()?.let { put("nfmManual", DexKitHelper.encodeMethod(it)) }

                bridge.findMethod {
                    matcher {
                        declaredClass(nfm)
                        usingStrings("fetchSmallVideos: data is null!")
                    }
                }.firstOrNull()?.let { put("nfmVideos", DexKitHelper.encodeMethod(it)) }

                bridge.findMethod {
                    matcher {
                        declaredClass(nfm)
                        usingStrings("hasMoreTopic")
                    }
                }.firstOrNull()?.let { put("nfmTopics", DexKitHelper.encodeMethod(it)) }

                bridge.findMethod {
                    matcher {
                        declaredClass(nfm)
                        usingStrings("getNormalArticlesFromCache expect=%d real=%d")
                    }
                }.firstOrNull()?.let { put("nfmCached", DexKitHelper.encodeMethod(it)) }
            }
        }

        val check: () -> Boolean = { isWeatherAdBlockOn(ctx) }
        applyCommonMeizuAdHooks(ctx, map, check)

        hookReturnTrue(ctx, map["weatherIsMz18"], "weatherIsMz18", check)
        hookReturnTrue(ctx, map["highDeviceSp"], "highDeviceSp", check)
        hookReturnNull(ctx, map["adHelperLoad"], "adHelperLoad", check)
        hookReturnNull(ctx, map["adHelperConfig"], "adHelperConfig", check)
        hookReturnFalse(ctx, map["canLoadAd"], "canLoadAd", check)
        hookReturnNull(ctx, map["splashStartCtx"], "splashStartCtx", check)
        hookReturnNull(ctx, map["splashStartFrag"], "splashStartFrag", check)
        hookReturnNull(ctx, map["forecastCache"], "forecastCache", check)
        hookReturnNull(ctx, map["forecastServer"], "forecastServer", check)

        // Block WeatherFeature ad/news flags cleanly
        val blockedFeatures = setOf(
            "AD", "SHOW_SPLASH", "DETAIL_AD", "NEWS_LITE", "NEWS_SDK",
            "DETAIL_NEWS", "HOME_FORECAST", "PUSH_AD", "PERSONALIZATION",
        )
        DexKitHelper.decodeMethod(map["featureCheck"], ctx.classLoader)?.let { m ->
            ctx.hook(m) { chain ->
                if (check()) {
                    val feature = chain.getArg(0) as? Enum<*>
                    if (feature != null && feature.name in blockedFeatures) {
                        return@hook false
                    }
                }
                chain.proceed()
            }
            ctx.logI("Hooked WeatherFeatureManager: ${m.declaringClass.name}#${m.name}")
        }

        // NewsFullManager: countDown any CountDownLatch arg before returning to avoid 4s await stall
        for ((key, latchIndex) in listOf("nfmMeizuAd" to 3, "nfmFetchAd" to 1)) {
            DexKitHelper.decodeMethod(map[key], ctx.classLoader)?.let { m ->
                ctx.hook(m) { chain ->
                    if (check()) {
                        if (chain.args.size > latchIndex) {
                            (chain.getArg(latchIndex) as? CountDownLatch)?.countDown()
                        }
                        return@hook null
                    }
                    chain.proceed()
                }
                ctx.logI("Hooked $key (latch-safe): ${m.declaringClass.name}#${m.name}")
            }
        }

        for (key in listOf("nfmArticles", "nfmRetry", "nfmManual", "nfmVideos", "nfmTopics")) {
            hookReturnFalse(ctx, map[key], key, check)
        }
        DexKitHelper.decodeMethod(map["nfmCached"], ctx.classLoader)?.let { m ->
            ctx.hook(m) { chain ->
                if (check()) ArrayList<Any>() else chain.proceed()
            }
        }
    }

    companion object {
        fun MutableMap<String, String>.putCommonMeizuAdMethods(bridge: DexKitBridge) {
            // 1. Meizu base ad SDK DeviceUtils#is18Device
            bridge.findMethod {
                matcher {
                    modifiers = Modifier.PUBLIC or Modifier.STATIC
                    returnType = "boolean"
                    paramCount = 0
                    usingStrings("m1910", "m1810", "meizu 18 pro", "m181q", "m191q")
                    declaredClass {
                        usingStrings("ro.meizu.product.model")
                    }
                }
            }.firstOrNull()?.let { put("baseIs18Device", DexKitHelper.encodeMethod(it)) }

            // 2. Meizu AdMediation SDK is18Device (returns true -> triggers clean onError callback without blocking)
            bridge.findMethod {
                matcher {
                    modifiers = Modifier.PUBLIC or Modifier.STATIC
                    returnType = "boolean"
                    paramCount = 0
                    usingStrings("ro.vendor.meizu.carrier.model", "m1910", "m1810", "m181q", "m191q")
                }
            }.firstOrNull()?.let { put("mediationIs18Device", DexKitHelper.encodeMethod(it)) }
        }

        fun applyCommonMeizuAdHooks(
            ctx: HookContext,
            map: Map<String, String>,
            enabledCheck: () -> Boolean,
        ) {
            hookReturnTrue(ctx, map["baseIs18Device"], "baseIs18Device", enabledCheck)
            hookReturnTrue(ctx, map["mediationIs18Device"], "mediationIs18Device", enabledCheck)

            // Unobfuscated WebView JS ad bridges
            ctx.findClassOrNull("com.meizu.advertise.api.SimpleJsAdBridge")?.let { clazz ->
                runCatching {
                    val ctor = clazz.getDeclaredConstructor(Context::class.java, WebView::class.java)
                    ctx.hook(ctor) { chain ->
                        val res = chain.proceed()
                        if (enabledCheck()) {
                            HookContext.getField<WebView>(chain.thisObject, "mWebView")
                                ?.removeJavascriptInterface("mzAd")
                        }
                        res
                    }
                }
            }
            ctx.findClassOrNull("com.meizu.advertise.api.JsAdBridge")?.let { clazz ->
                for (name in listOf("mzAdCall", "call")) {
                    ctx.hookAllMethods(clazz, name) { chain ->
                        if (enabledCheck()) null else chain.proceed()
                    }
                }
            }
            ctx.findClassOrNull("com.meizu.advertise.api.AdView")?.let { clazz ->
                ctx.hookAllMethods(clazz, "load") { chain ->
                    if (enabledCheck()) chain.thisObject else chain.proceed()
                }
            }
        }

        fun hookReturnTrue(ctx: HookContext, encoded: String?, label: String, enabledCheck: () -> Boolean) {
            DexKitHelper.decodeMethod(encoded, ctx.classLoader)?.let { m ->
                ctx.hook(m) { chain -> if (enabledCheck()) true else chain.proceed() }
                ctx.logI("Hooked $label -> true: ${m.declaringClass.name}#${m.name}")
            }
        }

        fun hookReturnFalse(ctx: HookContext, encoded: String?, label: String, enabledCheck: () -> Boolean) {
            DexKitHelper.decodeMethod(encoded, ctx.classLoader)?.let { m ->
                ctx.hook(m) { chain -> if (enabledCheck()) false else chain.proceed() }
                ctx.logI("Hooked $label -> false: ${m.declaringClass.name}#${m.name}")
            }
        }

        fun hookReturnNull(ctx: HookContext, encoded: String?, label: String, enabledCheck: () -> Boolean) {
            DexKitHelper.decodeMethod(encoded, ctx.classLoader)?.let { m ->
                ctx.hook(m) { chain -> if (enabledCheck()) null else chain.proceed() }
                ctx.logI("Hooked $label -> null: ${m.declaringClass.name}#${m.name}")
            }
        }
    }
}
