<div align="center">

<img src="./docs/assets/banner-en.jpg" alt="Sesame: guest Wi-Fi, signed in for you" width="100%">

<p><strong>Connect to the guest Wi-Fi. Sesame does the rest.</strong><br>
It enters your number, handles the code, signs in, and checks that you’re really online.</p>

<p>
  <a href="https://github.com/imAlpaCat/tidepass/releases/latest"><strong>Download APK</strong></a> ·
  <a href="#quick-start">Quick start</a> ·
  <a href="#xiaomi--hyperos">Xiaomi setup</a> ·
  <a href="./README.md">简体中文</a>
</p>

<p>
  <a href="https://github.com/imAlpaCat/tidepass/releases/latest"><img src="https://img.shields.io/github/v/release/imAlpaCat/tidepass?label=Release&amp;style=flat-square&amp;color=1D1B1A" alt="Release"></a>
  <a href="https://github.com/imAlpaCat/tidepass/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/imAlpaCat/tidepass/ci.yml?branch=main&amp;label=CI&amp;style=flat-square&amp;logo=githubactions&amp;logoColor=white" alt="CI"></a>
  <img src="https://img.shields.io/badge/Android-12%2B-338548?style=flat-square&amp;logo=android&amp;logoColor=white" alt="Android 12+">
  <a href="./LICENSE"><img src="https://img.shields.io/github/license/imAlpaCat/tidepass?label=License&amp;style=flat-square" alt="License"></a>
</p>

</div>

<p align="center">
  <img src="./docs/assets/screenshots/en-online.png" width="23%" alt="Home: online, the door is open">
  <img src="./docs/assets/screenshots/en-code.png" width="23%" alt="Waiting for the code, the door is ajar">
  <img src="./docs/assets/screenshots/en-settings.png" width="23%" alt="Settings">
  <img src="./docs/assets/screenshots/zh-online-dark.png" width="23%" alt="Home at night, in Chinese">
</p>

<p align="center"><sub>The real app, showing sample data.</sub></p>

> [!NOTE]
> The first release is still being verified on hardware, so there is no APK to download yet. You can [build it yourself](#building).

## Why

Some offices make guests sign in to Wi-Fi again whenever they have been away for a while, often every single morning: tap the notification, dismiss a certificate warning, type a number, wait for a text, copy the code, tap sign in. Sesame takes that over.

- **Silent when you’re online.** It tests the guest Wi-Fi itself, so mobile data can’t fool it.
- **Start to finish when you’re not.** It reports success only after reaching the internet through the guest Wi-Fi.
- **No stray texts.** If the system kills the app mid-way, it waits for the code already requested instead of asking for another.
- **Not resident.** The system wakes it when there is something to do, plus one brief check every two hours as a safety net.
- **Local.** No server, account or analytics, and no location permission. See [Privacy](./PRIVACY.md#privacy).

## One door

The home screen is a door. Shut means no internet yet. It opens a little with every step of the sign-in, and stands wide open, light pouring in, once you’re online. The light follows the time of day. The seven small doors below are the last seven days: lit when Sesame signed in by itself, half lit when you did, dark when nobody had to.

The picture is computed live on the phone. Once finished it stops completely and leaves the GPU alone.

## Quick start

1. Install the APK from [Releases](https://github.com/imAlpaCat/tidepass/releases/latest). Android 12 or later.
2. Enter your own phone number and choose how codes are filled in:

   | Mode | Works in your pocket | SMS permission |
   | --- | --- | --- |
   | Automatically | Yes | Yes, used only in the minutes a code is expected |
   | I confirm each time | No, a system sheet needs one tap | No |

3. Connect to the guest Wi-Fi. The first time, confirm that the sign-in page belongs to your organisation. You won’t be asked again.

Later versions install over the old one and keep your settings.

## Xiaomi / HyperOS

By default HyperOS stops apps from being woken in the background, so Sesame would only work while open. **Settings → Background activity** links to each page:

1. **Autostart**: on.
2. **Battery saver**: No restrictions.
3. **Service SMS**: best allowed if codes are filled in automatically. The system may otherwise withhold the code.

## Supported networks

| Environment | Status |
| --- | --- |
| Xiaomi (22127RK46C), Android 16, HyperOS 3 | Foreground sign-in verified on a real guest network; locked-screen and background sign-in not yet |
| Android 16 emulator | UI and background wake-up tests pass |
| Android 12–15, other brands | Expected to work, not verified on hardware |

Item by item: [test report](./docs/testing/README.md) (in Chinese).

Sesame currently knows one kind of sign-in page: guest portals served from `/inac/guest-wifi-login.html` that use a text-message code. It leaves unknown pages alone. Portals that require an inviter are not supported.

To add another, [write an adapter](./docs/architecture/README.md) (document in Chinese; the interface has two methods).

## How it works

```mermaid
flowchart LR
  A[Wi-Fi connects] --> B{Is this Wi-Fi<br/>online?}
  B -- yes --> Z[Stay quiet]
  B -- no --> C[Get the sign-in entry]
  C --> D[Verify who runs the page]
  D --> E[Request and receive a code]
  E --> F[Submit]
  F --> G{Online now?}
  G -- yes --> H[Done, note the time]
  G -- no --> I[Say why]
```

These pages are often reached by IP address while their certificate names a domain, which is why browsers warn. Sesame remembers the operator domain you confirmed and runs standard certificate verification against it every time.

## FAQ

<details><summary><strong>How does it know that a new sign-in is needed?</strong></summary>

It asks the network, not the clock. Android tests every Wi-Fi it joins and wakes Sesame when one wants a sign-in; Sesame also checks when you open it and every two hours. Each check really reaches for the internet over that Wi-Fi: if it works, nothing happens; if it is redirected to the sign-in page, it signs in. How long access lasts is up to the network, and Sesame does not guess.
</details>

<details><summary><strong>Why does it say “Try again later”?</strong></summary>

To avoid repeated texts, automatic requests are at least 15 minutes apart, ten a day at most. If a text did not lead to a working connection, none is requested automatically for six hours. Tapping “Sign in now” only needs a one-minute gap.
</details>

<details><summary><strong>It stopped working after I force-stopped it.</strong></summary>

Android delivers nothing to a force-stopped app until you open it again. Opening it once is enough.
</details>

<details><summary><strong>Can it get around payment or access limits?</strong></summary>

No. It does what you would do on the page by hand, for networks you may use and with your own number.
</details>

## Limitations

- If a VPN does not let other apps bypass it, it has to be off while signing in. Sesame says so.
- “I confirm each time” needs Google Play services. Without it, let Sesame fill in codes automatically or type the code.
- Mainland China phone numbers only, for now.
- Android 11 and earlier are not supported.

## Building

JDK 21 and Android SDK 37.2.

```sh
git clone https://github.com/imAlpaCat/tidepass.git
cd tidepass
./gradlew :core:test :app:assembleDebug
```

Kotlin, Jetpack Compose, Material 3, Coroutines, DataStore, WorkManager, OkHttp. See the [test report](./docs/testing/README.md) for what has been verified and how.

## Roadmap

- More kinds of sign-in pages; redacted page structures are welcome
- A home-screen widget
- Phone numbers from other regions

[Contributing](./CONTRIBUTING.md) · [Changelog](./CHANGELOG.md) · [Design](./docs/design/README.md) · [Security](./SECURITY.md) · [MIT License](./LICENSE)
