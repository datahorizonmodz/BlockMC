#!/usr/bin/env python3
"""Build the pinned upstream C++ LevelDB only for host interoperability tests."""
import argparse
import concurrent.futures
import pathlib
import re
import subprocess
parser = argparse.ArgumentParser()
parser.add_argument("leveldb", type=pathlib.Path, help="Amulet-Team/leveldb-mcpe at the pin in docs/SOURCE_MANIFEST.json")
parser.add_argument("output", type=pathlib.Path, help="temporary directory outside the app project")
args = parser.parse_args()
src, out = args.leveldb.resolve(), args.output.resolve()
out.mkdir(parents=True, exist_ok=True)
# Upstream CMake target plus POSIX backend (no Windows sources); no Android JNI.
paths = re.findall(r'target_sources\(leveldb_mcpe PRIVATE ([^ )]+\.cc)\)', (src/'CMakeLists.txt').read_text())
paths = [p for p in paths if not any(t in p for t in ('port_win', 'env_win', 'win_logger'))]
flags = ['c++', '-std=c++17', '-O1', '-pthread', '-DLEVELDB_PLATFORM_POSIX','-DDLLX=', '-I'+str(src), '-I'+str(src/'include')]
def build(path):
    obj = out/(path.replace('/','_')+'.o')
    if not obj.exists():
        subprocess.run(flags+['-c', str(src/path), '-o', str(obj)],check=True)
    return obj
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
    objects = list(pool.map(build,paths))
subprocess.run(flags+[str(pathlib.Path(__file__).with_name('reference.cc')), *map(str,objects), '-lz', '-o', str(out/'reference')],check=True)
