# Keep R8 aggressive for minimal APK size and RAM footprint.
# Only preserve Android components referenced via manifest/reflection.
-keep class com.eyupfilan.velalauncher.VelaApp { *; }
-keep class com.eyupfilan.velalauncher.MainActivity { *; }
-dontwarn android.app.StatusBarManager
