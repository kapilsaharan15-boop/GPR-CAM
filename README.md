# GPS Camera Pro

A production-quality, fully native **Kotlin** Android app that stamps every photo with
GPS coordinates, altitude, accuracy, address, and a live date/time watermark — built with
CameraX, FusedLocationProviderClient, Hilt, Coroutines/Flow, and Material 3.

Package: `com.pepsi.gpscamera` · Min SDK 24 · Target SDK 34 · Architecture: MVVM

---

## 1. Project structure

```
app/src/main/java/com/pepsi/gpscamera/
├── GpsCameraApplication.kt        Hilt application entry point
├── di/AppModule.kt                Hilt providers (FusedLocationProviderClient, Context)
├── camera/CameraController.kt     CameraX wrapper: preview, capture, flash, zoom, focus, switch
├── location/
│   ├── LocationData.kt            Location + address models
│   ├── LocationRepository.kt      FusedLocationProviderClient → Flow<LocationData>
│   └── GeocoderHelper.kt          Reverse geocoding + connectivity check
├── storage/
│   ├── AppSettings.kt             Settings model + enums
│   ├── SettingsRepository.kt      Reads/observes the Settings screen's SharedPreferences
│   └── ImageStorageHelper.kt      Saves JPEGs via MediaStore + writes EXIF GPS tags
├── watermark/WatermarkEngine.kt   Draws the semi-transparent watermark panel onto the photo
├── ui/
│   ├── camera/                   MainActivity + CameraViewModel (the camera screen)
│   └── settings/                 SettingsActivity + SettingsFragment (PreferenceFragmentCompat)
└── utils/                        Constants, permission helpers, date/coordinate formatting
```

## 2. Features implemented

- **Camera (CameraX):** back/front switch, flash Auto/On/Off, tap-to-focus, pinch-to-zoom,
  high-resolution capture, configurable JPEG quality & resolution.
- **GPS (FusedLocationProviderClient, `PRIORITY_HIGH_ACCURACY`):** live lat/lng, altitude,
  horizontal accuracy, bearing, speed; capture is gated behind your configured accuracy
  threshold (default 10 m) with a "Capture Anyway" override.
- **Traffic-light GPS chip:** green / yellow / red based on live accuracy vs. threshold.
- **Address (Geocoder):** village/city/district/state/country/postal code when online;
  coordinates are always saved even with no internet.
- **Watermark:** date, time, coordinates, altitude, accuracy, bearing, speed, address,
  custom text and an optional logo — rounded semi-transparent panel, auto-wrapping,
  configurable position/color/font size.
- **Open in Google Maps:** tap the last-photo thumbnail to open that exact location in the
  Google Maps app (a plain `geo:` intent — no API key or SDK dependency required).
- **Settings:** date/time/coordinate format, watermark color/position/font size/logo,
  JPEG quality, image resolution, GPS accuracy threshold — all built on
  `androidx.preference`, persisted automatically, observed live by the camera screen.
- **Storage:** `Pictures/GPS Camera Pro/2026-07-12_22-35-42.jpg` via MediaStore (scoped
  storage safe on Android 10+), with real EXIF GPS tags written into the file.
- **Error handling:** GPS disabled prompt, weak-GPS dialog, no-internet fallback, denied
  permissions → rationale dialog with a deep link to app settings.

## 3. Before you build

Copy `local.properties.example` to `local.properties` in the project root and set your
Android SDK path:
```properties
sdk.dir=/path/to/your/Android/sdk
```
`local.properties` is git-ignored, so it's safe to keep machine-specific paths there.

No Google Maps API key is required — the app has no embedded map dependency. Location
is opened externally via a plain `geo:` intent to the Google Maps app (or whatever the
device offers as a handler), which needs no API key at all.

## 4. Opening the project

1. Android Studio (Koala/2024.1 or newer recommended).
2. **File → Open** → select the `GPSCameraPro` folder.
3. Let Gradle sync (it will download the Gradle 8.7 wrapper distribution and all
   dependencies listed in `app/build.gradle.kts` — CameraX 1.3.4, Play Services Location
   21.3.0, Hilt 2.51.1, androidx.preference, ExifInterface, etc.).

## 5. Building a Debug APK

**Android Studio:** Build → Build Bundle(s)/APK(s) → Build APK(s).
Output: `app/build/outputs/apk/debug/app-debug.apk`

**Command line:**
```bash
./gradlew assembleDebug
```

## 6. Building a signed Release APK

1. Generate a keystore (skip if you already have one):
   ```bash
   keytool -genkey -v -keystore release.jks -keyalg RSA -keysize 2048 \
     -validity 10000 -alias gpscamerapro
   ```
2. In `app/build.gradle.kts`, uncomment the `signingConfigs { create("release") { ... } }`
   block and point it at your keystore, or pass credentials via environment variables /
   `-P` Gradle properties so nothing sensitive is checked into source control.
3. Uncomment `signingConfig = signingConfigs.getByName("release")` inside the `release`
   build type.
4. Build:
   ```bash
   ./gradlew assembleRelease
   ```
   Output: `app/build/outputs/apk/release/app-release.apk`

   Or from Android Studio: **Build → Generate Signed Bundle / APK → APK** and follow the
   wizard with your keystore.

## 7. Permissions requested at runtime

`CAMERA`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `READ_MEDIA_IMAGES` (13+) /
`WRITE_EXTERNAL_STORAGE` (≤28), `POST_NOTIFICATIONS` (13+). Denials are handled with a
rationale dialog that links to the app's system settings page.

## 8. Known follow-ups (not included in this drop)

- Unit/instrumented tests are scaffolded (`testImplementation`/`androidTestImplementation`
  in `build.gradle.kts`) but no test classes are included yet.
- Front-camera flash is a no-op on devices without a front flash (CameraX handles this
  gracefully; the UI doesn't currently hide the button on such devices).
