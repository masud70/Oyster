<p align="center">
  <img src="site/icon.svg" width="96" alt="Oyster icon">
</p>

<h1 align="center">Oyster</h1>

<p align="center">
  <b>A real Linux terminal for your Android phone.</b><br>
  Debian, Ubuntu, Fedora or Alpine, without root, with a key vault for your SSH keys.
</p>

<p align="center">
  <a href="https://github.com/masud70/Oyster/releases/latest/download/Oyster.apk"><b>Download Oyster.apk</b></a>
  ·
  <a href="https://masud70.github.io/Oyster/">Website</a>
  ·
  <a href="https://github.com/masud70/Oyster/releases">All releases</a>
</p>

---

Oyster runs a full Linux system inside the app. Install `git`, Python, Node.js, `ssh`,
compilers and thousands of other tools with the same commands you would use on a
computer. Nothing outside the app is changed, and your phone does not need to be rooted.

- **Pick your Linux.** Debian, Ubuntu, Fedora and Alpine. Install one, or several side by side.
- **Tabs for sessions.** Open as many as you like, in any installed system or in Android's own shell.
- **Made for touch.** Tap inside a command to move the cursor there, and use the extra key row
  for Esc, Ctrl, Tab and the arrows.
- **Key vault.** SSH keys are created in your phone's secure hardware and never leave it.
  `ssh` and `git` use them automatically.
- **Talks to Android.** Copy to the clipboard, open files and links in other apps and show
  notifications, all from the command line.
- **Make it yours.** Eight colour themes, your own themes, a background photo, text size,
  cursor style and prompt options.

## Requirements

- Android 8.0 or newer
- A 64-bit ARM phone (arm64). Almost every phone from the last several years is one.
- About 2 MB for the app, plus room for the Linux system you choose (10 to 210 MB) and
  the software you install

## Install

1. On your phone, download **[Oyster.apk](https://github.com/masud70/Oyster/releases/latest/download/Oyster.apk)**.
2. Open the downloaded file. If Android asks, allow your browser or file manager to
   install apps.
3. Open Oyster and choose a Linux system.

**Updating:** download the newest `Oyster.apk` and install it over the old one. Your Linux
systems, files and settings stay.

<details>
<summary>Check the download (optional)</summary>

Every release lists the APK's SHA-256 checksum in `Oyster.apk.sha256`. On a computer:

```sh
sha256sum Oyster.apk        # macOS: shasum -a 256 Oyster.apk
```

The result should match the checksum on the release page.
</details>

## Choose a Linux system

The first time you open Oyster, it asks which system to install. You can add others later
from the **+** button → **Install another Linux**.

| System | Download | On your phone | Install software with | Good for |
|---|---|---|---|---|
| **Debian 13** | 30 MB | about 100 MB | `apt update && apt install NAME` | A stable, lean everyday system |
| **Ubuntu 26.04 LTS** | 35 MB | about 110 MB | `apt update && apt install NAME` | Following online guides, most of which use Ubuntu |
| **Fedora 45** | 69 MB | about 210 MB | `dnf install NAME` | The newest versions of software |
| **Alpine 3.25** | 4 MB | about 10 MB | `apk add NAME` | A tiny, quick system |

Each system is official and unmodified apart from small settings that let it run inside
the app. You don't have to install Linux at all: **Use Android for now** opens your phone's
own shell.

If you type a common command that isn't installed yet, Oyster tells you which package to
install:

```
root# python3
python3 is not installed. Install it with:
  apt update && apt install python3
```

> **Alpine** starts with BusyBox's small shell. Run `apk add bash` to get bash, colours
> and these install hints in new sessions.

## Using the terminal

- **New session:** tap **+** at the top and choose a system, or **Android**.
- **Switch sessions:** tap a tab, or open the menu (☰) to see them all.
- **Close a session:** tap ✕. If something is still running in it, Oyster asks first.
- **Move the cursor:** tap anywhere in the command you are typing.
- **Select and copy:** long-press the text.
- **Extra keys:** the row above the keyboard has Esc, Ctrl, Alt, Tab, Home, End, Page Up/Down and
  the arrows. Tap Ctrl, then a letter, for shortcuts like Ctrl+C. You can hide the row in Settings.
- **Zoom:** pinch to make the text larger or smaller.

Sessions keep running when you switch to another app. Oyster shows a notification while
sessions are open, so Android doesn't stop them.

## Your phone's files

Turn on **Settings → Phone storage in Linux** and allow access. Your phone's shared storage
(Downloads, Pictures, Documents…) then appears in Linux at `~/storage`:

```sh
cp ~/storage/Download/report.pdf .
```

## The `oy` command

`oy` connects Linux to Android. It works in every system Oyster installs.

| Command | What it does |
|---|---|
| `oy clip get` | Print the Android clipboard |
| `oy clip set TEXT` | Copy text to the clipboard (or pipe it in: `ls \| oy clip set`) |
| `oy open FILE` | Open a file in an Android app, e.g. `oy open photo.jpg` |
| `oy open URL` | Open a link in your browser |
| `oy notify TEXT` | Show a notification, e.g. when a long job ends: `make; oy notify done` |
| `oy vault get NAME` | Print a secret from the key vault |
| `oy vault list` | List the names of your secrets |
| `oy ssh-keys` | Print the public keys of your SSH keys |
| `oy help` | Show this list |

## Key vault

Open it from the menu (☰) → **Key vault**. It asks for your fingerprint or screen lock.

**SSH keys** are created in your phone's secure hardware (Android Keystore). The private
key can never be copied out, not even by Oyster. `ssh`, `git` and `scp` in every Linux
session use your keys automatically, with nothing to set up.

1. In the vault, tap **New SSH key**, give it a name (e.g. `github`) and choose
   **ECDSA**, which works with GitHub, GitLab and OpenSSH.
2. Tap the copy icon next to the key and add the public key to GitHub
   (Settings → SSH and GPG keys) or to a server's `~/.ssh/authorized_keys`.
3. Done: `git clone git@github.com:you/project.git` and `ssh you@server` just work.

**Secrets** hold API tokens, passwords and other values. They are encrypted and stored
outside Linux, so `rm -rf` can't touch them. Use them in scripts without writing them
into files:

```sh
export GITHUB_TOKEN="$(oy vault get GITHUB_TOKEN)"
```

**Export** saves your secrets to a file protected by a passphrase, and **Import** restores
them, for example on a new phone. SSH keys can't be exported: that is what keeps them
safe. Create a new key on the new phone instead.

## Appearance

Menu (☰) → **Appearance**:

- **Themes:** Oyster, Midnight, Tokyo Night, Catppuccin, Dracula, Gruvbox, Paper and
  Daylight. You can also make your own, with a colour picker that warns about
  hard-to-read colours. The whole app follows the terminal's colours.
- **Background:** *Pearl* (the Oyster pearl in rings of water, drawn in your theme's
  colours), your own photo, or none, with adjustable strength.
- **Text and cursor:** text size and cursor style (block, underline or bar).
- **Prompt:** show the folder name, the full path or the `~` path, and keep the prompt at
  the bottom next to the keyboard.

## Settings

| Setting | What it does |
|---|---|
| Extra keys | Show or hide the key row above the keyboard |
| Keep screen on | Stop the screen from turning off while Oyster is open |
| Vibrate on bell | A short vibration when a program rings the terminal bell |
| Phone storage in Linux | Shows your shared storage at `~/storage` |
| Wake lock | Keeps jobs running while the screen is off |
| Battery | Opens Android's battery setting for Oyster: choose *Unrestricted* for long jobs |

Each installed system has its own section:

- **Back up:** saves the whole system to a `.tar.gz` file you choose.
- **Restore:** replaces the system with a backup.
- **Free up space:** deletes downloaded package lists and packages, which the package
  manager downloads again when needed.
- **Reinstall:** starts fresh with a clean system.
- **Remove:** deletes the system and frees its storage.

## Tips and troubleshooting

**A long job stops with "signal 9".** Android 12 and newer limit how many background
processes an app may run. In Settings, tap **Jobs ending with "signal 9"** to copy the
fix, then run it once from a computer with USB debugging turned on:

```sh
adb shell settings put global settings_enable_monitor_phantom_procs false
```

Also set **Battery** to *Unrestricted* and turn on **Wake lock** for jobs that run with the
screen off.

**Some things don't work.** Oyster runs Linux without root using
[PRoot](https://proot-me.github.io), so programs that need the kernel's privileged
features won't run: `systemd` and services, `ping`, kernel modules, Docker, and mounting
disks. Heavy work such as large installs and builds is slower than on a computer.

**Is everything really root?** You are `root` inside Linux, but only inside the app. It
has no special rights on your phone.

**Uninstalling Oyster deletes everything in it**, including your Linux systems and the
key vault. Back up the systems in Settings, and export your secrets in the key vault, first.

## Privacy

Oyster has no accounts, ads, analytics or tracking. It connects to the internet only when
you ask it to: to download the Linux system you choose, and whatever you run yourself
(such as `apt install`). What it asks permission for, and why:

| Permission | Used for |
|---|---|
| Internet | Downloading Linux systems and anything you run in the terminal |
| Notifications | The "sessions running" notification and `oy notify` |
| All files access (optional) | `~/storage`, only if you turn on *Phone storage in Linux* |
| Fingerprint or screen lock | Unlocking the key vault |
| Run in the background, wake lock | Keeping sessions running when you leave the app |

## Open source

Oyster is free software, licensed under the [GNU General Public License v3.0](LICENSE).
You may use, study, share and change it; if you share a changed version, share its source
under the same licence.

It is built on open-source software: the terminal from
[Termux](https://github.com/termux/termux-app), [PRoot](https://proot-me.github.io), and the
Linux systems themselves. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for their
licences, and [BUILDING.md](BUILDING.md) to build Oyster yourself.

Found a bug or have an idea? [Open an issue](https://github.com/masud70/Oyster/issues).
