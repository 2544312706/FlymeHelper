package io.github.flymehelper.xposed

import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

interface FeatureHook {
    val name: String
    val targetPackages: Set<String>
    fun onHook(ctx: HookContext)
}

class HookContext(
    val module: XposedModule,
    val packageName: String,
    val classLoader: ClassLoader,
    val appInfo: ApplicationInfo?,
    val prefs: SharedPreferences?,
) {
    private val handles = CopyOnWriteArrayList<XposedInterface.HookHandle>()

    fun logI(msg: String) = module.log(Log.INFO, TAG, "[$packageName] $msg")
    fun logW(msg: String) = module.log(Log.WARN, TAG, "[$packageName] $msg")
    fun logE(msg: String, tr: Throwable? = null) {
        if (tr != null) module.log(Log.ERROR, TAG, "[$packageName] $msg", tr)
        else module.log(Log.ERROR, TAG, "[$packageName] $msg")
    }

    fun getBoolean(key: String, defValue: Boolean = false): Boolean =
        runCatching { prefs?.getBoolean(key, defValue) ?: defValue }.getOrDefault(defValue)

    fun getString(key: String, defValue: String = ""): String =
        runCatching { prefs?.getString(key, defValue) ?: defValue }.getOrDefault(defValue)

    fun getStringSet(key: String): Set<String> =
        runCatching { prefs?.getStringSet(key, emptySet()) ?: emptySet() }.getOrDefault(emptySet())

    fun findClassOrNull(name: String, cl: ClassLoader = classLoader): Class<*>? =
        runCatching { Class.forName(name, false, cl) }.getOrNull()

    fun hook(
        executable: Executable,
        priority: Int = XposedInterface.PRIORITY_DEFAULT,
        mode: XposedInterface.ExceptionMode = XposedInterface.ExceptionMode.PROTECTIVE,
        hooker: XposedInterface.Hooker,
    ): XposedInterface.HookHandle? = runCatching {
        val handle = module.hook(executable)
            .setPriority(priority)
            .setExceptionMode(mode)
            .intercept(hooker)
        handles.add(handle)
        handle
    }.onFailure {
        logE("Hook failed on ${executable.declaringClass.name}#${executable.name}", it)
    }.getOrNull()

    fun hookMethod(
        className: String,
        methodName: String,
        vararg paramTypes: Class<*>,
        hooker: XposedInterface.Hooker,
    ): XposedInterface.HookHandle? {
        val clazz = findClassOrNull(className) ?: run {
            logW("Class not found: $className (for #$methodName)")
            return null
        }
        val method = findMethodInHierarchy(clazz, methodName, *paramTypes) ?: run {
            logW("Method not found: $className#$methodName(${paramTypes.joinToString { it.simpleName }})")
            return null
        }
        return hook(method, hooker = hooker)
    }

    fun hookAllMethods(
        className: String,
        methodName: String,
        hooker: XposedInterface.Hooker,
    ): Int {
        val clazz = findClassOrNull(className) ?: run {
            logW("Class not found: $className (for all #$methodName)")
            return 0
        }
        return hookAllMethods(clazz, methodName, hooker)
    }

    fun hookAllMethods(
        clazz: Class<*>,
        methodName: String,
        hooker: XposedInterface.Hooker,
    ): Int {
        val methods = clazz.declaredMethods.filter { it.name == methodName }
        if (methods.isEmpty()) {
            logW("No declared method $methodName in ${clazz.name}")
            return 0
        }
        var count = 0
        for (m in methods) {
            if (hook(m, hooker = hooker) != null) count++
        }
        return count
    }

    fun hookAllConstructors(
        className: String,
        hooker: XposedInterface.Hooker,
    ): Int {
        val clazz = findClassOrNull(className) ?: run {
            logW("Class not found: $className (for constructors)")
            return 0
        }
        return hookAllConstructors(clazz, hooker)
    }

    fun hookAllConstructors(
        clazz: Class<*>,
        hooker: XposedInterface.Hooker,
    ): Int {
        var count = 0
        for (c: Constructor<*> in clazz.declaredConstructors) {
            if (hook(c, hooker = hooker) != null) count++
        }
        return count
    }

    fun hookBefore(
        executable: Executable,
        action: (XposedInterface.Chain) -> Unit,
    ): XposedInterface.HookHandle? = hook(executable) { chain ->
        action(chain)
        chain.proceed()
    }

    fun hookAfter(
        executable: Executable,
        action: (XposedInterface.Chain, Any?) -> Unit,
    ): XposedInterface.HookHandle? = hook(executable) { chain ->
        val res = chain.proceed()
        action(chain, res)
        res
    }

    fun hookReturnConstant(
        executable: Executable,
        value: Any?,
        enabledCheck: () -> Boolean = { true },
    ): XposedInterface.HookHandle? = hook(executable) { chain ->
        if (enabledCheck()) value else chain.proceed()
    }

    fun hookedCount(): Int = handles.size

    companion object {
        const val TAG = "FlymeHelper"

        private val MISSING = Any()
        private val fieldCache = ConcurrentHashMap<Class<*>, ConcurrentHashMap<String, Any>>()
        private val noArgMethodCache = ConcurrentHashMap<Class<*>, ConcurrentHashMap<String, Any>>()
        private val methodCache = ConcurrentHashMap<MethodKey, Any>()

        private data class MethodKey(
            val clazz: Class<*>,
            val name: String,
            val paramTypes: List<Class<*>>,
        )

        fun findMethodInHierarchy(
            clazz: Class<*>,
            name: String,
            vararg paramTypes: Class<*>,
        ): Method? {
            if (paramTypes.isEmpty()) {
                val cached = noArgMethodCache[clazz]?.get(name)
                if (cached != null) return cached as? Method
                val found = lookupMethodInHierarchy(clazz, name)
                noArgMethodCache.computeIfAbsent(clazz) { ConcurrentHashMap() }
                    .putIfAbsent(name, found ?: MISSING)
                return found
            }
            val key = MethodKey(clazz, name, paramTypes.toList())
            val cached = methodCache[key]
            if (cached != null) return cached as? Method
            val found = lookupMethodInHierarchy(clazz, name, *paramTypes)
            methodCache.putIfAbsent(key, found ?: MISSING)
            return found
        }

        private fun lookupMethodInHierarchy(
            clazz: Class<*>,
            name: String,
            vararg paramTypes: Class<*>,
        ): Method? {
            var cur: Class<*>? = clazz
            while (cur != null) {
                try {
                    return cur.getDeclaredMethod(name, *paramTypes).apply { isAccessible = true }
                } catch (_: NoSuchMethodException) {
                    cur = cur.superclass
                }
            }
            return null
        }

        fun findFieldInHierarchy(clazz: Class<*>, name: String): Field? {
            val cached = fieldCache[clazz]?.get(name)
            if (cached != null) return cached as? Field
            var cur: Class<*>? = clazz
            var found: Field? = null
            while (cur != null) {
                try {
                    found = cur.getDeclaredField(name).apply { isAccessible = true }
                    break
                } catch (_: NoSuchFieldException) {
                    cur = cur.superclass
                }
            }
            fieldCache.computeIfAbsent(clazz) { ConcurrentHashMap() }
                .putIfAbsent(name, found ?: MISSING)
            return found
        }

        @Suppress("UNCHECKED_CAST")
        fun <T> getField(obj: Any, fieldName: String): T? = runCatching {
            findFieldInHierarchy(obj.javaClass, fieldName)?.get(obj) as? T
        }.getOrNull()

        fun setField(obj: Any, fieldName: String, value: Any?): Boolean = runCatching {
            val f = findFieldInHierarchy(obj.javaClass, fieldName) ?: return false
            f.set(obj, value)
            true
        }.getOrDefault(false)

        fun callMethod(obj: Any, methodName: String, vararg args: Any?): Any? = runCatching {
            if (args.isEmpty()) {
                val target = findMethodInHierarchy(obj.javaClass, methodName) ?: return null
                return target.invoke(obj)
            }
            if (args.all { it != null }) {
                val exactTypes = Array<Class<*>>(args.size) { i -> args[i]!!.javaClass }
                val exact = findMethodInHierarchy(obj.javaClass, methodName, *exactTypes)
                if (exact != null) {
                    return exact.invoke(obj, *args)
                }
            }
            val methods = obj.javaClass.methods.filter {
                it.name == methodName && it.parameterCount == args.size
            }.ifEmpty {
                generateSequence<Class<*>>(obj.javaClass) { it.superclass }
                    .flatMap { it.declaredMethods.asSequence() }
                    .filter { it.name == methodName && it.parameterCount == args.size }
                    .toList()
            }
            val target = methods.firstOrNull { m ->
                m.parameterTypes.indices.all { i ->
                    val arg = args[i]
                    arg == null || isAssignable(m.parameterTypes[i], arg.javaClass)
                }
            } ?: return null
            target.isAccessible = true
            target.invoke(obj, *args)
        }.getOrNull()

        private fun isAssignable(paramType: Class<*>, argType: Class<*>): Boolean {
            if (paramType.isAssignableFrom(argType)) return true
            if (!paramType.isPrimitive) return false
            return when (paramType) {
                java.lang.Boolean.TYPE -> argType == java.lang.Boolean::class.java
                java.lang.Integer.TYPE -> argType == java.lang.Integer::class.java
                java.lang.Long.TYPE -> argType == java.lang.Long::class.java
                java.lang.Float.TYPE -> argType == java.lang.Float::class.java
                java.lang.Double.TYPE -> argType == java.lang.Double::class.java
                java.lang.Byte.TYPE -> argType == java.lang.Byte::class.java
                java.lang.Short.TYPE -> argType == java.lang.Short::class.java
                java.lang.Character.TYPE -> argType == java.lang.Character::class.java
                else -> false
            }
        }
    }
}
