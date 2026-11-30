# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Keep Room database, migrations, and generated implementations
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# Keep Kotlin Serialization & Coroutines metadata
-keepattributes *Annotation*,InnerClasses,Signature
-dontwarn kotlinx.coroutines.**

# Keep CameraX / Media3 / ML Kit reflection entry points
-keep class androidx.camera.** { *; }
-keep class androidx.media3.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.datatransport.**

