# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Preserve line numbers for debugging stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep all classes with native methods (JNI)
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep Clash core JNI bridge class
-keep class com.github.kr328.clash.core.** { *; }

# Keep AIDL-generated interfaces and stubs
-keep class com.github.kr328.clash.aidl.** { *; }
-keep class com.github.kr328.clash.callback.** { *; }
-keep class com.github.kr328.clash.service.IClash* { *; }
-keep class com.github.kr328.clash.service.IClash*Stub { *; }
-keep class com.github.kr328.clash.core.event.** { *; }
-keep class com.github.kr328.clash.core.model.** { *; }
-keep class com.github.kr328.clash.service.data.** { *; }

# Keep Room database entities and DAOs
-keep class com.github.kr328.clash.service.data.ClashProfileEntity { *; }
-keep class com.github.kr328.clash.service.data.ClashProfileProxyEntity { *; }
-keep class com.github.kr328.clash.service.data.ClashProfileDao { *; }
-keep class com.github.kr328.clash.service.data.ClashProfileProxyDao { *; }
-keep class com.github.kr328.clash.service.data.ClashDatabase { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }

# Keep kotlinx.serialization classes
-keepattributes *Annotation*
-keep class kotlinx.serialization.** { *; }
-keep class **$$serializer { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}

# Keep Service and Receiver classes (declared in manifest)
-keep class com.github.kr328.clash.service.ClashService { *; }
-keep class com.github.kr328.clash.service.TunService { *; }
-keep class com.github.kr328.clash.ClashStartService { *; }
-keep class com.github.kr328.clash.TileService { *; }
-keep class com.github.kr328.clash.BootCompleteReceiver { *; }
-keep class com.github.kr328.clash.MainActivity { *; }

# Keep Miuix UI library
-keep class top.yukonga.miuix.kmp.** { *; }

# Keep Compose runtime metadata
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**

# Keep Material icons
-keep class androidx.compose.material.icons.** { *; }

# Don't warn about missing optional classes
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.naming.**

# Optimization passes
-allowaccessmodification
-mergeinterfacesaggressively
