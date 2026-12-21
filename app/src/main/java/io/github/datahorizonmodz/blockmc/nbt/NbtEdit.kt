// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.nbt

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Single-leaf compare-and-replace; never interprets or normalizes siblings. Exact source comparison
 * is deliberate: a stale preview must not silently overwrite a later edit. Only created by validators.
 */
class NbtChange internal constructor(
    val label:String, val before:String, val after:String, private val doc:NbtDocument,
    private val leaf:NbtNode, private val replacement:ByteArray
) {
    internal val isLevel get()=doc.levelDatVersion!=null
    internal fun forKey(key:ByteArray) = doc.recordKey?.contentEquals(key)==true
    fun applyTo(currentBytes:ByteArray):ByteArray {
        require(doc.exact && !doc.ambiguous && currentBytes.contentEquals(doc.bytes)) {
            "Pratinjau kedaluwarsa atau NBT ambigu; buka ulang data"
        }
        val n=currentBytes.size-(leaf.end-leaf.payloadStart)+replacement.size
        require(n in 1..BedrockNbt.MAX_BYTES) { "Batas ukuran perubahan" }
        val result=ByteArray(n)
        currentBytes.copyInto(result,0,0,leaf.payloadStart)
        replacement.copyInto(result,leaf.payloadStart)
        currentBytes.copyInto(result,leaf.payloadStart+replacement.size,leaf.end,currentBytes.size)
        if(isLevel) {
            ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN).putInt(4,n-8)
            BedrockNbt.readLevel(result)
        } else BedrockNbt.read(result)
        return result
    }
}

object NbtEdit {
    /** Writes only exact, unambiguous NBT with a known world header / matching StorageVersion. */
    internal fun supportsLevel(doc:NbtDocument):Boolean =
        doc.exact && !doc.ambiguous && doc.levelDatVersion in setOf(8,10) &&
        doc.root.child("StorageVersion")?.type==3 && doc.root.number("StorageVersion")?.toInt()==doc.levelDatVersion
    fun levelRules(doc:NbtDocument,node:NbtNode):String? {
        if(!supportsLevel(doc) || doc.root.children.none { it===node }) return null
        return when {
            node.name=="LevelName" && node.type==8 -> "Nama world, 1–96 karakter"
            node.name=="Difficulty" && node.type==3 && (node.value as Int) in 0..3 -> "0 damai • 1 mudah • 2 normal • 3 sulit"
            node.name=="GameType" && node.type==3 && (node.value as Int) in 0..2 -> "0 survival • 1 kreatif • 2 petualangan"
            else -> null
        }
    }
    fun levelPreview(doc:NbtDocument,node:NbtNode,newValue:String):NbtChange {
        require(levelRules(doc,node)!=null) { "Bidang atau versi level.dat hanya dapat dibaca" }
        val encoded:ByteArray
        val shown:String
        if(node.type==8) {
            val name=newValue.trim()
            require(name.isNotEmpty() && name.length<=96 && !name.any { it.isISOControl() } &&
                Charsets.UTF_8.newEncoder().canEncode(name)) { "Nama world tidak valid" }
            val b=name.toByteArray(Charsets.UTF_8)
            encoded=ByteBuffer.allocate(2+b.size).order(ByteOrder.LITTLE_ENDIAN).putShort(b.size.toShort()).put(b).array()
            shown=name
        } else {
            val n=newValue.trim().toIntOrNull()
            require(n!=null && n in 0..(if(node.name=="Difficulty") 3 else 2)) { "Nilai di luar rentang" }
            encoded=ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array()
            shown=n.toString()
        }
        require(shown!=node.value.toString()) { "Tidak ada perubahan" }
        return NbtChange(node.name!!,node.value.toString(),shown,doc,node,encoded)
    }
    /** Only pass WorldLibrary.edit's private disposable stage, not a path chosen by a user. */
    fun applyLevelInStage(stage:File,change:NbtChange) {
        require(change.isLevel)
        val generation=stage.canonicalFile.parentFile
        require(stage.canonicalFile.name=="world" && generation?.parentFile?.name=="generations" &&
            generation.name.length==36 && try { UUID.fromString(generation.name).toString()==generation.name } catch (_: IllegalArgumentException){false} &&
            File(generation,"EDITING").isFile) { "Perubahan hanya pada transaksi salinan kerja" }
        val file=File(stage,"level.dat")
        if(!file.isFile || file.length() !in 1..BedrockNbt.MAX_BYTES.toLong()) throw IOException("Ukuran level.dat tidak didukung")
        val out=change.applyTo(file.readBytes())
        file.outputStream().use { it.write(out);it.fd.sync() }
        if(change.label=="LevelName") File(stage,"levelname.txt").let { f ->
            if(f.exists()) f.outputStream().use { it.write(change.after.toByteArray(Charsets.UTF_8));it.fd.sync() }
        }
        if(!file.readBytes().contentEquals(out)) throw IOException("Verifikasi level.dat gagal")
    }
}
