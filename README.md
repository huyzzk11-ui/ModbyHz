# System Control

Lightweight, fully offline Android utility (Kotlin + Jetpack Compose + Material 3) using the Shizuku API (`dev.rikka.shizuku:api:13.1.5`) for non-root shell automation, app management, permission auditing, game boosting, local DNS asset blocking, and system modifications.

## Build Instructions

1. Ensure JDK 17+ and Android SDK (API 35/36) are configured (`ANDROID_SDK_ROOT` set).
2. Build the debug or release APK:
   ```sh
   gradle :app:assembleDebug
   gradle :app:assembleRelease
   ```
3. Run unit tests:
   ```sh
   gradle :app:testDebugUnitTest
   ```

## Shizuku Setup (No Root Required)

1. Install **Shizuku** from Google Play or GitHub (`moe.shizuku.privileged.api`).
2. On Android 11+, open **Settings → Developer Options → Wireless Debugging** and enable it.
3. Open **Shizuku → Pairing → Pair**, enter the 6-digit Wireless Debugging pairing code, then tap **Start**.
4. Open **System Control** and tap **Request Permission** on the Dashboard banner.

> Note: If Shizuku is not running, System Control degrades gracefully to read-only telemetry and permission inspection. Features requiring `pm`, `am`, `wm`, `settings`, or `screencap` remain disabled until Shizuku is connected.

## Local DNS Asset Blocker Notice

The Game Asset Blocker uses Android's `VpnService` to intercept local DNS (UDP port 53) queries only and return `NXDOMAIN` for blacklisted domains (e.g., `*.cdn.game.com`). Direct IP connections are not blocked at the DNS layer.
