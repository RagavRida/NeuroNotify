# NeuroNotify SDK ProGuard rules
# Keep all public SDK classes and their members
-keep class com.neuronotify.sdk.** { *; }
-keep class com.neuronotify.sdk.models.** { *; }

# Keep Gson serialization
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.google.gson.** { *; }
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
