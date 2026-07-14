# Keep CameraX
-keep class androidx.camera.** { *; }

# Keep Hilt generated code
-keep class dagger.hilt.** { *; }
-keep class * extends dagger.hilt.android.HiltAndroidApp

# Keep data classes used with reflection / DataStore
-keep class com.pepsi.gpscamera.location.LocationData { *; }
-keep class com.pepsi.gpscamera.storage.AppSettings { *; }

# Google Play services
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.android.gms.**
