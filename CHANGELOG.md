# Changelog

All notable changes to the Mesh Connect Android SDK are documented here.
Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).
This project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## Unreleased

### Changed
- `LinkEvents` now sends `pageLoaded` for each screen and `integrationConnected` only once.

## 3.4.12

### Changed
- Link opens only from a token on a subdomain of `meshconnect.com` or `meshpay.com`, and only through `LaunchLink`.
- After process death, Link ends with `LinkExit("Link session not found (session_restart_required)")`.
- A page outside the allowed domains that opens in Link ends it with `LinkExit("Link left the allowed pages (host: …)")`, naming the page's host.

### Security
- Security hardening of the Link WebView. We recommend all integrators upgrade.

## 3.4.11

### Security
- The Link WebView now loads only HTTPS pages from the allowed domains. Other pages are not loaded in the WebView. Full pages open in the browser.
- Allowed domains are now checked on the exact host, so a URL with a user name or password before the host can no longer pass as an allowed domain.
- Link opens only from an https link token. Any other token ends the flow with an error.

## 3.4.10

### Security
- On WebViews that support it, the SDK now accepts Link messages only from the Link page itself. Other pages and iframes in the WebView can no longer send connect or transfer results to the app.
- Added the `androidx.webkit` dependency.

## 3.4.9

### Fixed
- Link no longer shows "Session expired" after a rotation, dark-mode switch, font/locale change or window resize while it is open.

## 3.4.8

### Added
- Added the `withdrawalRequested` event to the `LinkEvents` stream, sent when a user confirms a withdrawal in Link.

## 3.4.7

### Changed
- Added `meshpay.com` and its subdomains to the WebView domain whitelist.

## 3.4.6

### Fixed
- Improved automated wallet opening, wallet connect works reliably across the catalog.

## 3.4.5

### Added
- Added `tokenId` field to `AccountToken` in `AccessTokenPayload`, enabling [return user support](https://docs.meshconnect.com/build/return-users) — upgrade to use this feature.

## 3.4.4

### Changed
- Removed hardcoded Revolut origins from the WebView domain whitelist.

## 3.4.3

### Added
- Added `platform=android` query parameter to the WebView URL so Link v2 correctly identifies the SDK platform on first render.
- Added missing event types to the `onEvent` stream: `integrationConnected`, `transferMfaEntered`, `homePageLoaded`, `defiWalletError`, `paypalComplianceDeclined`.

## 3.4.2

### Fixed
- Removed `-flattenpackagehierarchy` from the rules shipped to consuming apps, so the SDK no longer repackages and renames host-app classes — fixing unreadable, meshconnect-prefixed class names in consumer logs.

### Changed
- Split the SDK's ProGuard config into `consumer-rules.pro` (public-API keep rules shipped in the AAR) and `proguard-rules.pro` (library-only build options), preventing global obfuscation directives from leaking into host-app builds.

## 3.4.1

### Fixed
- `LinkActivity` no longer covers the status bar and bottom navigation bar on Android — system bar insets are now applied as padding to the root view.

### Changed
- Updated `compileSdk`/`targetSdk` to 36.

## 3.4.0

### Changed
- `LinkExit` now exposes `errorMessage: String?` as a direct field instead of deriving it from a `Throwable`. This eliminates a Parcelable crash (`Class.ifTable` NPE) seen in Crashlytics. 
- The old `LinkExit(Throwable?)` constructor and `error` property are retained as deprecated — they compile without errors and map to `errorMessage` internally.
- Enabled `-keepattributes SourceFile,LineNumberTable` in consumer ProGuard rules so Crashlytics stack traces are human-readable.

## 3.3.1

### Fixed
- Added `onResume`/`onPause` WebView lifecycle calls to ensure JavaScript timers are properly resumed when the host activity returns to the foreground.

## 3.3.0

### Added
- `language` parameter now accepts `"system"` to automatically use the device locale.
- `displayFiatCurrency` parameter to `LinkConfiguration` — ISO 4217 code for fiat equivalent display in the Link UI (e.g. `"USD"`).
- `theme` parameter to `LinkConfiguration` — accepts `LinkTheme.LIGHT`, `LinkTheme.DARK`, or `LinkTheme.SYSTEM` (follows device setting).

## 3.2.0

### Removed
- `transferDestinationTokens` from `LinkConfiguration`.
