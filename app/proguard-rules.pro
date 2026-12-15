# Oyster R8 rules. (The terminal library brings its own, in terminal-emulator/.)

# commons-compress refers to optional compressors that are not bundled; Oyster only reads
# and writes plain tar.gz.
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.objectweb.asm.**
-dontwarn org.osgi.**
