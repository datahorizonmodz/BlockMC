#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Independent golden for Microsoft Parkour (MIT, pinned in SOURCE_MANIFEST).
Input: hex-named values dumped by the native reference CLI from a *copy*.
This is a fixture-specific test oracle, not an importer for arbitrary worlds.
Output: sorted chunk/local coordinates, actual top block name/height, stored 2D biome.
"""
import collections, io, pathlib, struct, sys

def take(s,n):
    if not 0<=n<=65536:raise ValueError('fixture length')
    b=s.read(n)
    if len(b)!=n:raise EOFError()
    return b
def num(s,fmt):
    return struct.unpack('<'+fmt,take(s,struct.calcsize('<'+fmt)))[0]
def string(s): return take(s,num(s,'H')).decode('utf-8')

def value(s,t):
    if t in (1,2,3,4,5,6): return num(s,'bhiqfd'[t-1])
    if t==8:return string(s)
    if t==10:
        out={}
        while (kind:=num(s,'B')):
            name=string(s)
            out[name]=value(s,kind)
        return out
    raise ValueError('unneeded palette value type on this reference fixture')

def terrain(raw):
    s=io.BytesIO(raw)
    if take(s,2)!=bytes((9,1)):raise ValueError('reference requires single-layer V9')
    sy=num(s,'b');header=num(s,'B');bits=header//2
    if header%2 or bits not in (1,2,3,4,5,6,8,16):raise ValueError('unexpected fixture packing')
    per=32//bits
    words=struct.unpack('<'+'I'*((4096+per-1)//per),take(s,4*((4096+per-1)//per)))
    palette=[]
    for _ in range(num(s,'i')):
        if num(s,'B')!=10:raise ValueError('expected compound')
        string(s);palette.append(value(s,10)['name'])
    if s.read(1):raise ValueError('unexpected trailing bytes')
    # Decode physical words in forward order first, then gather maxima in world coords.
    voxels=(palette[(w>>(bits*n)) % (1<<bits)] for w in words for n in range(per))
    for index,block in zip(range(4096),voxels):
        if block not in ('minecraft:air','minecraft:void_air','minecraft:cave_air'):
            yield (index >> 8,(index >> 4) & 15), ((sy*16)+(index & 15),block)

def main():
    values=pathlib.Path(sys.argv[1]);top=collections.defaultdict(dict);biomes={}
    for f in values.iterdir():
        k=bytes.fromhex(f.name)
        if len(k) not in (9,10):continue
        x,z=struct.unpack('<ii',k[:8]);t=k[8]
        if t==45:
            d=f.read_bytes()
            if len(d)==768:biomes[x,z]=d[512:]
        if t==47 and len(k)==10:
            byxz=top[x,z]
            for key,pair in terrain(f.read_bytes()):
                if key not in byxz or pair[0]>byxz[key][0]:byxz[key]=pair
    for (x,z),cols in sorted(top.items(),key=lambda e:(e[0][1],e[0][0])):
        for (lx,lz),(y,block) in sorted(cols.items(),key=lambda e:(e[0][1],e[0][0])):
            print(x,z,lx,lz,block,y,biomes[x,z][lz*16+lx],sep='\t')
if __name__=='__main__':main()
