# Consumer ProGuard rules for the service module

# Keep AIDL-generated interfaces and stubs
-keep class com.github.kr328.clash.callback.** { *; }
-keep class com.github.kr328.clash.service.IClash* { *; }
-keep class com.github.kr328.clash.service.IClash*Stub { *; }
-keep class com.github.kr328.clash.core.event.** { *; }
-keep class com.github.kr328.clash.core.model.** { *; }
-keep class com.github.kr328.clash.service.data.** { *; }

# Keep Room database classes
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }

# Keep Service classes
-keep class com.github.kr328.clash.service.ClashService { *; }
-keep class com.github.kr328.clash.service.TunService { *; }

# Keep kotlinx.serialization
-keepattributes *Annotation*
-keep class kotlinx.serialization.** { *; }
-keep class **$$serializer { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
