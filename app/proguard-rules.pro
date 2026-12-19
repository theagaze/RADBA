# RADBA release rules.
# Keep the ADB stack: libadb/sun-security/Conscrypt rely on reflection and
# JNI-visible names.
-keep class com.github.muntashirakon.adb.** { *; }
-keep class com.github.muntashirakon.sunsecurity.** { *; }
-keep class org.conscrypt.** { *; }
-dontwarn org.conscrypt.**
-keep class com.radba.remoto.scrcpy.** { *; }
