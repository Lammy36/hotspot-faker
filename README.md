# Hotspot Faker

Hotspot Faker starts Android's real **local-only hotspot** so nearby devices can
connect to it. Android generates the network name and password; the app can show,
copy, share, and save those credentials as local presets.

This app cannot spoof an IP/MAC address or set a custom hotspot name/password.
Local-only hotspots do not provide internet access, and Android or the device
manufacturer may disallow starting one while another hotspot/tethering mode is
active. Presets are saved on the device as credential snapshots and cannot be
applied to a newly started hotspot.

## Build and run

Open this project in Android Studio, allow Gradle sync, and run the `app`
configuration on an Android device with Wi-Fi support (Android 8.0/API 26 or
newer). Grant the requested nearby Wi-Fi permission when prompted. The app must
remain open while the local-only hotspot is in use; stopping the hotspot or
closing the app releases it.

The project uses Android Gradle Plugin 8.7.3, Kotlin 2.0.21, and compile SDK 35.

## Download the APK

The [Build Android APK workflow](https://github.com/Lammy36/hotspot-faker/actions/workflows/build-apk.yml)
produces an installable debug APK. Open the latest successful run and download
the `hotspot-faker-debug-apk` artifact. On the phone, open the downloaded APK
and approve installation when Android prompts you.
