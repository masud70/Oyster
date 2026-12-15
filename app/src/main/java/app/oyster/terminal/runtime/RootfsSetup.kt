package app.oyster.terminal.runtime

import android.system.Os
import app.oyster.terminal.AppPaths
import java.io.File
import java.io.FileInputStream

/** A shell `$` inside Kotlin's raw strings below. */
private const val D = "$"

/** Files Oyster writes into a Linux system so it works well inside PRoot on Android. */
object RootfsSetup {

    /** Run once after unpacking a fresh image or a backup. */
    fun configure(rootfs: File, distro: Distro) {
        writeFile(rootfs, "etc/resolv.conf", "nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
        writeFile(rootfs, "etc/hosts", "127.0.0.1 localhost\n::1 localhost ip6-localhost ip6-loopback\n")
        if (distro.packages == PackageManager.APT) {
            // apt drops privileges to the _apt user, which PRoot's simulated root cannot do.
            writeFile(rootfs, "etc/apt/apt.conf.d/99oyster", "APT::Sandbox::User \"root\";\n")
        }
        File(rootfs, "tmp").mkdirs()
        chmod(File(rootfs, "tmp"), 0x1FF)
        File(rootfs, "run/oyster").mkdirs()
        refreshHelpers(rootfs, distro)
    }

    /** Run before every session so app updates also update the helpers inside the system. */
    fun refreshHelpers(rootfs: File, distro: Distro) {
        writeFile(rootfs, "usr/local/bin/oy", OY_SCRIPT, mode = 0x1ED /* 0755 */)
        writeFile(rootfs, "etc/profile.d/oyster.sh", profile(distro))
        File(rootfs, "run/oyster").mkdirs()
        if (distro.packages == PackageManager.APT) slimEncodings(rootfs)
        // `python` and `pip` run Python 3 once it is installed, as on most computers.
        aliasCommand(rootfs, "python", "python3")
        aliasCommand(rootfs, "pip", "pip3")
        // Everything already runs as root; let `sudo cmd` work until sudo itself is installed.
        if (exists(File(rootfs, "usr/bin/sudo"))) {
            File(rootfs, "usr/local/bin/sudo").delete()
        } else {
            writeFile(rootfs, "usr/local/bin/sudo", SUDO_SHIM, mode = 0x1ED)
        }
    }

    /**
     * glibc ships ~250 text-encoding converters (19 MB). Keep the common ones, delete the rest,
     * and tell dpkg not to bring them back when libc6 is upgraded. Runs once per install.
     */
    private fun slimEncodings(rootfs: File) {
        val config = File(rootfs, "etc/dpkg/dpkg.cfg.d/oyster-slim")
        if (config.exists() && config.readText() == DPKG_SLIM) return
        writeFile(rootfs, "etc/dpkg/dpkg.cfg.d/oyster-slim", DPKG_SLIM)
        File(rootfs, "usr/lib").listFiles()?.forEach { lib ->
            File(lib, "gconv").listFiles()?.forEach { file ->
                if (file.name.endsWith(".so") && !KEPT_ENCODING.matches(file.name)) file.delete()
            }
        }
    }

    private val KEPT_ENCODING = Regex("""(ISO8859-.*|CP125.|UTF-.*|UNICODE|KOI8-[RU]|IBM437|IBM850)\.so""")

    private val DPKG_SLIM = """
        |# Written by Oyster: keep only common text-encoding converters.
        |path-exclude /usr/lib/*/gconv/*.so
        |path-include /usr/lib/*/gconv/ISO8859-*.so
        |path-include /usr/lib/*/gconv/CP125?.so
        |path-include /usr/lib/*/gconv/UTF-*.so
        |path-include /usr/lib/*/gconv/UNICODE.so
        |path-include /usr/lib/*/gconv/KOI8-R.so
        |path-include /usr/lib/*/gconv/KOI8-U.so
        |path-include /usr/lib/*/gconv/IBM437.so
        |path-include /usr/lib/*/gconv/IBM850.so
        |""".trimMargin()

    /** Links /usr/local/bin/[name] to /usr/bin/[target] while the target is installed and [name] is not. */
    private fun aliasCommand(rootfs: File, name: String, target: String) {
        val link = File(rootfs, "usr/local/bin/$name")
        val wanted = exists(File(rootfs, "usr/bin/$target")) && !exists(File(rootfs, "usr/bin/$name"))
        val present = exists(link)
        if (wanted && !present) {
            try { Os.symlink("/usr/bin/$target", link.path) } catch (_: Exception) {}
        } else if (!wanted && present && TarIO.isSymlink(link)) {
            link.delete()
        }
    }

    /** True if [file] exists, without following symlinks (they point inside Linux, not Android). */
    private fun exists(file: File) = try { Os.lstat(file.path); true } catch (_: Exception) { false }

    /**
     * Android hides some /proc files from apps; programs like `top` and `ps` read them.
     * Returns PRoot bind arguments for stand-ins of the ones this phone hides.
     */
    fun fakeProcBinds(paths: AppPaths): List<String> {
        val binds = ArrayList<String>()
        for ((name, content) in FAKE_PROC) {
            val real = File("/proc/$name")
            if (canRead(real)) continue
            val fake = File(paths.fakeProc, name.replace('/', '_'))
            if (!fake.exists()) {
                fake.parentFile?.mkdirs()
                fake.writeText(content)
            }
            binds += "-b"
            binds += "${fake.path}:/proc/$name"
        }
        return binds
    }

    private fun canRead(file: File): Boolean =
        try { FileInputStream(file).use { it.read() }; true } catch (e: Exception) { false }

    private fun writeFile(rootfs: File, relative: String, content: String, mode: Int = 0x1A4 /* 0644 */) {
        val file = File(rootfs, relative)
        file.parentFile?.mkdirs()
        // Write beside it, then rename over it: a failed write (a full disk) leaves the old
        // file in place, and a symlink there (e.g. resolv.conf) is replaced, not written through.
        val temp = File(file.parentFile, ".${file.name}.oyster-new")
        try {
            temp.writeText(content)
            chmod(temp, mode)
            Os.rename(temp.path, file.path)
        } finally {
            temp.delete()
        }
    }

    private fun chmod(file: File, mode: Int) {
        try { Os.chmod(file.path, mode) } catch (_: Exception) {}
    }

    private val FAKE_PROC = listOf(
        "loadavg" to "0.12 0.07 0.02 2/165 765\n",
        "stat" to """
            cpu  1957 0 2877 93280 262 342 254 87 0 0
            cpu0 31 0 226 12027 82 10 4 9 0 0
            intr 63361 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0
            ctxt 38014093
            btime 1700000000
            processes 26442
            procs_running 1
            procs_blocked 0
            softirq 75663 0 5903 6 25375 10774 0 243 11685 0 21677
        """.trimIndent() + "\n",
        "uptime" to "124.08 932.80\n",
        "vmstat" to "nr_free_pages 136447\nnr_inactive_anon 0\nnr_active_anon 0\npgpgin 0\npgpgout 0\npswpin 0\npswpout 0\n",
        "sys/kernel/cap_last_cap" to "40\n",
    )

    /** Packages that provide common commands, per package manager. */
    private class Hint(val commands: String, val apt: String, val dnf: String, val apk: String) {
        constructor(commands: String) : this(commands, commands, commands, commands)
        fun name(pm: PackageManager) = when (pm) {
            PackageManager.APT -> apt
            PackageManager.DNF -> dnf
            PackageManager.APK -> apk
        }
    }

    private val HINTS = listOf(
        Hint("python|python3", "python3", "python3", "python3"),
        Hint("pip|pip3", "python3-pip", "python3-pip", "py3-pip"),
        Hint("node|nodejs", "nodejs", "nodejs", "nodejs"),
        Hint("npm|npx", "npm", "npm", "npm"),
        Hint("gcc|g++|cc|c++|make", "build-essential", "gcc-c++ make", "build-base"),
        Hint("java|javac", "default-jdk", "java-latest-openjdk-devel", "openjdk25"),
        Hint("go", "golang", "golang", "go"),
        Hint("cargo|rustc", "cargo", "cargo", "cargo"),
        Hint("vim|vi", "vim", "vim-enhanced", "vim"),
        Hint("ssh|scp|ssh-keygen|ssh-add", "openssh-client", "openssh-clients", "openssh-client"),
        Hint("ping", "iputils-ping", "iputils", "iputils"),
        Hint("ip", "iproute2", "iproute", "iproute2"),
        Hint("ps|top|free|kill|pkill|watch", "procps", "procps-ng", "procps-ng"),
        Hint("man", "man-db", "man-db", "man-db"),
        Hint("sqlite3", "sqlite3", "sqlite", "sqlite"),
        Hint("lua|lua5.4", "lua5.4", "lua", "lua5.4"),
        Hint("clang", "clang", "clang", "cmd:clang"),
        Hint("php", "php", "php", "cmd:php"),
        Hint("ffmpeg", "ffmpeg", "ffmpeg-free", "ffmpeg"),
        Hint("nano|curl|wget|git|htop|tmux|screen|zip|unzip|jq|rsync|less|file|tree|ruby|perl|neovim"),
    )

    private fun profile(distro: Distro): String {
        val pm = distro.packages
        val install = pm.install.replace("NAME", "%s")
        val hints = HINTS.joinToString("\n") { hint ->
            val pkg = hint.name(pm).let { if (it == hint.commands) "${D}1" else it }
            "                    ${hint.commands}) pkg=\"$pkg\" ;;"
        }
        return """
        # Written by Oyster. Changes are overwritten; put your own settings in ~/.bashrc
        # (or ~/.profile when the shell is not bash).
        export COLORTERM=truecolor
        export LESS=-R
        # The folder shown follows Appearance > Prompt, read from a file the app writes.
        __oyster_prompt_mode() {
            __oyster_mode=name __oyster_user=nouser
            [ -r /run/oyster/prompt-path ] && read -r __oyster_mode __oyster_user < /run/oyster/prompt-path
        }
        if [ -n "${D}BASH_VERSION" ] && [ -n "${D}PS1" ]; then
            # Green user, blue folder; what you type is cyan, output is plain.
            # OSC 133;B marks where typing starts, so tapping moves the cursor within the command.
            # The colours come from the theme's palette, so they follow Appearance.
            # The folder goes into PS1 as a variable, so folder names are never run as code.
            __oyster_prompt() {
                local folder who
                __oyster_prompt_mode
                case "${D}__oyster_mode" in
                    short) folder='\w' ;;
                    full) __oyster_dir="${D}PWD"; folder='${D}{__oyster_dir}' ;;
                    *) __oyster_dir="${D}{PWD##*/}"; [ -n "${D}__oyster_dir" ] || __oyster_dir=/; folder='${D}{__oyster_dir}' ;;
                esac
                who='\[\e[1;32m\]\u@oyster\[\e[0m\]:'
                [ "${D}__oyster_user" = user ] || who=
                PS1="${D}who"'\[\e[1;34m\]'"${D}folder"'\[\e[0m\]\${D} \[\e[36m\e]133;B\a\]'
            }
            PROMPT_COMMAND="__oyster_prompt${D}{PROMPT_COMMAND:+; ${D}PROMPT_COMMAND}"
            PS0='\e[0m'
            command -v dircolors >/dev/null && eval "${D}(dircolors -b)"
            alias ls='ls --color=auto'
            alias ll='ls -lh --color=auto'
            alias la='ls -lAh --color=auto'
            alias grep='grep --color=auto'
            alias diff='diff --color=auto'
            alias ip='ip -color=auto'
            # Minimal images (Fedora's) leave out ncurses' clear.
            command -v clear >/dev/null || alias clear="printf '\\e[H\\e[2J\\e[3J'"

            # Suggest the package for common commands that are not installed yet.
            command_not_found_handle() {
                printf '\e[0m'
                local pkg=
                # python and pip right after installing Python 3, before the next session links them.
                if [ "${D}1" = python ] && command -v python3 >/dev/null; then python3 "${D}{@:2}"; return; fi
                if [ "${D}1" = pip ] && command -v pip3 >/dev/null; then pip3 "${D}{@:2}"; return; fi
                case "${D}1" in
$hints
                esac
                if [ -n "${D}pkg" ]; then
                    printf '%s is not installed. Install it with:\n  \e[36m$install\e[0m\n' "${D}1" "${D}pkg" >&2
                else
                    printf '%s: command not found\n' "${D}1" >&2
                fi
                return 127
            }
        elif [ -n "${D}PS1" ]; then
            # BusyBox ash (Alpine without bash): the same prompt, built at each prompt by a function.
            # Escapes are real control characters, so no shell needs to understand \e.
            __oyster_esc=${D}(printf '\033')
            __oyster_bel=${D}(printf '\007')
            __oyster_ps1() {
                __oyster_prompt_mode
                case "${D}__oyster_mode" in
                    short) case "${D}PWD" in "${D}HOME"|"${D}HOME"/*) __oyster_dir="~${D}{PWD#"${D}HOME"}" ;; *) __oyster_dir="${D}PWD" ;; esac ;;
                    full) __oyster_dir="${D}PWD" ;;
                    *) __oyster_dir="${D}{PWD##*/}"; [ -n "${D}__oyster_dir" ] || __oyster_dir=/ ;;
                esac
                # printf turns \\[ into \[: \[ ... \] tell the line editor that colour codes take no space.
                [ "${D}__oyster_user" = user ] &&
                    printf '\\[%s[1;32m\\]%s@oyster\\[%s[0m\\]:' "${D}__oyster_esc" "${D}USER" "${D}__oyster_esc"
                # Typed text stays plain: ash has no PS0 to end a colour before the output.
                printf '\\[%s[1;34m\\]%s\\[%s[0m\\]# \\[%s]133;B%s\\]' "${D}__oyster_esc" "${D}__oyster_dir" \
                    "${D}__oyster_esc" "${D}__oyster_esc" "${D}__oyster_bel"
            }
            PS1='${D}(__oyster_ps1)'
            alias ls='ls --color=auto'
            alias ll='ls -lh --color=auto'
            alias la='ls -lAh --color=auto'
        fi
        if [ -t 1 ] && [ ! -e "${D}HOME/.oyster_welcomed" ]; then
            printf '\n\e[1mWelcome to Oyster\e[0m · ${distro.shortName}\n\n'
            printf 'Install software   \e[36m${pm.install}\e[0m\n'
            printf 'Vault, clipboard   \e[36moy help\e[0m\n\n'
            touch "${D}HOME/.oyster_welcomed" 2>/dev/null
        fi
    """.trimIndent() + "\n"
    }

    // Everything in Oyster already runs as (simulated) root.
    private val SUDO_SHIM = """
        #!/bin/sh
        # Written by Oyster: you are already root here, so sudo just runs the command.
        # Installing the real sudo package replaces this.
        while [ ${'$'}# -gt 0 ]; do
            case "${'$'}1" in
                -u|-g|-p|-C|-h|-r|-t|-U) shift 2 ;;
                --) shift; break ;;
                -*) shift ;;
                *) break ;;
            esac
        done
        [ ${'$'}# -gt 0 ] || { echo "usage: sudo COMMAND" >&2; exit 1; }
        exec "${'$'}@"
    """.trimIndent() + "\n"

    // Talks to the app over 127.0.0.1: through bash's /dev/tcp where bash is installed, else
    // through BusyBox nc (Alpine). Written for any POSIX sh, so it needs no extra packages.
    // Every request carries the app's secret token, given only to its own sessions; other apps cannot use the bridge.
    private val OY_SCRIPT = """
        #!/bin/sh
        # oy: talk to the Oyster app from Linux. Written by Oyster; changes are overwritten.
        if [ -z "${D}{BASH_VERSION:-}" ] && command -v bash >/dev/null 2>&1; then exec bash "${D}0" "${D}@"; fi
        set -u

        die() { echo "oy: ${D}*" >&2; exit 1; }

        usage() {
            cat <<'EOF'
        oy: talk to the Oyster app

          oy vault get NAME
              print a secret from the key vault
          oy vault list
              list secret names
          oy ssh-keys
              print the vault's SSH public keys
          oy open URL|FILE
              open a link or file in an Android app
          oy clip get
          oy clip set [TEXT]
              read or set the Android clipboard
              (set reads stdin when TEXT is absent)
          oy notify TEXT
              show an Android notification

        ssh and git use the vault's SSH keys
        automatically. Manage keys and secrets in
        the app: menu > Key vault.
        EOF
        }

        # Sends one request and prints the reply line: "OK BASE64" or "ERR MESSAGE".
        send() {
            if [ -n "${D}{BASH_VERSION:-}" ]; then
                { exec 3<>"/dev/tcp/127.0.0.1/${D}OYSTER_BRIDGE_PORT"; } 2>/dev/null || return 1
                printf '%s\n' "${D}1" >&3
                IFS= read -r reply <&3 || return 1
                exec 3<&- 3>&-
                printf '%s\n' "${D}reply"
            else
                printf '%s\n' "${D}1" | nc 127.0.0.1 "${D}OYSTER_BRIDGE_PORT" 2>/dev/null
            fi
        }

        request() {
            [ -n "${D}{OYSTER_BRIDGE_PORT:-}" ] && [ -n "${D}{OYSTER_TOKEN:-}" ] || die "not running inside an Oyster session"
            arg=${D}(printf '%s' "${D}{2-}" | base64 | tr -d '\n')
            reply=${D}(send "${D}(printf '%s\n%s %s %s' "${D}OYSTER_TOKEN" "${D}1" "${D}arg" "${D}{OYSTER_SYSTEM:-}")") ||
                die "cannot reach the Oyster app"
            [ -n "${D}reply" ] || die "no reply from the Oyster app"
            status=${D}{reply%% *}
            body=
            case "${D}reply" in *" "*) body=${D}{reply#* } ;; esac
            if [ "${D}status" = OK ]; then
                if [ -n "${D}body" ]; then printf '%s' "${D}body" | base64 -d; printed=1; fi
                return 0
            fi
            die "${D}{body:-request failed}"
        }

        printed=0
        newline_if_tty() { [ "${D}printed" = 1 ] && [ -t 1 ] && echo; return 0; }

        case "${D}{1:-help}" in
            vault)
                case "${D}{2:-}" in
                    get) [ -n "${D}{3:-}" ] || die "usage: oy vault get NAME"
                         request vault-get "${D}3" && newline_if_tty ;;
                    list) request vault-list "" && newline_if_tty ;;
                    *) die "usage: oy vault get NAME | oy vault list" ;;
                esac ;;
            ssh-keys) request ssh-keys "" && newline_if_tty ;;
            open)
                [ -n "${D}{2:-}" ] || die "usage: oy open URL|FILE"
                target="${D}2"
                case "${D}target" in
                    *://*|mailto:*|tel:*|geo:*) ;;
                    *) [ -e "${D}target" ] || die "${D}target: no such file or directory"
                       case "${D}target" in -*) target="./${D}target" ;; esac
                       target="${D}(realpath "${D}target")" || exit 1 ;;
                esac
                request open "${D}target" ;;
            clip)
                case "${D}{2:-}" in
                    get) request clip-get "" && newline_if_tty ;;
                    set) if [ ${D}# -ge 3 ]; then shift 2; text="${D}*"; else text="${D}(cat)"; fi
                         request clip-set "${D}text" ;;
                    *) die "usage: oy clip get | oy clip set [TEXT]" ;;
                esac ;;
            notify) [ ${D}# -ge 2 ] || die "usage: oy notify TEXT"
                    shift; request notify "${D}*" ;;
            help|-h|--help) usage ;;
            *) die "unknown command: ${D}1 (try: oy help)" ;;
        esac
    """.trimIndent() + "\n"
}
