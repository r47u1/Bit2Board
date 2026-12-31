# ProGuard / R8 rules for Bit2Board

# Keep JNI / Rust NativeEngine methods
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.r47u.bit2board.feature.ime.NativeEngine {
    *;
}

# Keep Activities, Services, and components launched by intent or reflection
-keep class com.r47u.bit2board.MainActivity { *; }
-keep class com.r47u.bit2board.feature.ime.Bit2BoardService { *; }
-keep class androidx.emoji2.emojipicker.BundledEmojiListLoader { *; }

# Keep Kotlinx Serialization data models
-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.SerializationKt

-keepclassmembers class * {
    *** Companion;
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.r47u.bit2board.common.model.** { *; }
-keep class com.r47u.bit2board.theme.** { *; }
-keep class com.r47u.bit2board.data.layout.** { *; }


# Keep TinyASR JNI bridge (native methods resolved by name)
-keep class com.r47u.bit2board.feature.ime.voice.tinyasr.OnDeviceTinyAsr { *; }
