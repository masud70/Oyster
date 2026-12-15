# Building Oyster

## Requirements

- JDK 17 or newer (CI uses Temurin 25)
- Android SDK with platform `android-37.2`, build-tools `37.0.0` and NDK `27.1.12297006`
  (the terminal emulator has a small native library)

## Build

```sh
./gradlew :app:assembleRelease      # shrunk with R8: about 2 MB
adb install -r app/build/outputs/apk/release/app-release.apk
```

Local release builds are signed with the debug key. `assembleDebug` builds an unshrunk,
debuggable APK (about 16 MB) for development.

Phones only install an update signed with the same key as the installed app. To move
between a local build and a GitHub release, uninstall first, which deletes the Linux
systems inside the app. Back them up in Settings beforehand.

The PRoot binaries in `app/src/main/jniLibs/` are committed. To fetch them again from
Termux (pinned versions, checksums verified): `tools/fetch-proot.sh arm64-v8a`
(needs `curl`, `bsdtar` (macOS `tar`), `patchelf`, `shasum`).

## Test

```sh
./gradlew :app:testDebugUnitTest                  # JVM tests: SSH wire format, tar paths

# Device tests (Keystore, SSH agent, secret store, backup format and its symlink
# guard, hard links, prompt marks). Install both APKs and run with adb: Gradle's
# connectedAndroidTest uninstalls the app afterwards, which would delete the
# installed Linux systems.
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w app.oyster.terminal.test/androidx.test.runner.AndroidJUnitRunner
adb uninstall app.oyster.terminal.test
```

The device tests clean up after themselves. Running them restarts the app, which ends
open sessions.

## Layout

```
app/src/main/java/app/oyster/terminal/
  runtime/   Linux catalogue (Distro.kt), download and install, tar backup/restore,
             PRoot launch, the files Oyster writes into each system (RootfsSetup.kt)
  session/   TerminalService: sessions, foreground notification, wake lock
  vault/     Keystore SSH keys, SSH agent, encrypted secret store, SSH wire format
  bridge/    localhost server behind the `oy` command
  ui/        Compose screens: terminal, setup, settings, appearance and theme editor,
             vault, licences
terminal-emulator/, terminal-view/   Termux's terminal emulator (Apache 2.0)
tools/fetch-proot.sh                 fetches and patches the PRoot binaries
tools/make-release-key.sh            creates the release signing key
site/                                the website (GitHub Pages)
```

### Adding a Linux system

Each system is one entry in `runtime/Distro.kt`: an arm64 root filesystem as a `.tar.gz`,
pinned by URL and SHA-256, whose package manager is apt, dnf or apk. Also add its folder to
`res/xml/file_paths.xml` (for `oy open`) and its notice to `THIRD_PARTY_NOTICES.md` and the
Licences screen. Sessions use bash when the system has it, and its `/bin/sh` otherwise.

## Releases and the website

GitHub Actions does everything:

| Workflow | Runs on | Does |
|---|---|---|
| `ci.yml` | every push to `main` and every pull request | unit tests and a release build |
| `release.yml` | a pushed tag `vX.Y.Z` | tests, builds and signs the APK, creates the GitHub release with `Oyster.apk` and its SHA-256 |
| `pages.yml` | pushes that change `site/` | publishes the website to GitHub Pages |

### One-time setup

1. **Signing key.** Run `tools/make-release-key.sh`. It creates `~/oyster-release-key/`
   with the keystore and a `github-secrets.txt`. Back up that folder somewhere safe: every
   future update must be signed with this key.
2. **Secrets.** In the repository on GitHub: Settings → Secrets and variables → Actions →
   New repository secret. Add the four values from `github-secrets.txt`:
   `OYSTER_KEYSTORE_BASE64`, `OYSTER_KEYSTORE_PASSWORD`, `OYSTER_KEY_ALIAS`,
   `OYSTER_KEY_PASSWORD`. Then delete `github-secrets.txt`.
3. **Pages.** Settings → Pages → Build and deployment → Source: **GitHub Actions**.

### Publishing a release

```sh
git tag v0.2.0
git push origin v0.2.0
```

The version name comes from the tag, and the version code from it as well
(`1.2.3` → `10203`), so each release must have a higher version than the last. A tag with a
suffix (`v0.2.0-beta.1`) is published as a pre-release. Release notes are generated from
the commits since the previous tag; edit them on the release page afterwards if you like.

The download link `https://github.com/masud70/Oyster/releases/latest/download/Oyster.apk`
always points to the newest release. The website and README use it.
