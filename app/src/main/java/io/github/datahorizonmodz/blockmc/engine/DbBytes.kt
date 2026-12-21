// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.engine

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.zip.DataFormatException
import java.util.zip.Inflater

internal const val LIMIT = 12 * 1024 * 1024
internal fun guard(ok: Boolean, why: String = "Struktur LevelDB tidak dikenali") {
    if (!ok) throw IOException(why)
}
internal fun b(a: ByteArray, i: Int) = a[i].toInt() and 255
internal fun i32(a: ByteArray, i: Int) = b(a,i) or (b(a,i+1) shl 8) or (b(a,i+2) shl 16) or (b(a,i+3) shl 24)
internal fun i64(a: ByteArray, i: Int) = (i32(a,i).toLong() and 0xffffffffL) or (i32(a,i+4).toLong() shl 32)
internal class Cursor(val a: ByteArray, var p: Int = 0, val end: Int = a.size) {
    fun take(n: Int): Int { guard(n >= 0 && p in 0..end && n <= end-p); val o=p;p+=n;return o }
    fun byte() = b(a,take(1))
    fun u64(): Long {
        var v=0L
        for(s in 0..56 step 7) { val x=byte(); v=v or ((x and 127).toLong() shl s); if (x<128) return v }
        throw IOException("Varint terlalu panjang")
    }
    fun count(max: Int): Int {val v=u64();guard(v<=max.toLong());return v.toInt()}
    fun lengthBytes(max:Int):ByteArray { val n=count(max);val o=take(n);return a.copyOfRange(o,o+n) }
}
internal fun ByteArrayOutputStream.le32(v:Int){repeat(4){write(v ushr (it*8))}}
internal fun ByteArrayOutputStream.le64(v:Long){repeat(8){write((v ushr (it*8)).toInt())}}
internal fun ByteArrayOutputStream.var32(value:Int){var v=value;while(v>=128){write(v or 128);v=v ushr 7};write(v)}
internal object Checks {
    private val polynomial=0x82f63b78.toInt()
    private val t=IntArray(256){n->var c=n;repeat(8){c=(c ushr 1) xor if(c and 1 !=0) polynomial else 0};c}
    fun masked(type:Int, data:ByteArray, offset:Int, count:Int, typeFirst:Boolean):Int {
        var c=-1
        fun step(x:Int){c=(c ushr 8) xor t[(c xor x) and 255]}
        if(typeFirst)step(type)
        for(i in offset until offset+count)step(data[i].toInt())
        if(!typeFirst)step(type)
        return Integer.rotateRight(c.inv(),15)+0xa282ead8.toInt()
    }
}
internal fun readLog(file:File, check:()->Unit, consume:(ByteArray)->Unit) {
    guard(file.isFile)
    RandomAccessFile(file,"r").use { f ->
        val buf=ByteArray(32768)
        var fragmented:ByteArrayOutputStream?=null
        while(f.filePointer<f.length()) {
            check()
            val size=minOf(buf.size.toLong(),f.length()-f.filePointer).toInt()
            f.readFully(buf,0,size)
            var p=0
            while(p+7<=size) {
                val len=b(buf,p+4) or (b(buf,p+5) shl 8);val type=b(buf,p+6)
                if(type==0 && len==0){ break }
                guard(len<=size-p-7 && len<=LIMIT)
                guard(i32(buf,p)==Checks.masked(type,buf,p+7,len,true),"Checksum jurnal LevelDB tidak cocok")
                when(type) {
                    1 -> {guard(fragmented==null);consume(buf.copyOfRange(p+7,p+7+len))}
                    2 -> {guard(fragmented==null);fragmented=ByteArrayOutputStream();fragmented.write(buf,p+7,len)}
                    3,4 -> {val s=fragmented?:throw IOException("Fragmen jurnal hilang");guard(s.size()+len<=LIMIT);s.write(buf,p+7,len);if(type==4){consume(s.toByteArray());fragmented=null}}
                    else -> throw IOException("Tipe jurnal tidak didukung")
                }
                p+=7+len
            }
            while(p<size){guard(buf[p++]==0.toByte(),"Ekor jurnal tidak utuh")}
        }
        guard(fragmented==null,"Jurnal tidak utuh; tidak aman dibaca/ditulis")
    }
}
internal fun appendLog(file:File, record:ByteArray) {
    RandomAccessFile(file,"rw").use { out ->
        out.seek(out.length()); var pos=0;var begin=true
        while(pos<record.size){
            var space=32768-(out.filePointer%32768).toInt()
            if(space<7){out.write(ByteArray(space));space=32768}
            val n=minOf(space-7,record.size-pos)
            val type=if(begin && n==record.size)1 else if(begin)2 else if(pos+n==record.size)4 else 3
            val header=ByteArrayOutputStream(7).apply {le32(Checks.masked(type,record,pos,n,true));write(n);write(n ushr 8);write(type)}.toByteArray()
            out.write(header);out.write(record,pos,n);pos+=n;begin=false
        }
        out.fd.sync()
    }
}
internal fun expand(data:ByteArray, compression:Int):ByteArray {
    if(compression==0)return data
    guard(compression==2 || compression==4,"Kompresi SSTable belum didukung: "+compression)
    val inf=Inflater(compression==4)
    try {
        inf.setInput(data)
        val out=ByteArrayOutputStream(minOf(data.size*2,65536));val buf=ByteArray(8192)
        while(!inf.finished()){
            val n=inf.inflate(buf)
            guard(n>0 || inf.finished(),"Blok zlib tidak lengkap")
            guard(out.size()<=LIMIT-n,"Blok melebihi batas memori")
            out.write(buf,0,n)
        }
        guard(inf.remaining==0);return out.toByteArray()
    }catch(e:DataFormatException){throw IOException("Blok zlib tidak valid",e)}finally{inf.end()}
}
