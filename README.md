# MC Phone Launcher

An open-source Android launcher for **Minecraft: Java Edition** — with offline
(local) accounts, Microsoft login, and a built-in **LAN server** that runs
entirely on your phone.

> ⚠️ This project does **not** distribute any Minecraft files. Versions,
> libraries, assets and server jars are downloaded directly from Mojang's and
> PaperMC's official servers. You need a Java runtime on the device to
> actually play or host — see [Requirements](#requirements).

## Features

- 🎮 Version list straight from Mojang's official version manifest
  (`rd-132211` → latest releases & snapshots)
- 👤 **Offline accounts** — no Microsoft login, deterministic offline UUIDs
  (classic `OfflinePlayer:` MD5 format, compatible with AuthMe-style plugins)
- ⭐ **Microsoft login** — full device-code OAuth → XBL → XSTS → Minecraft
  session chain for real online accounts (see [setup](#microsoft-login-setup))
- 💾 Multi-account store — saved accounts, one-tap switching
- 📦 One-tap install: client jar + libraries + assets, SHA-1 verified,
  parallel asset downloads
- 🖥️ **LAN server hosting on-device** — vanilla (any version) or **Paper**
  (latest build, one tap). Server files live only in the app's private
  storage. Friends on the same Wi-Fi join via your phone's local IP
  (tap it to copy). A phone-friendly `server.properties`
  (`online-mode=false`, short view distance) is generated automatically.
- 🎨 Material 3 interface — tabs, cards, live progress, day/night theme

## Requirements

- Android 8.0+ (API 26)
- **A Java runtime.** This build expects `java` from Termux
  (`pkg install openjdk-17`), or set a path in Settings → Java runtime.
  Embedding an Android JRE (like MojoLauncher does) is on the roadmap.
- Without a JRE the app still installs versions and prepares LAN servers,
  but launching will report that Java is missing.

## Microsoft login setup

Microsoft login uses the OAuth **device code flow** and needs your own Azure
app registration (free):

1. <https://portal.azure.com> → **App registrations** → New registration.
2. Set **Supported account types** to "Accounts in any organizational
   directory and personal Microsoft accounts".
3. Under **Authentication**, enable **Allow public client flows**.
4. Under **API permissions**, add a delegated permission for
   **Xbox Live sign in** (XboxLive.signin) — or leave default scopes and
   request them at runtime (the app requests `XboxLive.signin
   offline_access`).
5. Copy the **Application (client) ID** into
   `Accounts.kt` → `MicrosoftAuth.CLIENT_ID`.

Until you do this, the button explains itself and offline accounts work fine.

## Building

1. Install [Android Studio](https://developer.android.com/studio).
2. Open this folder — it syncs and offers to create the Gradle wrapper.
   Or on the CLI: `gradle wrapper --gradle-version 8.7` then
   `./gradlew assembleDebug`.
3. APK: `app/build/outputs/apk/debug/`.

## Using the LAN server

1. Servers tab → name it → pick **Vanilla** (select the version in the Play
   tab first) or **Paper** → **Download server jar**.
2. Set `eula=true` in `Android/data/<pkg>/files/servers/<name>/eula.txt`
   (you must accept Mojang's EULA yourself — the app never does it for you).
3. **Start**. The card and notification show your phone's local IP; tap the
   IP to copy it. Friends on the same Wi-Fi add it in Minecraft multiplayer.
4. The server holds a wake lock while running, but Android may still kill it
   under memory pressure — it's a temporary LAN server, not a 24/7 host.

## Roadmap

- [ ] Embedded Android JRE (no Termux needed)
- [ ] Graphics translation (Zink/Mesa) + touch controls → actually render the game
- [ ] Modrinth/CurseForge modpack browsing
- [ ] World backups for LAN servers
- [ ] Microsoft token refresh (re-login instead of re-auth)

## Legal

- Not affiliated with Mojang or Microsoft. "Minecraft" is a trademark of Mojang.
- Downloads come only from Mojang's and PaperMC's official endpoints; you must
  comply with the [Minecraft EULA](https://www.minecraft.net/eula).
- Offline-mode play is intended for personal/LAN use. Respect Mojang's
  policies if you publish this project.
