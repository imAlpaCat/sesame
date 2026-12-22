<div align="center">

<img src="./docs/assets/banner-en.jpg" alt="Sesame: automatic sign-in for LAB-Guest" width="100%">

<p><strong>An Android app that signs in to LAB-Guest automatically</strong><br>
Join the Wi-Fi, and your phone number and code are filled in</p>

<p>
  <a href="https://github.com/imAlpaCat/sesame/releases/latest"><strong>Download APK</strong></a> ·
  <a href="#usage">Usage</a> ·
  <a href="#xiaomi-phones">Xiaomi setup</a> ·
  <a href="./README.md">简体中文</a>
</p>

<p>
  <a href="https://github.com/imAlpaCat/sesame/releases/latest"><img src="https://img.shields.io/github/v/release/imAlpaCat/sesame?label=Release&amp;style=flat-square&amp;color=1D1B1A" alt="Release"></a>
  <a href="https://github.com/imAlpaCat/sesame/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/imAlpaCat/sesame/ci.yml?branch=main&amp;label=CI&amp;style=flat-square&amp;logo=githubactions&amp;logoColor=white" alt="CI"></a>
  <img src="https://img.shields.io/badge/Android-12%2B-338548?style=flat-square&amp;logo=android&amp;logoColor=white" alt="Android 12+">
  <a href="./LICENSE"><img src="https://img.shields.io/github/license/imAlpaCat/sesame?label=License&amp;style=flat-square" alt="License"></a>
</p>

</div>

<p align="center">
  <img src="./docs/assets/screenshots/en-online.png" width="23%" alt="Home: online">
  <img src="./docs/assets/screenshots/en-code.png" width="23%" alt="Home: waiting for the code">
  <img src="./docs/assets/screenshots/en-settings.png" width="23%" alt="Settings">
  <img src="./docs/assets/screenshots/zh-online-dark.png" width="23%" alt="Home, dark theme, in Chinese">
</p>

<p align="center"><sub>The actual app, showing sample data</sub></p>

> [!NOTE]
> No release yet, so there is no APK to download. You can [build it yourself](#building). Signing in with the app open has been verified on the real LAB-Guest. Automatic sign-in with the screen locked is still being verified on a phone.

## Features

After you’ve been disconnected for a while, LAB-Guest may ask you to sign in again: enter a phone number, request a text-message code, submit it. Sesame does this automatically.

- **Automatic sign-in**: enters your number, requests and fills in the code, submits it, then confirms you’re online.
- **Only when needed**: if you’re already online, it doesn’t sign in again or request a text.
- **Two ways to fill in codes**: automatically, or with your confirmation. You can also type the code.
- **History**: sign-ins over the last seven days and how long each one took.
- **Clear failures**: what went wrong and how to fix it.
- **Quick Settings tile and notifications**: sign in from Quick Settings, and get notified of the result.
- **Interface**: Chinese and English, light and dark.

Sesame works only with LAB-Guest, not with other public Wi-Fi.

## Usage

Requires Android 12 or later and a mainland China phone number.

1. Install the APK, open Sesame and enter your own phone number.
2. Choose how codes are filled in:

   | Mode | What happens | SMS permission |
   | --- | --- | --- |
   | Automatically | The code is filled in when the text arrives | Required, used only while waiting for a code |
   | With confirmation | Tap Allow in the system prompt when the text arrives | Not required |

3. Join LAB-Guest. At the first sign-in, Sesame shows the address of the sign-in page. Check it and tap Yes. You won’t be asked again.

Updates install over the existing app and keep your number and settings.

## Xiaomi phones

HyperOS restricts apps from starting in the background by default. Until you change that, Sesame can sign in only while it’s open. In Sesame, go to **Settings → Background activity**:

1. **Autostart**: on
2. **Battery saver**: No restrictions
3. **Service texts**: allow. Needed only when codes are filled in automatically, so the system doesn’t block them

## Compatibility

| Device | Status |
| --- | --- |
| Xiaomi 22127RK46C, Android 16, HyperOS 3 | Sign-in with the app open verified; with the screen locked not verified |
| Android 16 emulator | UI and background wake-up tests pass |
| Other phones, Android 12 or later | Not verified |

See the [test report](./docs/testing/README.md) (in Chinese) for each item.

## How it works

```mermaid
flowchart LR
  A[Join Wi-Fi] --> B{Online?}
  B -- yes --> Z[Done]
  B -- no --> D{LAB-Guest<br/>sign-in page?}
  D -- no --> Y[Leave it alone]
  D -- yes --> E[Enter number<br/>request code]
  E --> F[Fill in code<br/>submit]
  F --> G{Online?}
  G -- yes --> H[Signed in]
  G -- no --> I[Show the reason]
```

- **When it checks**: when Wi-Fi connects, when you open the app, and every two hours. Sesame doesn’t stay running; the system wakes it.
- **Whether sign-in is needed**: it opens test addresses over the current Wi-Fi. If they respond, you’re online. If they redirect to the sign-in page, sign-in is needed. Mobile data doesn’t affect the result.
- **How it recognizes LAB-Guest**: by the address of the sign-in page (`/inac/guest-wifi-login.html`) and the site certificate you confirmed. It doesn’t read the Wi-Fi name, so it needs no location permission.
- **The certificate warning**: the sign-in page is opened by IP address while its certificate names a domain, so browsers show a warning and you have to tap Continue. Sesame checks the domain in the certificate directly and sends your number only if it matches the one you confirmed.

See [Architecture](./docs/architecture/README.md) (in Chinese) for details.

## Privacy

- No server, accounts, ads or analytics.
- Your number is encrypted on your phone and sent only to the sign-in page you confirmed.
- Codes are discarded after use and never saved.

See [Privacy](./PRIVACY.md#privacy).

## FAQ

<details><summary><strong>How often do I have to sign in again?</strong></summary>

LAB-Guest decides, and there’s no fixed interval. Sesame doesn’t estimate it. It checks whether you’re actually online each time.
</details>

<details><summary><strong>Why does it say “Try again later”?</strong></summary>

To avoid repeated texts, automatic sign-in waits at least 15 minutes before requesting another code, with at most 10 a day. If a text arrived but sign-in still failed, no code is requested automatically for 6 hours. When you tap “Sign in” or “Try again”, the wait is 1 minute.
</details>

<details><summary><strong>The text arrived but the code wasn’t filled in</strong></summary>

On Xiaomi phones, allow service texts. See [Xiaomi phones](#xiaomi-phones). You can also type the code on the home screen.
</details>

<details><summary><strong>It stopped signing in after a force stop</strong></summary>

Android doesn’t wake apps that were force-stopped. Open Sesame once to resume.
</details>

## Known limitations

- Mainland China phone numbers only.
- Sign-in may fail while a VPN is on. Turn it off first.
- “With confirmation” requires Google Play services. Without them, use “Automatically” or type the code.
- If the sign-in page requires an inviter, automatic sign-in isn’t possible.

## Building

Requires JDK 21 and Android SDK 37.2.

```sh
git clone https://github.com/imAlpaCat/sesame.git
cd sesame
./gradlew :core:test :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Built with Kotlin, Jetpack Compose, Material 3, Coroutines, DataStore, WorkManager and OkHttp.

## Roadmap

- Verify automatic sign-in with the screen locked, then publish the first release
- A home-screen widget

[Contributing](./CONTRIBUTING.md) · [Changelog](./CHANGELOG.md) · [Design](./docs/design/README.md) · [Security](./SECURITY.md) · [MIT License](./LICENSE)
