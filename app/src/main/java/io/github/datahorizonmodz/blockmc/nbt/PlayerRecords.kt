// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.nbt

import io.github.datahorizonmodz.blockmc.engine.BedrockDb
import java.io.File
import java.io.IOException

class PlayerRecord internal constructor(key:ByteArray,val label:String) {
    private val raw=key.copyOf()
    val key get()=raw.copyOf()
}
object PlayerRecords {
    private val local="~local_player".toByteArray(Charsets.US_ASCII)
    private val prefix="player_server_".toByteArray(Charsets.US_ASCII)
    private fun selectable(key:ByteArray)=key.contentEquals(local) ||
        (key.size in (prefix.size+1)..(prefix.size+160) && prefix.indices.all { key[it]==prefix[it] } &&
        (prefix.size until key.size).all { key[it].toInt().toChar() in "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_:.+-" })
    fun listIn(workDir:File,cancelled:()->Boolean={false}):List<PlayerRecord> {
        val keys=ArrayList<ByteArray>()
        BedrockDb.open(File(workDir,"db"),cancelled).use { db ->
            db.forEachKey(cancelled) { key ->
                if(selectable(key)) {
                    if(keys.size>=512) throw IOException("Terlalu banyak record pemain untuk daftar aman")
                    keys.add(key.copyOf())
                }
            }
        }
        keys.sortWith(compareBy({!it.contentEquals(local)},{it.toString(Charsets.US_ASCII)}))
        var other=0
        return keys.map { k -> PlayerRecord(k, if(k.contentEquals(local)) "Pemain lokal" else "Pemain tersimpan ${++other}") }
    }
    fun readIn(workDir:File,record:PlayerRecord):NbtDocument {
        val key=record.key
        require(selectable(key))
        val bytes=BedrockDb.open(File(workDir,"db")).use { it.get(key) } ?: throw IOException("Record pemain tidak ditemukan")
        val parsed=BedrockNbt.read(bytes)
        if(parsed.root.type!=10) throw NbtFormatException("Record pemain bukan Compound")
        return NbtDocument(parsed.root,null,parsed.bytes,true,parsed.ambiguous,key,supportedWorld(workDir))
    }
    private fun supportedWorld(world:File):Boolean {
        val file=File(world,"level.dat")
        if(!file.isFile || file.length() !in 1..BedrockNbt.MAX_BYTES.toLong()) return false
        return try { BedrockNbt.readLevel(file.readBytes()).let { it.levelDatVersion==10 && NbtEdit.supportsLevel(it) } } catch (_:NbtFormatException){false}
    }
    /** Only call from a checked WorldLibrary.edit transaction. No arbitrary DB keys accepted. */
    fun applyInStage(stage:File,record:PlayerRecord,change:NbtChange) {
        val key=record.key
        require(!change.isLevel && change.forKey(key) && selectable(key)) { "Perubahan bukan untuk pemain ini" }
        require(supportedWorld(stage)) { "Versi world hanya dapat dibaca" }
        val dbDir=File(stage,"db")
        val before=BedrockDb.open(dbDir).use { it.get(key) } ?: throw IOException("Record pemain tidak ditemukan")
        val replacement=change.applyTo(before)
        BedrockDb.replaceInStage(dbDir,key,before,replacement)
    }
}
