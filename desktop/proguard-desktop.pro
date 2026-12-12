-dontobfuscate
-dontoptimize
-dontwarn **

-keepattributes *Annotation*,InnerClasses,Signature,Exceptions,SourceFile,LineNumberTable

-keep,includedescriptorclasses class com.bobbyesp.**$$serializer { *; }
-keepclassmembers class com.bobbyesp.** {
    *** Companion;
}
-keepclasseswithmembers class com.bobbyesp.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}

-keep class org.sqlite.** { *; }
-keep class org.jaudiotagger.** { *; }
-keep class com.sun.jna.** { *; }
-keep interface com.sun.jna.** { *; }
-keep class * extends com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class org.freedesktop.** { *; }
-keep class com.github.hypfvieh.** { *; }
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keep class coil3.** { *; }
