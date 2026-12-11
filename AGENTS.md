# Repository Agent Instructions

## Scope

These instructions apply to the Android cache cleaner project.

## Coding conventions

- Kotlin source belongs under `app/src/main/java/com/majidev/androidcachecleaner/`.
- Android resources belong under `app/src/main/res/`.
- Use plain Android widgets unless a migration is explicitly requested.
- Keep UI text, permissions, and accessibility behavior consistent with the README.

## Safety requirements

- Never click destructive “Clear storage,” “Manage storage,” or app-data controls.
- Cache scanning starts only after explicit user action.
- Provide Stop/Pause controls and cancel pending callbacks when stopped.
- Do not process accessibility events outside Android Settings.
- Handle transient Vivo nodes and recycled `AccessibilityNodeInfo` objects defensively.

## Validation

- Run `make docker-status` before building.
- Run `make build` for a full Docker build.
- Use `adb logcat -v time` only when a device is connected and authorized.
- Do not remove or weaken accessibility declarations to suppress crash logs.
