# BLACK SKY

A lightweight Android utility browser (Kotlin + XML ViewBinding, MVVM with StateFlow, WebView).

Package: `com.ronys.blacksky`
Min SDK: 24, Target SDK: 35. Only permission: `android.permission.INTERNET`.
Default home URL: `https://m.facebook.com`.

## Features

- Dark top panel: brand bar ("BLACK SKY" left, pill badge "NEXO PRO" right) plus a 3x3 action grid
  (FB, Copy UID, Cookie, 2FA, Clear, Menu, Names, Password, Get Number).
- Address bar with back, forward, home, URL input, Lite toggle and reload.
- Single-line status strip (e.g. `• Cleared • Galaxy A34 5G (Chrome 133)`).
- Race-free Clear flow: CookieManager async `removeAllCookies` (awaited) → `flush()` →
  `WebStorage.deleteAllData()` → cache (`clearCache(true)`) → history (`clearHistory()`) →
  form data → re-apply the locked UA (ProfileMode.FIXED_EDGE, zero rotation) → reload home
  with the current Accept-Language.
- Copy UID via ClipboardHelper + Toast; cookie parsing is pure Kotlin (no Android imports).
- 2FA dialog with TOTP secret input and live 6-digit RFC 6238 codes; secrets stored with
  EncryptedSharedPreferences (security-crypto).
- Lite mode persists the toggle in PrefsStore, sets `loadsImagesAutomatically=false`, and
  optionally blocks heavy media/analytics hosts in CustomWebViewClient.
- `onCreateWindow` handled in CustomChromeClient (login/checkpoint/OAuth popups).
- `SmsProviderClient` interface with a clean stub implementation (external SMS API pluggable).

## Project structure

```
.
├── .github/workflows/android-debug.yml   # GitHub Actions debug APK build
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/ronys/blacksky/
│       │   │   ├── MainActivity.kt
│       │   │   ├── MainViewModel.kt
│       │   │   ├── state/BrowserUiState.kt
│       │   │   ├── ui/components/{ControlGrid,AddressBar,StatusBanner}.kt
│       │   │   ├── ui/web/{CustomWebViewClient,CustomChromeClient}.kt
│       │   │   ├── session/{UserAgentPool,CookieParser}.kt
│       │   │   └── tools/{TotpGenerator,IdentityGenerator,FormInjector,SmsProviderClient}.kt
│       │   └── infra/{ClipboardHelper,PrefsStore}.kt
│       └── test/java/com/ronys/blacksky/
├── build.gradle.kts
├── settings.gradle.kts
└── gradle/wrapper/gradle-wrapper.properties
```

## Build and test commands

Using the Gradle wrapper (from the project root):

```
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

Or with a globally installed Gradle:

```
gradle testDebugUnitTest
gradle assembleDebug
```

## CI

`.github/workflows/android-debug.yml` builds a debug APK (and runs the unit tests) using
JDK 17 and Gradle 8.9, then uploads the APK artifact.

## ProGuard

`app/proguard-rules.pro` is included for release builds if minification is enabled later.
