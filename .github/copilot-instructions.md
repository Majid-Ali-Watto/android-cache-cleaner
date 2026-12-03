# GitHub Copilot Instructions

- This is a native Kotlin Android project built with Gradle 8.2 and Android Gradle Plugin 8.2.2.
- Keep `minSdk = 26` and `targetSdk = 34` unless the project requirements change.
- Use the existing plain `android.app.Activity` UI unless a migration to modern AndroidX UI is requested.
- Keep accessibility automation defensive: catch `RuntimeException`, recycle nodes safely, and never click `Clear storage` as a cache-clearing action.
- Cache cleaning must remain inactive until the user explicitly starts it.
- Preserve explicit Stop/Pause behavior and cancel delayed callbacks when scanning stops.
- Accessibility logic may operate only while the Android Settings app is active.
- Rebuild through `make build`; do not replace Docker/Gradle configuration casually.
- Update `README.md` when setup, build, permissions, or APK workflow changes.
