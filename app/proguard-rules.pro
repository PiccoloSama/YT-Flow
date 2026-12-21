# YT Flow release R8 / ProGuard rules
# Keeps readable open-source stack traces while allowing R8 to strip unused code and resources.

-dontobfuscate
-keepattributes SourceFile,LineNumberTable,Exceptions,InnerClasses,Signature,*Annotation*

# Strip verbose and debug logs from release binaries (keep warn/error and in-memory diagnostics).
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}

# Keep ViewModel no-arg constructors invoked reflectively by ViewModelProvider.
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    public <init>();
}

# NewPipeExtractor + nanojson + Rhino JS engine
-keep class org.schabi.newpipe.extractor.timeago.patterns.** { *; }
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class com.grack.nanojson.** { *; }
-keep class * extends org.schabi.newpipe.extractor.Extractor { *; }
-keep class * implements org.schabi.newpipe.extractor.Service { *; }

-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.JavaToJSONConverters
-dontwarn org.mozilla.javascript.tools.**
-keep class javax.script.** { *; }
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**

# Media3 DASH / HLS / OkHttp data source reflection safety
-keep class androidx.media3.exoplayer.dash.** { *; }
-keep class androidx.media3.exoplayer.hls.** { *; }
-keep class androidx.media3.datasource.okhttp.** { *; }

# Third-party optional dependencies & platform warnings
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.brotli.**
-dontwarn com.google.re2j.**
-keep class com.google.re2j.** { *; }
-dontwarn org.jsoup.helper.Re2jRegex
-dontwarn org.jsoup.helper.Re2jRegex$Re2jMatcher
-dontwarn javax.annotation.**
-dontwarn org.slf4j.**
-dontwarn java.beans.**
