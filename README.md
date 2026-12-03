# My Cache Cleaner

Android cache-cleaning app for Vivo/Funtouch OS devices. The app uses Android Accessibility to open storage settings and attempt to clear app caches.

## Requirements

- Docker
- Vivo or another Android 10+ device
- A USB cable or file transfer method

## Build

Start Docker, then run:

```bash
make build
```

The build creates:

```text
MyCacheCleaner.apk
```

## Install

1. Copy `MyCacheCleaner.apk` to the phone.
2. Allow the Files app to install unknown apps.
3. If Play Protect blocks the app, approve installation temporarily.
4. Open **My Cache Cleaner**.

## Enable Accessibility

1. Tap **Enable Accessibility Service**.
2. Open **My Cache Cleaner** under accessibility/downloaded apps.
3. Turn the service on and confirm the Vivo restricted-settings prompt.
4. Return to the app.
5. Tap **Start Cleaning Cache**.

## Vivo Battery Setup

Allow background running if needed:

```text
Settings > Battery > High background power consumption > My Cache Cleaner
```

## Make Targets

```bash
make build          # Build Docker image and extract MyCacheCleaner.apk
make apk            # Alias for make build
make docker-status  # Check Docker access
make clean          # Remove APK, Docker container, and image
```

## If It Crashes After Enabling Accessibility

1. Uninstall the previous version completely.
2. Reboot the phone once.
3. Install `MyCacheCleaner.apk` again.
4. Re-enable accessibility and reproduce the crash.
5. If it still happens, connect the phone to a computer with USB debugging enabled and run:

```bash
adb logcat -v time *:E | grep -E 'AndroidRuntime|FATAL|com.majidev.mycachecleaner'
```

Send the matching exception and stack trace. Source-only changes cannot identify the exact Vivo-side crash without this log.

## Notes

- Android settings labels vary by device and language.
- Supported storage labels include `Storage`, `Storage & cache`, and `Storage and cache`.
- Cache clearing depends on each app and the Android/Vivo settings UI.
- Some apps do not expose a clear-cache button.
- Installed system apps and user apps are both scanned.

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
MyCacheCleaner.apk
```

Do not commit `gradle-8.2-bin.zip` or `MyCacheCleaner.apk`; `.gitignore` excludes both.

### 6. Install on the Vivo phone

1. Copy `MyCacheCleaner.apk` to the phone.
2. Enable installation from the source app.
3. Approve Play Protect if prompted.
4. Open the app.

### 7. Configure phone permissions

- Enable My Cache Cleaner under Accessibility > Downloaded apps.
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
adb logcat -v time | grep -E 'AndroidRuntime|FATAL|com.majidev.mycachecleaner'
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
