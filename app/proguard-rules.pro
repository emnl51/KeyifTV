-keepattributes *Annotation*
-keepclassmembers class * implements kotlinx.serialization.Serializable {
    static final long serialVersionUID;
    private static final kotlinx.serialization.KSerializer Companion;
}
-keep class com.cinandro.tv.data.remote.** { *; }
-keep class com.cinandro.tv.data.local.** { *; }
-keep class com.cinandro.tv.plugin.api.** { *; }
