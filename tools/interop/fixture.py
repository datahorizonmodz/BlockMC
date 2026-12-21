#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Original authored data, emitted via an independent native Bedrock LevelDB writer.
Not a game-generated save. No textures, accounts or other personal data.
"""
import argparse
import pathlib
import struct
import subprocess

def le(fmt,*n): return struct.pack('<'+fmt,*n)
def utf(s):
    raw=s.encode('utf-8')
    return le('H',len(raw))+raw

def tag(t,n,v): return bytes([t])+utf(n)+v
def compound(*fields): return b''.join(fields)+b'\0'
def root(*fields): return tag(10,'',compound(*fields))
def string(k,v): return tag(8,k,utf(v))
def integer(k,v): return tag(3,k,le('i',v))
def byte(k,v): return tag(1,k,le('b',v))
def vec(v): return tag(9,'Pos',bytes([5])+le('i',3)+le('fff',*v))
def item(count):
    return compound(byte('Slot',0),byte('Count',count),string('Name','minecraft:stone'),tag(2,'Damage',le('h',0)),string('UnrecognizedField','preserve'))

def player(count):
    return root(integer('DimensionId',0),vec((-47.5,-56.0,-78.5)),
        tag(9,'Inventory',bytes([10])+le('i',1)+item(count)), string('FixtureField','untouched'))
def palette(name): return root(string('name',name),tag(10,'states',compound()),integer('version',18163713))
def subchunk():
    # Overworld local X=3,Z=7 has elevated stone at local Y=12; stone at Y=0..4 on all columns.
    values=[1 if y<=4 or (x==3 and z==7 and y==12) else 0 for x in range(16) for z in range(16) for y in range(16)]
    words=b''.join(le('I',sum((v&1)<<i for i,v in enumerate(values[n:n+32]))) for n in range(0,4096,32))
    return bytes([9,1,252,2])+words+le('i',2)+palette('minecraft:air')+palette('minecraft:stone')
def data3():
    return le('256h',*([5]*256))+bytes([1])+le('i',4)+bytes([255]*23)
def run():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('reference',type=pathlib.Path);p.add_argument('destination',type=pathlib.Path);a=p.parse_args()
    out=a.destination.resolve();out.mkdir(parents=True,exist_ok=False)
    rec=out/'expected';rec.mkdir();world=out/'world';world.mkdir()
    name='BlockMC authored interoperability fixture';(world/'levelname.txt').write_text(name,encoding='utf-8')
    dat=root(string('LevelName',name),integer('StorageVersion',10));(world/'level.dat').write_bytes(le('ii',10,len(dat))+dat)
    key=le('ii',-3,-5)
    actor_id=bytes.fromhex('0102030405060708') # opaque actor storage UID, not an account identifier
    recs={key+b'/\xfc':subchunk(),key+b'+':data3(),key+b',':bytes([40]),
          b'~local_player':player(7),b'blockmc:opaque':b'\xde\xad\x00\xbe\xef',
          b'digp'+key:actor_id,b'actorprefix'+actor_id:root(string('identifier','minecraft:pig'),vec((-45.5,-58.0,-72.5))),
          key+b'1':root(string('id','Chest'),integer('x',-46),integer('y',-58),integer('z',-74))}
    for k,v in recs.items(): (rec/k.hex()).write_bytes(v)
    (rec/'keys').write_text(''.join(k.hex()+'\n' for k in sorted(recs)),encoding='ascii')
    (out/'player-count-eight.nbt').write_bytes(player(8))
    subprocess.run([str(a.reference.resolve()),'write',str(world/'db'),str(rec)],check=True)
    # Opening a LevelDB with another implementation can rotate WAL/manifest. Only dump a copy.
    import tempfile,shutil
    with tempfile.TemporaryDirectory() as tmp:
        copied=pathlib.Path(tmp)/'db';shutil.copytree(world/'db',copied)
        dumped=pathlib.Path(tmp)/'dump';dumped.mkdir()
        subprocess.run([str(a.reference.resolve()),'dump',str(copied),str(dumped)],check=True)
        found={bytes.fromhex(f.name):f.read_bytes() for f in dumped.iterdir()}
        if found!=recs: raise RuntimeError('Native roundtrip did not preserve all eight records')
    # One separate database demonstrates SSTable/WAL precedence and a tombstone.
    latest=out/'latest';shutil.copytree(world,latest)
    subprocess.run([str(a.reference.resolve()),'update',str(latest/'db'),str(out)],check=True)
    with tempfile.TemporaryDirectory() as tmp:
        dest=pathlib.Path(tmp);copied=dest/'db';shutil.copytree(latest/'db',copied)
        dumped=dest/'dump';dumped.mkdir()
        subprocess.run([str(a.reference.resolve()),'dump',str(copied),str(dumped)],check=True)
        logical=dict(recs);logical.pop(b'blockmc:opaque');logical[b'~local_player']=player(8)
        if {bytes.fromhex(f.name):f.read_bytes() for f in dumped.iterdir()}!=logical:
            raise RuntimeError('Native update/tombstone precedence mismatch')
    print('Native write/reopen: 8/8 authored records verified byte-for-byte; update/delete reopens as 7/7.')
if __name__=='__main__':run()
