<p align="center">
  <img src="assets/dakly_logo.svg" alt="Dakly logo" width="120" height="120">
</p>

<h1 align="center">Dakly — Mailflare Android App</h1>

<p align="center">
  <b>The free, open-source, unofficial Android email client for self-hosted Mailflare servers.</b><br>
  Premium inbox, real JMAP sync, zero Firebase, zero tracking — your mail goes from your server to your phone and nowhere else.
</p>

<p align="center">
  <a href="https://github.com/himadrijunior/Dakly/actions"><img alt="CI" src="https://github.com/himadrijunior/Dakly/actions/workflows/ci.yml/badge.svg"></a>
  <a href="LICENSE"><img alt="License: GPL-3.0" src="https://img.shields.io/badge/license-GPL--3.0-blue.svg"></a>
  <img alt="Platform: Android" src="https://img.shields.io/badge/platform-Android-green.svg">
  <img alt="Kotlin + Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-purple.svg">
</p>

---

## What is Dakly?

**Dakly** is a native Android email app built for [Mailflare](https://github.com/coworkinc/mailflare), the self-hosted email platform. If you run your own Mailflare server, Dakly connects straight to it over **JMAP (RFC 8620/8621)** — no proxy, no third-party push service, no analytics.

- **Product of** [Invokeil Tech](https://dakly.invokeil.bond)
- **Package:** `cfd.invokeil.mail`
- **License:** GPL-3.0
- Not affiliated with or endorsed by Mailflare.

## Features

- 📥 **Premium inbox** — grouped by time, colored sender avatars, smart bundles, OTP "Copy code" pill
- 🔄 **Real JMAP sync** — offline-first with Room cache, WorkManager background sync, honest empty states (zero fake data)
- ✉️ **Full mail flow** — read, compose, reply, forward, star, archive, spam, trash, folders, search
- 👆 **Gestures** — swipe to archive/delete with undo, long-press radial quick menu
- 🎨 **Rich customization** — light, dark and AMOLED themes, appearance settings apply live
- 🔐 **Private by design** — your server URL is always typed by you, device-key auth, app lock, no Firebase/GMS
- 🛠️ **Mailflare Admin MCP console** — manage domains, accounts, mailboxes and storage from the app
- 📦 **F-Droid friendly** — fdroid and play flavors, both free of proprietary dependencies

## Screenshots

Coming soon — the inbox, email body, sidebar and settings screens are being polished.

## Build from source

Requirements: **JDK 17+**, Android SDK 35 (Android Studio Ladybug or newer recommended).

```bash
git clone https://github.com/himadrijunior/Dakly.git
cd Dakly
./gradlew :app:assembleFdroidDebug     # F-Droid-style build (zero proprietary deps)
./gradlew :app:assemblePlayDebug       # Play-flavored build (still zero Firebase)
./gradlew :app:testFdroidDebugUnitTest # unit tests
```

APKs land in `app/build/outputs/apk/<flavor>/debug/`.

## Connect to your server

1. Install Dakly and open it.
2. Type your Mailflare server URL (for example `https://mail.example.com`).
3. Sign in with your mailbox credentials — Dakly registers a device key with your server.
4. Your inbox syncs over JMAP. That's it.

## Tech stack

Kotlin · Jetpack Compose · Room · WorkManager · JMAP · Material 3

## Contributing

Issues and pull requests are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md).
Security reports: see [SECURITY.md](SECURITY.md).

## Credits

Created by **Himadri Shekhor Roy** ([@himadrijunior](https://github.com/himadrijunior)), Invokeil Tech.
Built for [Mailflare](https://github.com/coworkinc/mailflare) by [Cowork Inc.](https://cowork.inc/) — Dakly is an unofficial community client, not affiliated with or endorsed by Cowork Inc.
See [CONTRIBUTORS.md](CONTRIBUTORS.md).

## License

Dakly is free software licensed under the **GNU General Public License v3.0** — see [LICENSE](LICENSE).
