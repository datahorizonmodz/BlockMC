#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-or-later
# Usage: GRADLE_HOME=/path/to/gradle-8.11.1 bash tools/nbt-interop/test-host.sh <authored-fixture-dir> <reference-executable>
# Generates a disposable private library, an export, and a separate independent logical DB dump.
set -euo pipefail
: "${GRADLE_HOME:?Set GRADLE_HOME to the extracted Gradle 8.11.1 wrapper distribution}"
fixture=$(realpath "${1:?expected generated fixture dir}"); reference=$(realpath "${2:?expected native reference binary}")
[[ -f "$fixture/player-count-eight.nbt" && -d "$fixture/expected" && -x "$reference" ]]
base=$(cd "$(dirname "$0")/../.." && pwd)
dir=$(mktemp -d); trap 'rm -rf -- "$dir"' EXIT
lib="$GRADLE_HOME/lib"; java="${JAVA_HOME:+$JAVA_HOME/bin/}java"
std="$lib/kotlin-stdlib-2.0.20.jar"; junit="$lib/junit-4.13.2.jar:$lib/hamcrest-core-1.3.jar"
mkdir "$dir/classes"
src="$base/app/src/main/java/io/github/datahorizonmodz/blockmc"
"$java" -XX:ActiveProcessorCount=2 -Xmx512m -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-stdlib -no-reflect -jvm-target 17 -classpath "$std:$junit" -d "$dir/classes" \
  "$src"/nbt/*.kt "$src"/engine/{DbBytes,BedrockDb}.kt "$src"/storage/{WorldFiles,WorldStore}.kt \
  "$base"/app/src/test/java/io/github/datahorizonmodz/blockmc/nbt/*.kt "$base"/tools/nbt-interop/*.kt
"$java" -cp "$dir/classes:$std:$junit" org.junit.runner.JUnitCore io.github.datahorizonmodz.blockmc.nbt.BedrockNbtTest
"$java" -cp "$dir/classes:$std" io.github.datahorizonmodz.blockmc.nbt.interop.VerifyEditKt "$fixture" "$dir/output"
if [[ $# -ge 3 ]]; then
  "$java" -cp "$dir/classes:$std" io.github.datahorizonmodz.blockmc.nbt.interop.VerifyMetadataKt "$(realpath "$3")" "$dir/meta"
fi
mkdir "$dir/dump"; "$reference" dump "$dir/output/exported-world/db" "$dir/dump"
python3 - "$fixture" "$dir/dump" <<'PY'
from pathlib import Path
import sys
src, dump = map(Path, sys.argv[1:]); expected = src / 'expected'
names = (expected / 'keys').read_text().splitlines()
assert len(set(names)) == len(names) and set(names) == {p.name for p in dump.iterdir()}
for name in names:
    path = expected / name
    original = src / 'player-count-eight.nbt' if path.name == b'~local_player'.hex() else path
    assert original.read_bytes() == (dump / path.name).read_bytes(), path.name
print('Independent C++ readback PASS: identical key set; unchanged siblings; exact expected player value.')
PY
