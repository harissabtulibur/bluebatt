# BlueBatt

Aplikasi Android (Kotlin) untuk melihat persentase baterai perangkat Bluetooth (Headset/TWS/Speaker, Keyboard, Mouse, Gamepad) secara realtime dan mengetes keyboard Bluetooth secara floating.

- **Package Name:** `com.harissabtulibur.bluebatt`
- **Author:** `harissabtulibur`
- **Auto Versioning:** `versionCode = github.run_number`, `versionName = 1.0.{run_number}`

## Cara Build Otomatis di GitHub

1. Push seluruh isi folder project Android ini ke branch `main` repository GitHub Anda.
2. GitHub Actions (`.github/workflows/build.yml`) akan berjalan otomatis:
   - Setup Java 17 & Gradle 8.7
   - Menjalankan `./gradlew assembleDebug`
   - Mengubah nama APK menjadi `BlueBatt-v1.0.{run_number}.apk`
   - Mengunggah Artifact dan membuat GitHub Release otomatis dengan tag `v1.0.{run_number}`.
