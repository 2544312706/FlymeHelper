# libxposed API 102 rules
-dontwarn io.github.libxposed.annotation.**
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}

# DexKit JNI rules
-keep class org.luckypray.dexkit.** { *; }
-dontwarn org.luckypray.dexkit.**
