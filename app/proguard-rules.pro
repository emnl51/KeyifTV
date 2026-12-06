-keepattributes *Annotation*
-keepclassmembers class * implements kotlinx.serialization.Serializable {
    static final long serialVersionUID;
    private static final kotlinx.serialization.KSerializer Companion;
}
-keep class com.keyif.tv.data.remote.** { *; }
-keep class com.keyif.tv.data.local.** { *; }
