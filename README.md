<!-- Modified from Hy4ri/hermes-mobile for this fork; see NOTICE. -->

<div align="center">
  <br>
  <img src="https://img.shields.io/badge/Android-34DDDD?style=for-the-badge&logo=android&logoColor=black" alt="Android"/>
  <img src="https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose"/>
  <img src="https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin"/>
  <img src="https://img.shields.io/badge/Material%20You-6750A4?style=for-the-badge&logo=materialdesign&logoColor=white" alt="Material You"/>
  <br><br>
</div>

<h1 align="center">Pylon for Hermes</h1>
<p align="center"><strong>Compose Multiplatform companion app for your Hermes AI agent — Android today, desktop and web in progress.</strong></p>

<p align="center">
  <a href="https://github.com/saralilyb/hermes-mobile/releases/latest"><img src="https://img.shields.io/github/v/release/saralilyb/hermes-mobile?color=6750A4&label=Latest%20Release&logo=github" alt="Latest Release"></a>
  <img src="https://img.shields.io/github/actions/workflow/status/saralilyb/hermes-mobile/android.yml?branch=main&label=CI&logo=githubactions" alt="CI">
  <img src="https://img.shields.io/badge/minSdk-26-brightgreen" alt="minSdk 26">
  <img src="https://img.shields.io/badge/targetSdk-36-brightgreen" alt="targetSdk 36">
</p>

---

## Overview

**Pylon for Hermes** is an unofficial client for
[Hermes Agent](https://hermes-agent.nousresearch.com), built as a Compose
Multiplatform application: the screens and view models are shared, and Android,
desktop (JVM) and browser (wasmJs) targets are compiled from the same code. The
Android app is the shipped target; the others compile and run, and the
platform-specific edges (secure storage, file access, local database) are still
being filled in per target. This security-focused
fork is based on [Hy4ri/hermes-mobile](https://github.com/Hy4ri/hermes-mobile),
with a selectively reconciled `v1.19.2` baseline and compatible later fixes,
most recently clarification cleanup from upstream commit `0db741e`. It retains
downstream security, complete-history pagination, signing, and distribution
changes. The single shipped application is **Pylon** (applicationId
`io.github.likivik.pylon`).

---

## Features

- **Real-Time Chat:** Room-backed history, profile-scoped pinned sessions, rich
  tool, approval, and clarification cards, explicit `/queue` prompt handling,
  live context-window updates, bottom-follow with unread counts, persisted
  reasoning cards and controls, and a two-row composer.
- **System Config:** Manage and clone profiles, installed skills, plugins, and
  LLM model selections.
- **Operations:** Stream and filter live logs by server file, level, component,
  and line count; manage cron jobs and categorized environment keys with warned
  sensitive copying; and test webhooks.
- **Gateway Status:** Monitor WebSocket connection, MCP servers, and messaging channel status.
- **Productivity:** View and manage tasks via integrated Kanban boards and track agent milestones.
- **Modern UX:** Drawer-first Navigation3, dynamic Material You colors, theme
  presets, scroll-aware controls, and pull-to-refresh.
- **Responsive Data Loading:** Two-phase model loading and compacted-history
  requests only where complete session history requires them.

---

## Quick Start

### Install with Obtainium

Add this repository URL to
[Obtainium](https://github.com/ImranR98/Obtainium):

```text
https://github.com/saralilyb/hermes-mobile
```

Obtainium installs the signed `Pylon for Hermes` APK published with each
GitHub Release — that is the only shipping channel. Obtainium is the sole
supported binary update channel: the app deliberately has no in-app release
checker, APK downloader, package installer permission, or self-update feature,
and this fork is not distributed through F-Droid. Manual source builds remain
supported below.

### Build from source

Prerequisites:

- **JDK 21+**
- **Android Studio** or an Android SDK with platform 37

```sh
git clone https://github.com/saralilyb/hermes-mobile.git
cd hermes-mobile
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

For iterative Compose work without a device, use the headless emulator and
hot-reload flow in [docs/hot-preview-loop.md](docs/hot-preview-loop.md).

Release builds require `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and
`KEY_PASSWORD`. The tag-triggered workflow creates a draft release only after
the signed APK passes `apksigner` verification. Verify published artifacts
against the certificate fingerprint in [SIGNING.md](SIGNING.md).

---

## Authentication

Enter the complete Hermes dashboard base URL, including `https://`, any
explicit port, and any reverse-proxy path prefix. For example:

```text
https://hermes.example.com/
https://hermes.example.com:9119/dashboard/
```

The app probes the dashboard and follows the server's authentication challenge.
Basic authentication uses the username and password configured on the
dashboard; the app exchanges them for an endpoint-scoped session cookie.
WebSocket connections request a fresh, single-use ticket for every handshake
and reconnect. Do not use example or default passwords.

Release builds require HTTPS and derive `wss://` WebSocket URLs from the same
base URL. Debug builds can use explicit HTTP URLs for local development and
show a cleartext warning.

### OAuth sign-in needs the gateway's public URL

Password sign-in works at whatever address you reach the gateway on. **OAuth does
not.** The provider is told a single absolute `redirect_uri` up front and will only
send the browser back to exactly that address, so the gateway must know the URL
users actually open.

Set `HERMES_DASHBOARD_PUBLIC_URL` on the gateway to that origin, including scheme,
explicit port and any path prefix:

```text
HERMES_DASHBOARD_PUBLIC_URL=https://hermes.example.com:8443
```

Leaving it unset does not fail at startup. It fails later and confusingly: the
button sends the browser to an address that is not yours, or to a page belonging
to someone else. Nothing in this app can correct it, because the redirect target
never reaches the app — it is decided inside the provider's authorize request.

OAuth also requires a client registered **for your deployment**, since providers
pin the allowed callback per client. Do not reuse another installation's client
identifier. Serve the gateway behind a reverse proxy, tunnel or VPN as you like —
that part is free — but the public URL must match the origin the browser uses.

### Connection profiles

Use **Settings → Connection profiles** to switch among complete server URLs.
The active profile uses a high-contrast container and border. Credentials and
session state remain scoped to their profile.

### Pairing (admin)

The **Pairing** screen lets you approve or revoke agents and services that are
trying to connect to your gateway, such as Telegram or Discord sessions.

---

## Project Structure

```
app/  # Android application: HermesControlApp, MainActivity, notification service
ui/   # The client itself, mostly commonMain
├── commonMain/    # Every screen, view model and the data layer (Ktor, CIO WebSocket)
├── androidMain/   # Context-bound wiring: Room, Keystore, media, notifications
├── jvmMain/       # Desktop actuals
└── wasmJsMain/    # Browser actuals
shared/ # Pure multiplatform domain: gateway API, models, WebSocket client
```

---

## Tech Stack

- **Language:** Kotlin 2.4.21 with KSP compiler plugin
- **UI & Layout:** Jetpack Compose (BOM 2026.03.01) & Material 3 / Material You
- **Navigation:** Navigation3 (Compose-first Routing)
- **Networking:** Ktor 3.6.0 (OkHttp 5.5.0 engine on Android), kotlinx-serialization
- **Database:** Room 2.7.1 with SQLCipher encryption
- **Security:** app-owned atomic AES-256-GCM blobs backed by Android Keystore;
  `EncryptedSharedPreferences` retained only for one-release migration compatibility
- **Formatting:** `ktlint` style rules (checked automatically in CI)

---

## Contributing

Contributions are welcome! Please read [CONTRIBUTING.md](CONTRIBUTING.md) for our branch workflow, code style guidelines, and PR checklist.

For developer-specific details, code conventions, and project architecture notes, refer to [AGENTS.md](AGENTS.md).

To run the test suite locally — unit, on-device UI, and E2E against a real
gateway — see [CONTRIBUTING.md](CONTRIBUTING.md#testing-locally).

---

## License

Copyright © 2026 M57 (Hy4ri). Security, transport, packaging, and distribution
modifications Copyright © 2026 Sara Burke.

This fork remains licensed under the Apache License, Version 2.0. See
[LICENSE](LICENSE) and [NOTICE](NOTICE).
