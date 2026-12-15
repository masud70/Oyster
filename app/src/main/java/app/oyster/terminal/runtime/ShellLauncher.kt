package app.oyster.terminal.runtime

import android.content.Context
import android.os.Environment
import app.oyster.terminal.AppPaths
import app.oyster.terminal.Settings
import java.io.File
import java.util.TimeZone

/** What to run for a new terminal session. */
class LaunchSpec(
    val executable: String,
    val cwd: String,
    val args: Array<String>,
    val env: Array<String>,
)

class ShellLauncher(
    private val context: Context,
    private val paths: AppPaths,
    private val settings: Settings,
) {
    fun build(kind: ShellKind, bridgePort: Int, token: String): LaunchSpec = when (kind) {
        is ShellKind.Linux -> linux(kind.distro, bridgePort, token)
        ShellKind.Android -> android()
    }

    private fun linux(distro: Distro, bridgePort: Int, token: String): LaunchSpec {
        paths.ensureDirs()
        val rootfsDir = paths.rootfs(distro)
        RootfsSetup.refreshHelpers(rootfsDir, distro)
        val rootfs = rootfsDir.path
        // bash where the system has it (Alpine gets it with `apk add bash`), else its own sh.
        val shell = if (File(rootfsDir, "usr/bin/bash").exists() || File(rootfsDir, "bin/bash").exists()) "/bin/bash" else "/bin/sh"
        val args = arrayListOf(
            paths.proot.path,
            "--kill-on-exit",
            "--link2symlink",
            "-0",
            "-r", rootfs,
            "-L",
            "--sysvipc",
            "-b", "/dev",
            "-b", "/proc",
            "-b", "/sys",
            "-b", "/dev/urandom:/dev/random",
            "-b", "$rootfs/tmp:/dev/shm",
            "-b", "${paths.run.path}:/run/oyster",
        )
        args += RootfsSetup.fakeProcBinds(paths)
        if (settings.sharedStorage && StorageAccess.isGranted(context)) {
            File(rootfsDir, "root/storage").mkdirs()
            args += listOf("-b", "${Environment.getExternalStorageDirectory().path}:/root/storage")
        }
        args += listOf(
            "-w", "/root",
            "/usr/bin/env", "-i",
            "HOME=/root",
            "USER=root",
            "LOGNAME=root",
            "SHELL=$shell",
            "TERM=xterm-256color",
            "COLORTERM=truecolor",
            "LANG=C.UTF-8",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            "TMPDIR=/tmp",
            "TZ=${linuxTimeZone()}",
            "SSH_AUTH_SOCK=/run/oyster/agent.sock",
            "OYSTER_BRIDGE_PORT=$bridgePort",
            "OYSTER_TOKEN=$token",
            "OYSTER_SYSTEM=${distro.id}",
            shell, "-l",
        )
        val env = arrayOf(
            "PROOT_LOADER=${paths.prootLoader.path}",
            "PROOT_TMP_DIR=${paths.tmp.path}",
            "HOME=${paths.androidHome.path}",
            "TMPDIR=${paths.tmp.path}",
            "TERM=xterm-256color",
            "LANG=C.UTF-8",
            "PATH=/system/bin",
        )
        return LaunchSpec(paths.proot.path, paths.files.path, args.toTypedArray(), env)
    }

    private fun android(): LaunchSpec {
        paths.ensureDirs()
        // The real path (/data/data/...), which is what the shell reports as $PWD, so the
        // prompt can show the home folder as ~.
        val home = paths.androidHome.canonicalPath
        val rc = File(home, ".oyster_mkshrc")
        rc.writeText(ANDROID_RC)
        val env = arrayListOf(
            "ENV=${rc.path}",
            "OYSTER_PROMPT_FILE=${paths.promptPathFile.path}",
            "HOME=$home",
            "TMPDIR=${paths.tmp.path}",
            "TERM=xterm-256color",
            "LANG=C.UTF-8",
            "PATH=/system/bin:/system/xbin",
        )
        // Pass through what Android's own tools (am, pm, cmd) need to start.
        for (key in PASS_THROUGH) System.getenv(key)?.let { env += "$key=$it" }
        return LaunchSpec("/system/bin/sh", home, arrayOf("-sh"), env.toTypedArray())
    }

    companion object {
        /**
         * mksh start-up file for Android sessions: Android's own settings, then a
         * short coloured prompt that shows the home folder as ~ instead of its long path.
         * \u0001 marks the colour codes as invisible so line editing stays aligned.
         */
        private val ANDROID_RC = """
            # Written by Oyster. Changes are overwritten.
            [ -r /system/etc/mkshrc ] && . /system/etc/mkshrc
            alias ls='ls --color=auto'
            alias ll='ls -lh --color=auto'
            alias la='ls -lAh --color=auto'
            alias grep='grep --color=auto'
            # The folder shown follows Appearance > Prompt, read from a file the app writes.
            # Colour codes, kept in variables so the prompt below needs no nested quotes.
            __oy_user=${'$'}'\001\e[1;32m\001android\001\e[0m\001:'
            __oy_dir=${'$'}'\001\e[1;34m\001'
            __oy_end=${'$'}'\001\e[0m\001${'$'} \001\e]133;B\a\001'
            PS1=${'$'}'\001\r''${'$'}{|
                local m=name u=nouser d
                [[ -r ${'$'}OYSTER_PROMPT_FILE ]] && read -r m u <"${'$'}OYSTER_PROMPT_FILE"
                case ${'$'}m in
                full) d=${'$'}PWD ;;
                short) d=${'$'}{PWD/#"${'$'}HOME"/\~} ;;
                *) d=${'$'}{PWD##*/}; [[ -n ${'$'}d ]] || d=/ ;;
                esac
                REPLY=
                [[ ${'$'}u = user ]] && REPLY=${'$'}__oy_user
                REPLY+=${'$'}__oy_dir${'$'}d${'$'}__oy_end
            }'
        """.trimIndent() + "\n"

        private val PASS_THROUGH = listOf(
            "ANDROID_ROOT", "ANDROID_DATA", "ANDROID_ART_ROOT", "ANDROID_I18N_ROOT", "ANDROID_TZDATA_ROOT",
            "ANDROID_RUNTIME_ROOT", "ANDROID_ASSETS", "ANDROID_STORAGE", "EXTERNAL_STORAGE",
            "BOOTCLASSPATH", "DEX2OATBOOTCLASSPATH", "SYSTEMSERVERCLASSPATH",
        )
    }
}

/**
 * The phone's time zone as a zoneinfo name, so `date` matches the phone.
 * Android can report offsets like "GMT+05:30", which glibc would read with
 * the sign reversed: fall back to UTC for anything that is not a region name.
 */
internal fun linuxTimeZone(): String {
    val id = TimeZone.getDefault().id
    return if ('/' in id && id.all { it.isLetterOrDigit() || it in "/_+-" }) id else "UTC"
}
