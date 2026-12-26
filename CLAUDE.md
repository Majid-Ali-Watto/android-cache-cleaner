# Claude Repository Instructions

## Project

Native Kotlin Android app that uses AccessibilityService to open app Storage pages and tap Clear cache on Android devices (built-in labels for most Android skins, including Vivo/Funtouch OS, plus user-taught labels).

## Commands

- `make build` — build Docker image and extract `android-cache-cleaner.apk`
- `make keystore` — create the release signing key once in `~/.android-cache-cleaner/` (never in the repo)
- `make release` — build the signed `android-cache-cleaner-release.apk`
- `make docker-status` — verify Docker access
- `make clean` — remove generated APK and Docker resources

## Engineering Rules

1. Never use `Clear storage` or equivalent destructive controls for cache clearing.
2. The AccessibilityService must be inactive until the user starts scanning.
3. Stop, Pause, and Resume must cancel or restore delayed callbacks consistently.
4. Ignore accessibility events outside Android Settings, especially while browsing other apps.
5. Preserve support for Vivo storage label variants and disabled cache buttons.
6. Add cache-size filtering using Android storage APIs rather than opening every installed app.
7. Keep the build reproducible with Gradle 8.2 and compile SDK 34.
8. Do not commit APKs, keystores, local SDK settings, Gradle caches, or IDE files.
9. Keep `minSdk = 26` and `targetSdk = 34`, and plain `android.app.Activity` widgets, unless a migration is requested.
10. Never click "Manage storage" or app-data controls either.
11. Keep accessibility code defensive: catch `RuntimeException`, and handle transient Vivo nodes and recycled `AccessibilityNodeInfo` objects.
12. Do not remove or weaken accessibility declarations to suppress crash logs.
13. Update `README.md` when setup, build, permissions, UI text or the APK workflow changes.
