#!/bin/sh
# Validate the actual packaged APK. No upload, installation, or world access.
set -eu
apk=${1:-app/build/outputs/apk/debug/app-debug.apk}
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
test -f "$apk" || { echo "Missing APK: $apk" >&2; exit 1; }
test -n "$sdk" || { echo "Set ANDROID_HOME to your SDK directory" >&2; exit 1; }
bt="$sdk/build-tools/35.0.0"
badging=$("$bt/aapt" dump badging "$apk")
printf '%s\n' "$badging" | sed -n '1,6p'
printf '%s\n' "$badging" | grep -Fq "package: name='io.github.datahorizonmodz.blockmc' "
printf '%s\n' "$badging" | grep -Fq "targetSdkVersion:'36'"
# Check the compiled binary manifest, not the source declaration alone.
tree=$("$bt/aapt" dump xmltree "$apk" AndroidManifest.xml)
printf '%s\n' "$tree" | grep -Eq 'android:allowBackup.*\(type 0x12\)0x0$'
manifest=$("$bt/aapt" dump permissions "$apk")
printf '%s\n' "$manifest"
if printf '%s\n' "$manifest" | grep -Eq 'android\.permission\.(INTERNET|READ_EXTERNAL_STORAGE|WRITE_EXTERNAL_STORAGE|MANAGE_EXTERNAL_STORAGE|GET_ACCOUNTS|READ_LOGS)([^A-Z_]|$)'; then
    echo 'Unexpected network, storage, account or log privilege' >&2
    exit 1
fi
"$bt/apksigner" verify "$apk"
"$bt/zipalign" -c -P 16 4 "$apk"
python3 - "$apk" <<'PY'
import sys, struct, zipfile
with zipfile.ZipFile(sys.argv[1]) as apk:
    names = [n for n in apk.namelist() if n.startswith('lib/') and n.endswith('.so')]
    for name in names:
        data = apk.read(name)
        assert data.startswith(b'\x7fELF') and data[5] == 1, f'{name}: unsupported ELF'
        is64 = data[4] == 2
        assert is64 or data[4] == 1, f'{name}: ELF class'
        off, = struct.unpack_from('<Q' if is64 else '<I', data, 32 if is64 else 28)
        ent, cnt = struct.unpack_from('<HH', data, 54 if is64 else 42)
        segments = 0
        for i in range(cnt):
            start = off + i*ent
            if struct.unpack_from('<I', data, start)[0] != 1:
                continue
            segments += 1
            fmt = '<Q' if is64 else '<I'
            align = struct.unpack_from(fmt, data, start + (48 if is64 else 28))[0]
            assert align >= 16384, f'{name}: PT_LOAD alignment {align} < 16384'
        assert segments, f'{name}: missing PT_LOAD'
        print(name + ': ELF load segments aligned >= 16 KiB')
    print(f'APK inspection: {len(names)} packaged native libraries; ZIP alignment passed.')
PY
