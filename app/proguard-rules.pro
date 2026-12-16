# Keep readable stack traces in the in-app crash dialog
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# Referenced only from AndroidManifest meta-data
-keep class com.melodia.player.cast.CastOptionsProvider { *; }

-keep class fi.iki.elonen.** { *; }
-dontwarn fi.iki.elonen.**
-dontwarn org.slf4j.**
-dontwarn javax.annotation.**

# TagLib is called from native code through JNI
-keep class com.kyant.taglib.** { *; }
-dontwarn com.kyant.taglib.**
