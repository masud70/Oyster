package app.oyster.terminal.runtime

/**
 * A Linux system Oyster can install: the distribution's own official minimal image for
 * arm64 (a .tar.gz), pinned by hash. Each lives in its own folder, so several can be
 * installed at once. Adding one needs only an entry here (and a folder in file_paths.xml),
 * as long as its package manager is one of [PackageManager].
 */
enum class Distro(
    /** Folder name and stable id. Never change it: installed systems are found by it. */
    val id: String,
    /** Session tabs: "Debian 1". */
    val label: String,
    val shortName: String,
    val fullName: String,
    val summary: String,
    val url: String,
    val sha256: String,
    val sizeBytes: Long,
    /** Storage used once installed, roughly, before adding software. */
    val installedMb: Int,
    val packages: PackageManager = PackageManager.APT,
) {
    DEBIAN(
        id = "debian",
        label = "Debian",
        shortName = "Debian 13",
        fullName = "Debian 13 (trixie)",
        summary = "Stable and lean",
        url = "https://raw.githubusercontent.com/debuerreotype/docker-debian-artifacts/" +
            "657d5664bd8e7d6833fa48225b8110774cc17666/trixie/slim/oci/blobs/rootfs.tar.gz",
        sha256 = "48fb00926fe468d83ca04ee6775f36350d17e0f328dfcb03aadb5de0c52ae3f6",
        sizeBytes = 30_198_034L,
        installedMb = 100,
    ),
    UBUNTU(
        id = "ubuntu",
        label = "Ubuntu",
        shortName = "Ubuntu 26.04",
        fullName = "Ubuntu 26.04 LTS",
        summary = "Newer software; most online guides use it",
        url = "https://cdimage.ubuntu.com/ubuntu-base/releases/26.04/release/ubuntu-base-26.04.1-base-arm64.tar.gz",
        sha256 = "5a1906794ced63a71a8119c3f211ef5f0bbe0a243001b4bbd41fdf80c5b219fd",
        sizeBytes = 35_092_106L,
        installedMb = 110,
    ),
    FEDORA(
        id = "fedora",
        label = "Fedora",
        shortName = "Fedora 45",
        fullName = "Fedora 45",
        summary = "The newest software; uses dnf instead of apt",
        // The image layer of Fedora-Container-Base-Generic-45-1.4.aarch64.oci.tar.xz from
        // dl.fedoraproject.org, served as a plain .tar.gz by Fedora's registry.
        url = "https://registry.fedoraproject.org/v2/fedora/blobs/" +
            "sha256:76862c6027bc2b00995fa5242bc2faf4da3d6d0ac003317bab14651c9da9593c",
        sha256 = "76862c6027bc2b00995fa5242bc2faf4da3d6d0ac003317bab14651c9da9593c",
        sizeBytes = 69_920_952L,
        installedMb = 210,
        packages = PackageManager.DNF,
    ),
    ALPINE(
        id = "alpine",
        label = "Alpine",
        shortName = "Alpine 3.25",
        fullName = "Alpine Linux 3.25",
        summary = "Tiny and quick to set up; uses apk and BusyBox instead of apt and bash",
        url = "https://dl-cdn.alpinelinux.org/alpine/v3.25/releases/aarch64/alpine-minirootfs-3.25.0-aarch64.tar.gz",
        sha256 = "d5b86450b26f7c28fd3a9384615e5b7054d1fb16addcabd8444478598dfb7672",
        sizeBytes = 4_043_683L,
        installedMb = 10,
        packages = PackageManager.APK,
    );

    val downloadMb: Int get() = maxOf(1, (sizeBytes / 1_000_000).toInt())

    companion object {
        fun byId(id: String): Distro? = entries.firstOrNull { it.id == id }
    }
}

/** How a system installs software, for hints, the welcome text and "Free up space". */
enum class PackageManager(
    val command: String,
    /** Installs one package; NAME is replaced. */
    val install: String,
    /** Caches that the package manager downloads again when needed, relative to the root. */
    val caches: List<String>,
    val cacheNote: String,
) {
    APT(
        "apt", "apt update && apt install NAME",
        listOf("var/lib/apt/lists", "var/cache/apt"),
        "Run apt update before installing packages again.",
    ),
    DNF(
        "dnf", "dnf install NAME",
        listOf("var/cache/libdnf5", "var/cache/dnf"),
        "dnf downloads the package lists again on its next install.",
    ),
    APK(
        "apk", "apk add NAME",
        listOf("var/cache/apk"),
        "Run apk update before installing packages again.",
    ),
}

/** What a session runs: a Linux system, or the phone's own shell. */
sealed interface ShellKind {
    val label: String

    data class Linux(val distro: Distro) : ShellKind {
        override val label: String get() = distro.label
    }

    data object Android : ShellKind {
        override val label = "Android"
    }
}
