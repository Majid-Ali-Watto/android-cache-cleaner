# Android Cache Cleaner

Android cache-cleaning app. It uses Android Accessibility to open each app's storage settings and tap **Clear cache**. It never taps Clear data or Clear storage. Built-in labels cover most Android skins (Pixel, Samsung, Xiaomi, Oppo, Realme, OnePlus, Vivo, Huawei, Honor, Motorola, Tecno, Infinix) in several languages, and you can teach it your phone's exact buttons.

## Download

**[Download the latest APK](https://github.com/Majid-Ali-Watto/android-cache-cleaner/releases/latest/download/android-cache-cleaner-release.apk)** (Android 8.0+, see [Android versions](#android-versions)). Release notes and older versions are on the [Releases page](https://github.com/Majid-Ali-Watto/android-cache-cleaner/releases).

After installing:

1. On Android 13+, allow restricted settings, or the accessibility switch stays greyed out. See [Accessibility switch greyed out](#accessibility-switch-greyed-out-restricted-setting).
2. Open the app and complete the **Finish setup** card (see [Setup](#setup)).

## Screenshots

<table>
  <tr>
    <td align="center" width="33%"><img src="docs/screenshots/main-light.png" alt="Main screen in light theme: free storage, cache found, and apps with cache" width="240"></td>
    <td align="center" width="33%"><img src="docs/screenshots/main-dark.png" alt="Main screen in dark theme" width="240"></td>
    <td align="center" width="33%"><img src="docs/screenshots/options.png" alt="Options expanded: minimum cache per app, system apps toggle, and cache steps" width="240"></td>
  </tr>
  <tr>
    <td align="center"><b>Main screen</b><br><sub>Storage, cache found, apps to clean</sub></td>
    <td align="center"><b>Dark theme</b><br><sub>Light, Dark or Auto</sub></td>
    <td align="center"><b>Options</b><br><sub>Filters and cache steps</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/schedule.png" alt="Clean on a schedule: daily, every 3 days or weekly, time, and charging option" width="240"></td>
    <td align="center"><img src="docs/screenshots/cache-steps.png" alt="Dialog for typing your phone's cache steps" width="240"></td>
    <td align="center"><img src="docs/screenshots/restricted-guide.png" alt="Guide for the greyed-out accessibility switch: how to allow it and why Android blocks it" width="240"></td>
  </tr>
  <tr>
    <td align="center"><b>Schedule</b><br><sub>Automatic cleaning</sub></td>
    <td align="center"><b>Cache steps</b><br><sub>Match your phone's labels</sub></td>
    <td align="center"><b>Accessibility guide</b><br><sub>Fix the greyed-out switch</sub></td>
  </tr>
</table>

## Requirements

- Docker
- An Android 8.0+ phone
- A USB cable or file transfer method

## Build

Start Docker, then run:

```bash
make build
```

The build creates:

```text
android-cache-cleaner.apk
```

## Release build (for sharing)

Debug builds get a new random signing key every time, so a newer debug APK can't install over an older one. To share the app, sign it with one permanent key:

```bash
make keystore   # once: creates ~/.android-cache-cleaner/release.jks + keystore.properties
make release    # builds the signed android-cache-cleaner-release.apk
```

- The key and its random password stay in `~/.android-cache-cleaner/`, readable only by you. They never enter the repo, the Docker build context, or an image layer (`make release` passes them as BuildKit secrets).
- **Back up `~/.android-cache-cleaner/`** (for example to an encrypted drive or a password manager). If it's lost, people must uninstall the app before they can install your next version.
- Before each new release, raise `versionCode` (and `versionName`) in `app/build.gradle.kts`. Android only installs an update over the old app when the version code is higher and the signing key matches.
- `make release` needs Docker with BuildKit (the default since Docker 23).

## Sharing

- Send `android-cache-cleaner-release.apk` directly, or attach it to a GitHub Release.
- On Android 13+, sideloaded apps can't turn on accessibility until the user [allows it](#accessibility-switch-greyed-out-restricted-setting).
- Google Play isn't an option: its policy only allows the Accessibility API for apps that assist people with disabilities.

## Install

> Upgrading from the old **My Cache Cleaner** build? The app id changed to `com.majidev.androidcachecleaner`, so uninstall the old app first, then turn on accessibility for **Android Cache Cleaner**.

1. Copy `android-cache-cleaner.apk` to the phone.
2. Allow the Files app to install unknown apps.
3. If Play Protect blocks the app, approve installation temporarily.
4. Open **Android Cache Cleaner**.

## Setup

Open the app. The **Finish setup** card lists three items; tap **Enable** on each:

1. **Accessibility service**: open **Android Cache Cleaner** under Accessibility › Downloaded apps, and turn it on. If the switch is greyed out, see [below](#accessibility-switch-greyed-out-restricted-setting).
2. **Usage access**: lets the app read cache sizes, so it only opens apps worth cleaning.
3. **Unrestricted battery**: stops Vivo from killing the service during a run.

If the battery prompt doesn't appear on your Vivo, set it manually:

```text
Settings > Battery > High background power consumption > Android Cache Cleaner
```

## Using the app

- The app lists every app with cache, largest first, with the total reclaimable space.
- The list shows the 30 biggest caches first; tap **Show more** for the rest.
- Filters, cache steps and the schedule are grouped under **Options** (collapsed by default). Use **Minimum cache per app** and **Include system apps** to filter the list. Untick apps you want to keep; unticked apps stay unticked on later scans.
- Tap **Clean N apps**. The phone opens each app's Storage page and taps **Clear cache**. **Clear storage**/**Clear data** are never tapped.
- While it runs, a floating panel over Settings shows progress and has **Pause**/**Resume** and **Stop**.
- Each app gets at most 25 seconds. Apps without a Storage page or a cache button are skipped.
- When it finishes, the app reports how many apps were cleared, already empty, or skipped, and how much space was freed.

## Automatic cleaning

Under **Options**, turn on **Clean on a schedule** and pick **Daily**, **Every 3 days** or **Weekly**, a time, and optionally **Only while charging**.

Android doesn't let an app tap through Settings while the phone is locked. So when the scheduled time passes, the run is marked as due. It starts the next time the phone is unlocked (and charging, if you chose that). A floating panel counts down 10 seconds with **Start now** and **Skip**. A scheduled run uses the same filters and ticked apps as a manual run. If nothing has enough cache, it does nothing.

The schedule survives reboots and app updates. It needs the accessibility service to stay on, so also grant **Unrestricted battery**.

## Cache steps for your phone

Android skins label the cache screens differently. Vivo, for example, uses **App info › Storage and cache › Clear cache**. The **Cache steps on this phone** card under **Options** lets you set your phone's exact path:

- **Teach**: Settings opens App info for one app. Clear its cache yourself the way you normally do, then tap **Done** on the floating panel. The app records the buttons you tapped and shows them for review before saving.
- **Edit**: type the labels yourself:
  1. *On App info, tap*: e.g. `Storage and cache` (leave empty if Clear cache is on App info itself)
  2. *Button that clears cache*: e.g. `Clear cache`
  3. *Confirmation button* (optional): e.g. `OK`

  Separate alternatives with commas. Labels must match the screen text; case doesn't matter.
- **Use automatic**: removes your labels and uses only the built-in ones.

Your labels are tried first, then the built-in ones.

### Safety

- Every tap is checked against a blocklist (Clear data, Clear storage, Manage space, Uninstall, Force stop, Disable, Reset…, in several languages). Custom labels that match it can't be saved.
- A confirmation button is tapped only in a pop-up that mentions cache and doesn't mention data, accounts or databases.
- The service receives no events until you tap **Clean** or **Teach**, and only from the Settings app of your phone (detected at runtime).
- Xiaomi/MIUI/HyperOS phones that only offer cache clearing behind a **Clear data** menu aren't supported, because that button is blocked.

## Make Targets

```bash
make build          # Build Docker image and extract the debug android-cache-cleaner.apk
make keystore       # Create the release signing key once (outside the repo)
make release        # Build the signed android-cache-cleaner-release.apk
make apk            # Alias for make build
make docker-status  # Check Docker access
make clean          # Remove APK, Docker container, and image
```

## Android versions

| Android version | What to do |
|---|---|
| 7 or older | Not supported; the app can't be installed |
| 8 – 12 | Turn on accessibility |
| 13 and newer | [Allow restricted settings](#accessibility-switch-greyed-out-restricted-setting) first, then turn on accessibility |
| 17 with Advanced Protection on | Doesn't work: Android [blocks accessibility](https://www.androidauthority.com/android-17-beta-2-advanced-protection-mode-accessibility-apps-3648860) for apps that aren't accessibility tools. It can only be allowed by turning Advanced Protection off |

- **Phone brand matters too.** If your phone's button names differ from the built-in ones, use **Teach** once. Some Xiaomi phones aren't supported (see [Safety](#safety)).
- **Installing may need an extra step.** Google is introducing [developer verification](https://developer.android.com/developer-verification), planned from September 30, 2026 in Brazil, Indonesia, Singapore and Thailand, and worldwide in 2027. Where it applies, installing an APK from an unverified developer needs a one-time "advanced flow" on the phone.

## Accessibility switch greyed out ("Restricted setting")

The app shows this guide too: tap **Switch greyed out?** on the **Finish setup** card.

1. In Accessibility settings, tap the greyed-out **Android Cache Cleaner** entry so the "Restricted setting" message appears, then close it.
2. Long-press the app's icon on the home screen and tap **App info**.
3. Tap **⋮** (top right) **› Allow restricted settings** and confirm. If there's no ⋮, scroll to the bottom of the page.
4. Close Settings completely, reopen **Accessibility** and turn the app on.

If the option is missing, connect the phone to a computer with USB debugging enabled and run:

```bash
adb shell appops set com.majidev.androidcachecleaner ACCESS_RESTRICTED_SETTINGS allow
```

**Why Android does this:** accessibility lets an app read the screen and tap buttons, and harmful apps misuse it. Android 13 and newer therefore block it for apps installed from a downloaded file until you allow it yourself. It doesn't mean a problem was found in this app. Only allow it for apps you trust.

**What this app does with it:** it opens the Storage page of the apps you select and taps **Clear cache**, only inside Android Settings, and only when you tap **Clean** or **Teach** or a schedule you turned on runs. It never taps Clear data or Clear storage.

**Your data:** the app sends no data anywhere. It has no internet permission, so it can't.

## "App is malfunctioning" / Accessibility turns itself off

Android turns off an accessibility service and labels it "malfunctioning" or "not working" when its process crashes or freezes. Versions before 1.1 could freeze while repeatedly scrolling a Storage page, which caused this. Version 1.1 throttles event handling and limits each app to 25 seconds.

If it still happens:

1. Grant **Unrestricted battery** (see Setup); Vivo's background killer has the same effect as a crash.
2. In Settings › Accessibility, turn Android Cache Cleaner off and on again. A reinstall is not needed.
3. If it keeps happening, capture a log as described below.

## If It Crashes After Enabling Accessibility

1. Uninstall the previous version completely.
2. Reboot the phone once.
3. Install `android-cache-cleaner.apk` again.
4. Re-enable accessibility and reproduce the crash.
5. If it still happens, connect the phone to a computer with USB debugging enabled and run:

```bash
adb logcat -v time *:E | grep -E 'AndroidRuntime|FATAL|com.majidev.androidcachecleaner'
```

Send the matching exception and stack trace. Source-only changes cannot identify the exact Vivo-side crash without this log.

## Notes

- Android settings labels vary by device and language. If cleaning skips every app, use **Teach** or **Edit** in the Cache steps card.
- Cache clearing depends on each app and the phone's Settings UI.
- Some apps do not expose a clear-cache button.
- System apps are included by default; turn off **Include system apps** to skip them.

## First-Time Developer Setup

### 1. Clone the project

```bash
git clone <repository-url>
cd android-cache-cleaner
```

Replace `<repository-url>` with the GitHub/GitLab URL for this repository.

### 2. Install prerequisites

Install Git, Docker, Make, and optional Android Platform Tools:

```bash
sudo apt update
sudo apt install -y git make docker.io adb
sudo systemctl enable --now docker
sudo usermod -aG docker "$USER"
```

Log out and back in after adding yourself to the Docker group. The Makefile can use `sudo docker` when direct Docker access is unavailable.

### 3. Open the project

```bash
code /home/abc/Documents/repos/android-cache-cleaner
```

Android Studio is recommended for Android resources and debugging. VS Code supports source edits and Docker builds.

### 4. Verify Docker

```bash
make docker-status
```

### 5. Build the APK

```bash
make build
```

The Docker build uses pinned Gradle 8.2 and creates:

```text
android-cache-cleaner.apk
```

Do not commit `gradle-8.2-bin.zip` or `android-cache-cleaner.apk`; `.gitignore` excludes both.

### 6. Install on the Vivo phone

1. Copy `android-cache-cleaner.apk` to the phone.
2. Enable installation from the source app.
3. Approve Play Protect if prompted.
4. Open the app.

### 7. Configure phone permissions

- Enable Android Cache Cleaner under Accessibility > Downloaded apps.
- Enable Usage Access for cache-size filtering.
- Allow high background power consumption if Vivo battery controls stop the app.

USB debugging is optional. To use it:

1. Enable Developer options.
2. Enable USB debugging.
3. Set USB mode to File transfer.
4. Accept the RSA authorization prompt.
5. Verify the connection with `adb devices -l`.

### 8. Capture crashes

```bash
adb logcat -c
adb logcat -v time | grep -E 'AndroidRuntime|FATAL|com.majidev.androidcachecleaner'
```

### 9. Git workflow

```bash
git add .
git diff --cached --stat
git commit -m "Initial Android cache cleaner"
```

Add and push a remote:

```bash
git remote add origin <repository-url>
git branch -M main
git push -u origin main
```

### AI assistant instructions

Repository-specific guidance is stored in:

- `.github/copilot-instructions.md` — GitHub Copilot
- `CLAUDE.md` — Claude
- `AGENTS.md` — general coding agents

These files cover build commands, Android conventions, accessibility safety, destructive-action restrictions, and validation steps.
