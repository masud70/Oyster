# Third-party notices

Oyster itself is licensed under the GNU General Public License v3.0 (see `LICENSE`).
It includes or downloads the following software. The in-app list is under
Settings → Open-source licences.

## Bundled in the APK

### Terminal emulator and terminal view (`terminal-emulator/`, `terminal-view/`)
- Licence: Apache License 2.0
- Source: https://github.com/termux/termux-app (modules `terminal-emulator` and `terminal-view`)
- Copied into this repository with their package names kept (`com.termux.terminal`,
  `com.termux.view`). Changes (code changes are marked "Oyster" in comments):
  - Gradle build files, and a 16 KB page-size linker flag in `terminal-emulator/src/main/jni/Android.mk`.
  - Code for Android versions older than 8.0 (Oyster's minimum) removed from `terminal-view`,
    including `support/PopupWindowCompatGingerbread`.
  - `TerminalView`: optional bottom-anchored drawing (short output sits next to the keyboard),
    with touch, selection and scrolling mapped to match.
  - `TerminalView`: keyboards that hold words as "composing" text now send each character
    as it is typed.
  - `TerminalRow.isBlank()` made public.
  - `TerminalView`: a tap inside the command being typed moves the cursor there (sends
    Left/Right keys); the blink timer restarts on output; nothing is painted before a
    session is attached, so a background picture can show through.
  - `TerminalView`: after Enter at a shell prompt, redrawing waits (up to 300 ms) for the
    next prompt, so the prompt is replaced in one step instead of disappearing and coming back.
  - `TerminalEmulator`/`TerminalBuffer`/`TerminalRow`: OSC 133;B marks where typed input
    starts on a row (and counts prompts), and the mark moves with the text when the width
    changes; plus helpers to find it, find the end of a row's text and count characters
    between two cells.
- Based on Jack Palevich's Android Terminal Emulator (Apache License 2.0).

### PRoot (`app/src/main/jniLibs/<abi>/libproot.so`, `libproot-loader.so`)
- Licence: GNU General Public License v2.0
- Binary: Termux package `proot` 5.1.107.105, from https://packages.termux.dev/apt/termux-main
- Source: https://github.com/termux/proot, built with the recipe in
  https://github.com/termux/termux-packages (`packages/proot`)
- Changes: none to the program code. `tools/fetch-proot.sh` renames the files and uses
  `patchelf` to change the library name PRoot links against (`libtalloc.so.2` →
  `libtalloc.so`) and its library search path (`$ORIGIN`). PRoot runs as a separate
  program; Oyster does not link against it.

### talloc (`libtalloc.so`)
- Licence: GNU Lesser General Public License v3.0
- Binary: Termux package `libtalloc` 2.5.0
- Source: https://talloc.samba.org, recipe `packages/libtalloc` in termux-packages
- Changes: `patchelf` sets its soname to `libtalloc.so` and its search path to `$ORIGIN`.

### libandroid-shmem (`libandroid-shmem.so`)
- Licence: BSD 3-Clause
- Binary: Termux package `libandroid-shmem` 0.7
- Source: https://github.com/termux/libandroid-shmem
- Changes: `patchelf` sets its search path to `$ORIGIN`.

### Libraries
| Library | Licence |
|---|---|
| AndroidX (core, activity, fragment, biometric), Jetpack Compose, Material 3 | Apache License 2.0 |
| Kotlin standard library, kotlinx.coroutines | Apache License 2.0 |
| Apache Commons Compress | Apache License 2.0 |

### Colour themes
The Dracula, Tokyo Night, Catppuccin (Mocha) and Gruvbox themes use those projects'
published palettes (each MIT licensed): https://draculatheme.com,
https://github.com/enkia/tokyo-night-vscode-theme, https://catppuccin.com,
https://github.com/morhetz/gruvbox.

## Downloaded at setup

Only the systems the user chooses are downloaded. Each is pinned by URL and SHA-256 in
`app/src/main/java/app/oyster/terminal/runtime/Distro.kt`.

### Debian GNU/Linux 13 (trixie), slim root filesystem for arm64
- From Debian's official container image build (debuerreotype):
  https://github.com/debuerreotype/docker-debian-artifacts
- Each package's licence is in `/usr/share/doc/<package>/copyright` inside Debian.
  Sources: https://sources.debian.org

### Ubuntu Base 26.04 LTS for arm64
- Canonical's minimal root filesystem:
  https://cdimage.ubuntu.com/ubuntu-base/releases/26.04/release/
- Each package's licence is in `/usr/share/doc/<package>/copyright` inside Ubuntu.
  Sources: https://launchpad.net/ubuntu
- Ubuntu is a registered trademark of Canonical Ltd. Oyster is not affiliated with or
  endorsed by Canonical. After download, Oyster adjusts the system to run inside the
  app (network and apt settings, a shell profile, its `oy` helper), removes rarely used
  glibc text-encoding converters, and unpacks hard links as symlinks.

### Fedora 45 Container Base for arm64
- The image layer of Fedora's official container image
  (https://dl.fedoraproject.org/pub/fedora/linux/releases/45/Container/aarch64/images/,
  `Fedora-Container-Base-Generic-45-1.4.aarch64.oci.tar.xz`), downloaded by its SHA-256
  from https://registry.fedoraproject.org.
- Each package's licence is in `/usr/share/licenses/<package>` inside Fedora.
  Sources: https://src.fedoraproject.org
- Fedora is a trademark of Red Hat, Inc. Oyster is not affiliated with or endorsed by
  the Fedora Project or Red Hat.

### Alpine Linux 3.25 mini root filesystem for arm64
- https://dl-cdn.alpinelinux.org/alpine/v3.25/releases/aarch64/
- BusyBox (GPL-2.0), musl (MIT), apk-tools (GPL-2.0) and others; each package's licence
  is listed at https://pkgs.alpinelinux.org. Sources: https://gitlab.alpinelinux.org/alpine/aports

## Publishing

If you distribute the APK (for example on Google Play), the GPL and LGPL require you to
offer the corresponding source of PRoot and talloc. Links to the exact upstream versions
above, plus `tools/fetch-proot.sh`, cover this if you also keep copies of those sources
available for as long as you distribute that APK.
