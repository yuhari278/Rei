# R8 rules for release builds. Libraries bring their own rules where they can
# (kotlinx.serialization, Room, Media3, OkHttp, Coil); these cover the rest.

# NewPipe Extractor runs YouTube's player JavaScript (to unlock stream URLs) with
# Mozilla Rhino, which finds much of its own code by name at runtime.
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**

# NewPipe Extractor itself: its services and parsers are looked up and built at runtime.
-keep class org.schabi.newpipe.extractor.** { *; }
-dontwarn org.schabi.newpipe.extractor.**

# Readable crash reports: keep file names and line numbers (names are still shortened).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
