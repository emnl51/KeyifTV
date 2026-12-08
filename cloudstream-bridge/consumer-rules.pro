# Preserve CloudStream compatibility API surface and plugin entrypoints across R8/ProGuard shrinking.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations

-keep class kotlin.Metadata { *; }
-keep class com.lagradost.cloudstream3.** { *; }
-keep interface com.lagradost.cloudstream3.** { *; }
-keep enum com.lagradost.cloudstream3.** { *; }

-keep class * extends com.lagradost.cloudstream3.plugins.BasePlugin { *; }
-keep class * extends com.lagradost.cloudstream3.plugins.Plugin { *; }
-keep class * extends com.lagradost.cloudstream3.MainAPI { *; }
-keep class * extends com.lagradost.cloudstream3.utils.ExtractorApi { *; }
-keep @com.lagradost.cloudstream3.plugins.CloudstreamPlugin class * { *; }

-keep class com.lagradost.nicehttp.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keepclassmembers class * {
    @com.fasterxml.jackson.annotation.* <fields>;
    @com.fasterxml.jackson.annotation.* <methods>;
}
-keep class com.keyif.tv.cloudstream.** { *; }

-dontwarn com.lagradost.**
-dontwarn org.jsoup.**
-dontwarn com.fasterxml.jackson.**
