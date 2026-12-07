-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

-keepclassmembers class * implements kotlinx.serialization.Serializable {
    static final long serialVersionUID;
    private static final kotlinx.serialization.KSerializer Companion;
}

-keep @kotlinx.serialization.Serializable class com.keyif.tv.** { *; }
-keep @androidx.room.Entity class com.keyif.tv.data.local.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-dontwarn javax.naming.**

