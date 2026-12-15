#!/usr/bin/env bash
# Rebuilds app/src/main/jniLibs/<abi>/ from Termux's prebuilt PRoot packages.
#
# PRoot (GPL-2.0), talloc (LGPL-3.0) and libandroid-shmem (BSD-3-Clause) are shipped
# as separate programs inside the APK. Their sources are listed in THIRD_PARTY_NOTICES.md.
#
# The binaries are renamed to lib*.so so Android extracts them into the app's
# native-library directory, the only app directory Android lets an app execute from.
#
# Needs: curl, bsdtar (macOS tar), patchelf, shasum.
set -euo pipefail

ABI="${1:-arm64-v8a}"
case "$ABI" in
  arm64-v8a) ARCH=aarch64 ;;
  x86_64) ARCH=x86_64 ;;
  *) echo "unsupported ABI: $ABI" >&2; exit 1 ;;
esac

REPO=https://packages.termux.dev/apt/termux-main
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/app/src/main/jniLibs/$ABI"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

curl -sSfL "$REPO/dists/stable/main/binary-$ARCH/Packages" -o "$WORK/Packages"

fetch() { # name version
  local meta file sha version
  meta="$(awk -v p="$1" '$0=="Package: "p{f=1} f&&/^Version:/{print $2} f&&/^Filename:/{print $2} f&&/^SHA256:/{print $2} /^$/{f=0}' "$WORK/Packages")"
  version="$(echo "$meta" | sed -n 1p)"; file="$(echo "$meta" | sed -n 2p)"; sha="$(echo "$meta" | sed -n 3p)"
  [ -n "$file" ] || { echo "package $1 not found" >&2; exit 1; }
  if [ "$version" != "$2" ]; then
    echo "Termux now has $1 $version, not the pinned $2." >&2
    echo "Update the version here and in THIRD_PARTY_NOTICES.md and LicensesScreen.kt, then rerun." >&2
    exit 1
  fi
  echo "fetching $file"
  curl -sSfL "$REPO/$file" -o "$WORK/$1.deb"
  echo "$sha  $WORK/$1.deb" | shasum -a 256 -c - >/dev/null
  mkdir "$WORK/$1"
  (cd "$WORK/$1" && tar xf "../$1.deb" && tar xf data.tar.*)
}

# Pinned: the licence notices name these exact versions.
fetch proot 5.1.107.105
fetch libtalloc 2.5.0
fetch libandroid-shmem 0.7

U=data/data/com.termux/files/usr
mkdir -p "$OUT"
cp "$WORK/proot/$U/bin/proot" "$OUT/libproot.so"
cp "$WORK/proot/$U/libexec/proot/loader" "$OUT/libproot-loader.so"
cp "$(ls "$WORK/libtalloc/$U/lib/"libtalloc.so.2.* | head -1)" "$OUT/libtalloc.so"
cp "$WORK/libandroid-shmem/$U/lib/libandroid-shmem.so" "$OUT/libandroid-shmem.so"
chmod 644 "$OUT"/*.so

patchelf --replace-needed libtalloc.so.2 libtalloc.so "$OUT/libproot.so"
patchelf --set-soname libtalloc.so "$OUT/libtalloc.so"
for f in libproot.so libtalloc.so libandroid-shmem.so; do
  patchelf --set-rpath '$ORIGIN' "$OUT/$f"
done
echo "done: $OUT"
