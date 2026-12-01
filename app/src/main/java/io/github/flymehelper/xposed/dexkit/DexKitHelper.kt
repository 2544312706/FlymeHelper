package io.github.flymehelper.xposed.dexkit

import io.github.flymehelper.BuildConfig
import io.github.flymehelper.xposed.HookContext
import org.json.JSONObject
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.MethodData
import java.io.File
import java.lang.reflect.Method

object DexKitHelper {

    @Volatile
    private var nativeLoaded = false

    private fun ensureNativeLoaded(ctx: HookContext): Boolean {
        if (nativeLoaded) return true
        synchronized(this) {
            if (nativeLoaded) return true
            val loadedStd = runCatching {
                System.loadLibrary("dexkit")
                true
            }.getOrDefault(false)
            if (loadedStd) {
                nativeLoaded = true
                return true
            }
            val nativeDir = runCatching { ctx.module.moduleApplicationInfo.nativeLibraryDir }.getOrNull()
            if (!nativeDir.isNullOrEmpty()) {
                val soFile = File(nativeDir, "libdexkit.so")
                if (soFile.exists()) {
                    val ok = runCatching {
                        System.load(soFile.absolutePath)
                        true
                    }.onFailure {
                        ctx.logE("Failed to load ${soFile.absolutePath}", it)
                    }.getOrDefault(false)
                    if (ok) {
                        nativeLoaded = true
                        return true
                    }
                }
            }
            ctx.logE("Unable to load libdexkit.so")
            return false
        }
    }

    /**
     * Resolves cached obfuscated descriptors for a target package, or runs DexKit once per target APK update.
     */
    fun resolveWithCache(
        ctx: HookContext,
        cacheName: String,
        finder: (DexKitBridge) -> Map<String, String>,
    ): Map<String, String> {
        val appInfo = ctx.appInfo ?: return emptyMap()
        val apkPath = appInfo.sourceDir ?: return emptyMap()
        val apkFile = File(apkPath)
        val fingerprint = "${BuildConfig.VERSION_CODE}:${apkFile.length()}:${apkFile.lastModified()}"

        val cacheFile = resolveCacheFile(appInfo.dataDir, cacheName)
        if (cacheFile != null && cacheFile.exists()) {
            val cached: Map<String, String>? = runCatching {
                val json = JSONObject(cacheFile.readText())
                if (json.optString("_fp") == fingerprint) {
                    val data = json.optJSONObject("data")
                    buildMap<String, String> {
                        if (data != null) {
                            val keys = data.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                put(k, data.optString(k))
                            }
                        }
                    }
                } else null
            }.getOrNull()
            if (cached != null) {
                ctx.logI("DexKit cache hit for $cacheName (${cached.size} entries)")
                return cached
            }
        }

        if (!ensureNativeLoaded(ctx)) return emptyMap()

        val result = runCatching {
            DexKitBridge.create(apkPath).use { bridge ->
                finder(bridge)
            }
        }.onFailure {
            ctx.logE("DexKit scan failed for $cacheName", it)
        }.getOrDefault(emptyMap())

        if (cacheFile != null && result.isNotEmpty()) {
            runCatching {
                cacheFile.parentFile?.mkdirs()
                val root = JSONObject().apply {
                    put("_fp", fingerprint)
                    val data = JSONObject()
                    result.forEach { (k, v) -> data.put(k, v) }
                    put("data", data)
                }
                cacheFile.writeText(root.toString())
                ctx.logI("DexKit scan saved cache for $cacheName (${result.size} entries)")
            }.onFailure {
                ctx.logW("DexKit cache write skipped (${it.message})")
            }
        }
        return result
    }

    /**
     * Encodes a DexKit MethodData as "className|methodName|paramType1,paramType2".
     */
    fun encodeMethod(m: MethodData): String {
        val params = m.paramTypeNames.joinToString(",")
        return "${m.className}|${m.methodName}|$params"
    }

    /**
     * Resolves an encoded method descriptor back to a Java Method on the given ClassLoader.
     */
    fun decodeMethod(encoded: String?, cl: ClassLoader): Method? {
        if (encoded.isNullOrBlank()) return null
        val parts = encoded.split("|", limit = 3)
        if (parts.size < 2) return null
        val className = parts[0]
        val methodName = parts[1]
        val paramPart = parts.getOrNull(2).orEmpty()
        val clazz = runCatching { Class.forName(className, false, cl) }.getOrNull() ?: return null
        val paramTypes = if (paramPart.isEmpty()) {
            emptyArray()
        } else {
            paramPart.split(",").map { loadType(it, cl) ?: return null }.toTypedArray()
        }
        return HookContext.findMethodInHierarchy(clazz, methodName, *paramTypes)
    }

    private fun loadType(name: String, cl: ClassLoader): Class<*>? = when (name) {
        "boolean" -> Boolean::class.javaPrimitiveType
        "byte" -> Byte::class.javaPrimitiveType
        "char" -> Char::class.javaPrimitiveType
        "short" -> Short::class.javaPrimitiveType
        "int" -> Int::class.javaPrimitiveType
        "long" -> Long::class.javaPrimitiveType
        "float" -> Float::class.javaPrimitiveType
        "double" -> Double::class.javaPrimitiveType
        "void" -> Void.TYPE
        else -> {
            if (name.endsWith("[]")) {
                val base = name.removeSuffix("[]")
                val arrName = when (base) {
                    "boolean" -> "[Z"
                    "byte" -> "[B"
                    "char" -> "[C"
                    "short" -> "[S"
                    "int" -> "[I"
                    "long" -> "[J"
                    "float" -> "[F"
                    "double" -> "[D"
                    else -> "[L$base;"
                }
                runCatching { Class.forName(arrName, false, cl) }.getOrNull()
            } else {
                runCatching { Class.forName(name, false, cl) }.getOrNull()
            }
        }
    }

    private fun resolveCacheFile(dataDir: String?, cacheName: String): File? {
        if (dataDir.isNullOrEmpty()) return null
        val dir = File(dataDir, "code_cache/flyme_helper_dexkit")
        return File(dir, "$cacheName.json")
    }
}
