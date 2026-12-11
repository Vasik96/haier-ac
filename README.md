# Haier AC

A fast, native Android app for controlling Haier air conditioners connected to the **hOn** cloud, built with Jetpack Compose and Material 3 Expressive.

> **Unofficial.** This project is not affiliated with, endorsed by or supported by Haier or the hOn app. It talks to the same cloud service as the official app, which can change at any time.

## Screenshots

<p align="center">
  <img src="docs/main_ui.png" alt="Controls" height="545">
  &nbsp;&nbsp;
  <img src="docs/appliance_settings.png" alt="Appliance settings" height="545">
</p>

<p align="center"><sub>Illustration screenshots. The app contains more screens and features; they aren't shown here because they would reveal personal information (account email, serial number, MAC address).</sub></p>

## Features

- **Instant start:** the last known state appears right away, then refreshes in the background.
- **Live updates** over MQTT: changes made with the remote or another app show up within seconds.
- **Power, mode, target temperature and fan speed.**
- **Airflow:** vertical and horizontal swing, or one of five fixed louver positions.
- **Eco Pilot:** off, avoid people, or follow people.
- **Features:** Turbo, Quiet, Sleep, Eco, UV, 10 °C frost guard and the display light, depending on the model.
- **Schedules:** turn on, turn off, or both, once, every day or on chosen days.
- **Maintenance:** Self clean and Steri-Clean 56 °C, with warnings before starting.
- **Firmware updates** from the hOn cloud.
- **Appliance info:** model, serial number, MAC address and firmware version.
- **Rename** appliances; the new name is synced with the hOn app.
- **Multiple appliances:** switch between air conditioners.
- **Appearance:** light, dark or system theme, and Material You dynamic colors.
- **Languages:** English and Czech.

## Requirements

- Android 15 or newer.
- A hOn account with an air conditioner already added to it.

The app doesn't add new appliances yet. Its **Add device** button opens the official hOn app for that. Changing the Wi-Fi network also needs the hOn app, because the unit has to be paired again locally.

## Install

Download the APK from [Releases](../../releases) and open it on your phone. You may need to allow installing apps from your browser or file manager.

## Privacy

- Your email and password are stored only on the device.
- The password is encrypted with a key that never leaves the Android Keystore.
- The app talks only to the hOn servers. It has no analytics, ads or servers of its own.

## Building

```sh
./gradlew assembleRelease   # app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest # unit tests
```

Use Android Studio with a recent AGP, JDK 17 or newer, and the Android SDK 37.

## Credits

The hOn protocol is based on the work of these open-source projects:

- [pyhOn](https://github.com/Andre0512/pyhOn): commands and parameters.
- [gvigroux/hon](https://github.com/gvigroux/hon): the current login flow.
- [hon-revived](https://github.com/mmalolepszy/hon-revived): newer API details.
