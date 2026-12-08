-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

-keepclassmembers class * implements kotlinx.serialization.Serializable {
    static final long serialVersionUID;
    private static final kotlinx.serialization.KSerializer Companion;
}

-keep @kotlinx.serialization.Serializable class com.keyif.tv.** { *; }
-keep @androidx.room.Entity class com.keyif.tv.data.local.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class kotlin.Metadata { *; }
-keep class com.keyif.tv.cloudstream.** { *; }
-keep class com.lagradost.** { *; }
-keepclassmembers class * extends com.lagradost.cloudstream3.plugins.BasePlugin { *; }
-keepclassmembers class * extends com.lagradost.cloudstream3.plugins.Plugin { *; }
-keepclassmembers class * extends com.lagradost.cloudstream3.MainAPI { *; }
-keepclassmembers class * extends com.lagradost.cloudstream3.utils.ExtractorApi { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class androidx.media3.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.jsoup.**
-dontwarn javax.naming.**
-dontwarn com.fasterxml.jackson.**

