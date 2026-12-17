# MC Phone Launcher

An open-source Android launcher for **Minecraft: Java Edition** — with offline
(local) accounts and a built-in **LAN server** that runs entirely on your phone.

> ⚠️ This project does **not** distribute any Minecraft files. Versions,
> libraries, assets and the server jar are downloaded directly from Mojang's
> official servers. You need a Java runtime on the device to actually play —
> see [Requirements](#requirements).

## Features

- 🎮 Version list straight from Mojang's official version manifest
  (`rd-132211` → latest releases & snapshots)
- 👤 **Offline accounts** — no Microsoft login, deterministic offline UUIDs
  (classic `OfflinePlayer:` MD5 format, compatible with AuthMe-style plugins)
- 📦 One-tap install: client jar + libraries + assets (SHA-1 verified)
- 🖥️ **LAN server hosting on-device** — pick a version, download its server
  jar, start/stop it from the app. Server files live only in the app's
  private storage (`/servers/<name>/`). Friends on the same Wi-Fi join via
  your phone's local IP shown in the notification.
- 📜 Live game-log view

## Requirements

- Android 8.0+ (API 26)
- **A Java runtime.** This build expects `java` on the PATH (e.g. Termux with
  `pkg install openjdk-17`, set `PREFIX`) or a Java home. Embedding an
  Android JRE (like MojoLauncher does) is on the roadmap.
- Without a JRE the app still installs versions and prepares LAN servers,
  but launching the game/server will report that Java is missing.

## Building

1. Install [Android Studio](https://developer.android.com/studio) (or the
   Android SDK + JDK 17 + Gradle 8.7 on the CLI).
2. Open this folder in Android Studio — it will sync and offer to create the
   Gradle wrapper. Or on the CLI: `gradle wrapper --gradle-version 8.7` then
   `./gradlew assembleDebug`.
3. The APK lands in `app/build/outputs/apk/debug/`.

## Using the LAN server

1. Pick a version in the Play section → tap **Download server jar**.
2. Open the folder `Android/data/com.yourname.mclauncher/files/servers/<name>/`
   and edit `eula.txt` → set `eula=true` (Mojang's EULA must be accepted by
   you, the user — the app never accepts it for you).
3. Tap **Start LAN server**. The notification shows the join IP.
4. Friends on the same Wi-Fi add the server in Minecraft multiplayer.
5. The server runs only while the phone allows it (wake lock is held while
   running); Android may kill it under memory pressure — it is a *temporary*
   LAN server, not a 24/7 host.

## Roadmap

- [ ] Embedded Android JRE (no Termux needed)
- [ ] Graphics translation (Zink/Mesa) + touch controls → actually render the game
- [ ] Microsoft login for online play
- [ ] Resource packs & modloader (Fabric/Forge) profiles
- [ ] Paper/Fabric server jars for the LAN server

## Legal

- Not affiliated with Mojang or Microsoft. "Minecraft" is a trademark of Mojang.
- Downloads come only from Mojang's official endpoints; you must comply with
  the [Minecraft EULA](https://www.minecraft.net/eula) and usage guidelines.
- Offline-mode play is intended for personal/LAN use. Respect Mojang's
  policies if you publish this project.
