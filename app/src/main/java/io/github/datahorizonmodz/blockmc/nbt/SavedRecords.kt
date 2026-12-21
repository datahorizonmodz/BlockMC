// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.nbt

import io.github.datahorizonmodz.blockmc.engine.BedrockDb
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Snapshot browser, not an inference about spawned entities or generated structures. */
class SavedRecord internal constructor(val label:String,val isContainer:Boolean, internal val key:ByteArray,
    internal val offset:Int,internal val digest:ByteArray)
data class RecordPage(val records:List<SavedRecord>,val limited:Boolean,val skipped:Int)
object SavedRecords {
    private val prefix="actorprefix".toByteArray(Charsets.US_ASCII)
    private fun actor(k:ByteArray)=k.size==prefix.size+8 && prefix.indices.all{k[it]==prefix[it]}
    private fun chunk(k:ByteArray)= (k.size==9 || k.size==13) && k.last()==0x31.toByte()
    private class Limit:RuntimeException()
    fun listIn(workDir:File,cancelled:()->Boolean={false}):RecordPage {
        val found=mutableListOf<SavedRecord>();var visited=0;var skipped=0;var limited=false;var bytes=0L
        val md=MessageDigest.getInstance("SHA-256")
        BedrockDb.open(File(workDir,"db"),cancelled).use { db ->
            try { db.forEachKey(cancelled) { k ->
                if(++visited>80_000) throw Limit()
                if(!actor(k) && !chunk(k)) return@forEachKey
                val data=db.get(k) ?: return@forEachKey
                if(data.size !in 1..BedrockNbt.MAX_BYTES){skipped++;return@forEachKey}
                bytes+=data.size
                if(bytes>32L*1024*1024) throw Limit()
                val digest=md.digest(data);var offset=0
                while(offset<data.size) {
                    if(cancelled()) throw java.util.concurrent.CancellationException()
                    val parsed=try { BedrockNbt.readAt(data,offset) }catch(_:NbtFormatException){skipped++;break}
                    val root=parsed.first.root
                    if(root.type==10) {
                        val label=if(actor(k)) root.string("identifier") else root.string("id")
                        val coords=if(chunk(k)){
                            val pos=listOf("x","y","z").map { root.number(it)?.toInt() }
                            if(pos.all{it!=null}) " · ${pos.joinToString(", ")}" else ""
                        }else{
                            val p=root.child("Pos")?.children?.mapNotNull{(it.value as? Number)?.toDouble()}
                            if(p!=null && p.size==3 && p.all{it.isFinite()}) " · ${p.joinToString(", ") { kotlin.math.floor(it).toLong().toString() }}" else ""
                        }
                        found+=SavedRecord((label ?: (if(actor(k)) "Entitas tersimpan" else "Block entity")).take(96)+coords,
                            PlayerNbt.isContainer(root),k,offset,digest)
                        if(found.size>=96) throw Limit()
                    }
                    offset=parsed.second
                }
            } }catch(_:Limit){limited=true}
        }
        return RecordPage(found,limited,skipped)
    }
    fun readIn(workDir:File,record:SavedRecord):NbtDocument {
        val data=BedrockDb.open(File(workDir,"db")).use { it.get(record.key) } ?: throw IOException("Record tidak tersedia")
        if(data.size>BedrockNbt.MAX_BYTES || !MessageDigest.isEqual(record.digest,MessageDigest.getInstance("SHA-256").digest(data)))
            throw IOException("Record berubah; segarkan daftar")
        return BedrockNbt.readAt(data,record.offset).first
    }
}
