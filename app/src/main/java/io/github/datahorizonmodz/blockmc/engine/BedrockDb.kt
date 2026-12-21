// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.engine

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CancellationException

/** Immutable-generation reader. Does not acquire the game's lock, create a DB, repair it or run compaction.
 * Never use on a live world. Indexes key->bounded value location, not the entire contents of SSTables. */
class BedrockDb private constructor(private val dir: File, private val cancelled: () -> Boolean) : Closeable {
    private data class Handle(val offset:Long,val size:Int)
    private data class Slot(val seq:Long,val file:File?,val h:Handle?,val start:Int,val size:Int,val wal:ByteArray?) 
    private val entries=HashMap<String,Slot>()
    private val cache=object:LinkedHashMap<Pair<File,Handle>,ByteArray>(16,0.75f,true){}
    private var cacheBytes=0
    private var keyBytes=0
    private var walBytes=0
    private var lastSequence=0L
    private var currentLog:File?=null
    private var writeTailOK=false
    private var closed=false
    private fun check(){if(cancelled() || Thread.currentThread().isInterrupted)throw CancellationException("Pembacaan world dibatalkan")}
    private fun handle(c:Cursor)=Handle(c.u64(),c.count(LIMIT))
    private fun block(file:File,h:Handle,raf:RandomAccessFile):ByteArray {
        guard(h.offset>=0 && h.offset<=raf.length()-5L-h.size && h.size>0)
        raf.seek(h.offset);val src=ByteArray(h.size);raf.readFully(src);val kind=raf.readUnsignedByte()
        val crc=ByteArray(4);raf.readFully(crc);guard(i32(crc,0)==Checks.masked(kind,src,0,src.size,false),"Checksum SSTable tidak cocok")
        return expand(src,kind)
    }
    private fun walk(data:ByteArray, visit:(ByteArray,Int,Int)->Unit){
        guard(data.size>=8)
        val restarts=i32(data,data.size-4)
        guard(restarts in 1..(data.size-4)/4);val end=data.size-4-restarts*4
        guard(i32(data,end)==0)
        var last=-1; for(i in 0 until restarts){val r=i32(data,end+i*4);guard(r>last && (r<end || r==0 && end==0));last=r}
        val c=Cursor(data,0,end);var previous=ByteArray(0);var seq=0
        while(c.p<end){if(seq++%256==0) check();val shared=c.count(previous.size);val unique=c.count(8192);val length=c.count(LIMIT)
            guard(shared+unique<=8192);val o=c.take(unique);val key=previous.copyOf(shared+unique)
            System.arraycopy(data,o,key,shared,unique);previous=key
            visit(key,c.take(length),length)
        }
    }
    private fun put(key:ByteArray,offset:Int,len:Int,sequence:Long,file:File?,h:Handle?,start:Int,size:Int,walData:ByteArray?){
        guard(len in 1..8192 && sequence in 0..MAX_SEQ)
        lastSequence=maxOf(lastSequence,sequence)
        val id=String(key,offset,len,Charsets.ISO_8859_1);val old=entries[id]
        if(old!=null && old.seq>=sequence)return
        if(old==null){guard(entries.size<160000 && keyBytes<=10*1024*1024-len,"Indeks world melampaui batas pratinjau");keyBytes+=len}
        walBytes-=old?.wal?.size?:0
        val value=if(walData!=null && size>=0){
            guard(walBytes<=24*1024*1024-size,"Jurnal world melebihi batas memori")
            walBytes+=size;walData.copyOfRange(start,start+size)
        }else null
        entries[id]=Slot(sequence,file,h,start,size,value)
    }
    private fun table(file:File, expectedSize:Long){
        guard(file.length()==expectedSize && expectedSize>=48,"Ukuran tabel LevelDB berubah")
        RandomAccessFile(file,"r").use{f->
            val footer=ByteArray(48);f.seek(f.length()-48);f.readFully(footer)
            guard(i32(footer,40)==0x8b80fb57.toInt() && i32(footer,44)==0xdb477524.toInt(),"Magic SSTable tidak didukung")
            val c=Cursor(footer,0,40);handle(c);val idx=block(file,handle(c),f)
            walk(idx){_,off,n->
                check();val ic=Cursor(idx,off,off+n);val h=handle(ic);guard(ic.p==ic.end);val d=block(file,h,f)
                walk(d){k,o,l->
                    guard(k.size>=9);val packed=i64(k,k.size-8);val t=(packed and 255).toInt();guard(t==0 || t==1)
                    put(k,0,k.size-8,packed ushr 8,file,h,o,if(t==1)l else -1,null)
                }
            }
        }
    }
    private fun load(){
        val cur=File(dir,"CURRENT")
        guard(cur.isFile && cur.length() in 1..128,"CURRENT tidak valid")
        val manifest=cur.readText(Charsets.US_ASCII).trimEnd('\n','\r')
        guard(Regex("MANIFEST-[0-9]{1,18}").matches(manifest))
        val tables=LinkedHashMap<Pair<Int,Long>,Long>();var log=-1L;var prev=0L;var seenCmp=false;var next=-1L
        readLog(File(dir,manifest),::check){rec->val c=Cursor(rec)
            while(c.p<c.end)when(c.u64()){
                1L->{val cmp=c.lengthBytes(256).toString(Charsets.US_ASCII);guard(cmp=="leveldb.BytewiseComparator","Comparator tidak didukung");seenCmp=true}
                2L->log=c.u64()
                3L->next=c.u64()
                4L->{val s=c.u64();guard(s<=MAX_SEQ);lastSequence=maxOf(lastSequence,s)}
                5L->{c.count(16);c.lengthBytes(8192)}
                6L->{val level=c.count(16);val number=c.u64();tables.remove(level to number)}
                7L->{val level=c.count(16);val number=c.u64();val size=c.u64();c.lengthBytes(8192);c.lengthBytes(8192);guard(tables.size<32000);tables[level to number]=size}
                9L->prev=c.u64()
                else->throw IOException("Manifest memiliki fitur yang tidak dikenal")
            }
        }
        guard(seenCmp && log>=0L && next>=0L,"Manifest LevelDB tidak lengkap")
        for((id,size) in tables){check();val n=String.format(Locale.ROOT,"%06d",id.second)
            val ldb=File(dir,"$n.ldb");val sst=File(dir,"$n.sst");guard(ldb.isFile xor sst.isFile,"Tabel aktif tidak tersedia");table(if(ldb.isFile)ldb else sst,size)}
        val wal=Regex("([0-9]{1,18})\\.log");val logs=(dir.listFiles()?:throw IOException("Folder DB tidak tersedia")).mapNotNull { file->
            val n=wal.matchEntire(file.name)?.groupValues?.get(1)?.toLongOrNull()
            if(n!=null && (n>=log || n==prev) && file.isFile)n to file else null
        }.sortedBy{it.first}
        guard(logs.size<4096)
        for((_,file) in logs){readLog(file,::check){rec->
            val c=Cursor(rec);val seq=i64(rec,c.take(8));val count=i32(rec,c.take(4))
            guard(count in 0..160000 && seq in 0..MAX_SEQ-count)
            repeat(count){i->if(i%256==0)check();val tag=c.byte();guard(tag==0 || tag==1);val kl=c.count(8192);val ko=c.take(kl)
                val vl=if(tag==1)c.count(LIMIT) else -1;val vo=if(vl>=0)c.take(vl) else 0
                put(rec,ko,kl,seq+i,null,null,vo,vl,rec)
            };guard(c.p==c.end)
        }}
        currentLog=logs.lastOrNull()?.second
        writeTailOK=logs.lastOrNull()?.first==log && log>0 && log<next &&
            currentLog?.let { file -> // do not append past a zero-filled/preallocated log terminator.
                var used=0L;var clean=true
                RandomAccessFile(file,"r").use{f->while(used<f.length()){
                    val rem=32768L-(used%32768L)
                    if(rem<7){used+=rem;continue}
                    if(used+7>f.length()){clean=false;break}
                    f.seek(used+4);val n=f.readUnsignedByte() or (f.readUnsignedByte() shl 8);val t=f.readUnsignedByte()
                    if(t !in 1..4){clean=false;break};used+=7+n
                }}
                clean && used==file.length()
            }==true
    }
    @Synchronized fun get(key:ByteArray):ByteArray?{
        check(!closed);val s=entries[key.toString(Charsets.ISO_8859_1)]?:return null;if(s.size<0)return null
        s.wal?.let{return it.clone()};val f=s.file!!;val h=s.h!!;val k=f to h
        var d=cache[k]
        if(d==null){d=RandomAccessFile(f,"r").use{block(f,h,it)};if(d.size<=2*1024*1024){
            while(cacheBytes+d.size>2*1024*1024 || cache.size>=64){val it=cache.entries.iterator();if(!it.hasNext())break;cacheBytes-=it.next().value.size;it.remove()}
            cache[k]=d;cacheBytes+=d.size}}
        return d.copyOfRange(s.start,s.start+s.size)
    }
    @Synchronized fun forEachKey(cancelled:()->Boolean={false},visit:(ByteArray)->Unit){check(!closed);var n=0
        for((k,s) in entries){if(n++%128==0 && (cancelled()||Thread.currentThread().isInterrupted))throw CancellationException();if(s.size>=0)visit(k.toByteArray(Charsets.ISO_8859_1))}
    }
    @Synchronized override fun close(){closed=true;cache.clear();entries.clear();walBytes=0;cacheBytes=0}
    companion object {
        private const val MAX_SEQ=0x00ffffffffffffffL
        fun open(dbDir:File,cancelled:()->Boolean={false}):BedrockDb {
            val reader=BedrockDb(dbDir,cancelled);reader.load();return reader
        }
        /** App storage transaction supplies a disposable clone of the generation, never a SAF original. */
        fun replaceInStage(dbDir:File,key:ByteArray,expected:ByteArray,updated:ByteArray){
            val dir=dbDir.canonicalFile;val world=dir.parentFile;val gen=world?.parentFile
            guard(dir.name=="db" && world?.name=="world" && gen?.parentFile?.name=="generations" &&
                runCatching{UUID.fromString(gen.name).toString()==gen.name}.getOrDefault(false) &&
                File(gen,"EDITING").isFile,"Perubahan hanya pada transaksi salinan kerja")
            val id=key.toString(Charsets.US_ASCII)
            guard(id=="~local_player" || Regex("player_server_[A-Za-z0-9_:.+-]{1,160}").matches(id),"Record pemain tidak dikenal")
            guard(expected.size in 1..8*1024*1024 && updated.size in 1..8*1024*1024)
            open(dir).use{db->
                guard(db.writeTailOK && db.lastSequence<MAX_SEQ,"Jurnal tidak dapat ditulis dengan aman")
                guard(db.get(key)?.contentEquals(expected)==true,"Record telah berubah")
                val batch=ByteArrayOutputStream(updated.size+256).apply{le64(db.lastSequence+1);le32(1);write(1);var32(key.size);write(key);var32(updated.size);write(updated)}.toByteArray()
                appendLog(db.currentLog!!,batch)
            }
            open(dir).use{guard(it.get(key)?.contentEquals(updated)==true,"Verifikasi hasil edit gagal")}
        }
    }
}
