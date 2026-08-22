# Consumer ProGuard rules for the core module

# Keep all classes with native methods (JNI bridge)
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep all core classes (JNI bridge, serialization, events, models)
-keep class com.github.kr328.clash.core.** { *; }

# Keep kotlinx.serialization
-keepattributes *Annotation*
-keep class kotlinx.serialization.** { *; }
-keep class **$$serializer { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
