# Keep JNA runtime hooks and UniFFI native interface/callback contracts under R8 Full Mode
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep interface dev.boxvi.android.core.UniffiLib { *; }
-keep interface dev.boxvi.android.core.IntegrityCheckingUniffiLib { *; }
-keep class dev.boxvi.android.core.RustBuffer* { *; }
-keep class dev.boxvi.android.core.ForeignBytes* { *; }
-keep class dev.boxvi.android.core.UniffiRustCallStatus* { *; }
-keep class dev.boxvi.android.core.UniffiForeignFuture* { *; }
-keep class dev.boxvi.android.core.UniffiVTableCallbackInterface* { *; }
-keep class dev.boxvi.android.core.UniffiCallbackInterface* { *; }
-keep interface dev.boxvi.android.core.AssistantStreamCallback { *; }
-keep class * implements dev.boxvi.android.core.AssistantStreamCallback { *; }
-keep class * implements com.sun.jna.Callback { *; }
-dontwarn com.sun.jna.**
-dontwarn java.awt.**
-dontwarn javax.naming.**
-dontwarn org.slf4j.**

# Keep kotlinx.serialization serializers used in AppPrefs (UserWatchAddon, ContinueWatchingEntry)
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class dev.boxvi.android.data.UserWatchAddon$$serializer { *; }
-keep,includedescriptorclasses class dev.boxvi.android.data.ContinueWatchingEntry$$serializer { *; }
-keepclassmembers class dev.boxvi.android.data.UserWatchAddon { *** Companion; }
-keepclassmembers class dev.boxvi.android.data.ContinueWatchingEntry { *** Companion; }
