# Keep readable stack traces in the in-app crash dialog
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# Referenced only from AndroidManifest meta-data
-keep class com.melodia.player.cast.CastOptionsProvider { *; }

-keep class fi.iki.elonen.** { *; }
-dontwarn fi.iki.elonen.**
-dontwarn org.slf4j.**
-dontwarn javax.annotation.**
