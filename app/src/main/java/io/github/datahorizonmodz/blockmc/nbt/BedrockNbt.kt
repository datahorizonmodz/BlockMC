/*
 * BlockMC • SPDX-License-Identifier: AGPL-3.0-or-later
 * Fixed little-endian disk NBT. Does not accept network VarInt NBT or Java Edition data.
 */
package io.github.datahorizonmodz.blockmc.nbt

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

class NbtFormatException(message: String) : IOException(message)

class NbtNode internal constructor(
    val type: Int, val name: String?, val value: Any?, val children: List<NbtNode>,
    internal val payloadStart: Int, internal val end: Int,
    val listElementType: Int? = null
) {
    val typeName: String get() = BedrockNbt.typeName(type)
    val summary: String get() = when (type) {
        9 -> "${children.size} × ${BedrockNbt.typeName(listElementType!!)}"
        10 -> "${children.size} tag"
        else -> value?.toString()?.take(240) ?: ""
    }
    /** Never select the first of several same-name fields. */
    fun child(key: String): NbtNode? = children.singleOrNull { it.name == key }
    fun string(key: String): String? = child(key)?.value as? String
    fun number(key: String): Number? = child(key)?.value as? Number
}

/** Array metadata; the original bytes, including NaN payloads and arrays, are never re-encoded. */
data class NbtArray(val count: Int) { override fun toString() = "[$count]" }

class NbtDocument internal constructor(
    val root: NbtNode, val levelDatVersion: Int?, internal val bytes: ByteArray,
    internal val exact: Boolean, internal val ambiguous: Boolean, internal val recordKey: ByteArray? = null,
    internal val writeSchemaSupported:Boolean = true
)

object BedrockNbt {
    const val MAX_BYTES = 8 * 1024 * 1024
    const val MAX_NODES = 65_536
    const val MAX_DEPTH = 48
    private val types = arrayOf("End","Byte","Short","Int","Long","Float","Double","ByteArray",
        "String","List","Compound","IntArray","LongArray")
    fun typeName(id: Int) = types.getOrNull(id) ?: "Unknown($id)"

    /** Named compound/other root for a single Bedrock record: trailing bytes are an error. */
    fun read(data: ByteArray): NbtDocument = single(data, false)
    /** 8-byte LE version + LE payload length, then exactly one named compound. */
    fun readLevel(data: ByteArray): NbtDocument = single(data, true)
    /** Parses one root within a larger record. Slices are read-only views; exact documents own their bytes. */
    fun readAt(data: ByteArray, start: Int): Pair<NbtDocument, Int> {
        if (start !in data.indices) throw NbtFormatException("Offset NBT tidak valid")
        val reader = Cursor(data, start, minOf(data.size.toLong(), start.toLong()+MAX_BYTES).toInt())
        val root = reader.named()
        return NbtDocument(root, null, data, false, reader.ambiguous) to reader.pos
    }

    private fun single(input: ByteArray, framed: Boolean): NbtDocument {
        if(input.isEmpty() || input.size > MAX_BYTES) throw NbtFormatException("Batas ukuran NBT")
        val data = input.copyOf()
        val r = Cursor(data, 0, data.size)
        val version = if(framed) {
            val v = r.i32()
            val n = r.i32()
            if (v < 1 || n < 0 || n != data.size-8) throw NbtFormatException("Header/panjang level.dat tidak cocok")
            v
        } else null
        val root = r.named()
        if(framed && root.type != 10) throw NbtFormatException("Root level.dat bukan Compound")
        if(r.pos != data.size) throw NbtFormatException("Data tambahan setelah NBT")
        return NbtDocument(root, version, data, true, r.ambiguous)
    }

    private class Cursor(val a: ByteArray, var pos: Int, val limit: Int) {
        var ambiguous = false
        private var nodes = 0
        private fun need(n: Int) {
            if(n < 0 || n > limit-pos) throw NbtFormatException("Panjang melebihi data NBT yang tersedia")
        }
        private fun u8(): Int { need(1); return a[pos++].toInt() and 255 }
        private fun u16() = u8() or (u8() shl 8)
        fun i32() = u16() or (u16() shl 16)
        private fun i64() = (i32().toLong() and 0xffff_ffffL) or (i32().toLong() shl 32)
        private fun string(): String {
            val n=u16(); need(n)
            val result=try { StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(a,pos,n)).toString()
            } catch (_: CharacterCodingException) { throw NbtFormatException("UTF-8 NBT tidak dikenal") }
            pos+=n; return result
        }
        fun named(): NbtNode {
            val t=u8()
            if(t !in 1..12) throw NbtFormatException("Tipe root NBT tidak didukung: $t")
            return node(t,string(),0)
        }
        private fun node(t:Int, name:String?, depth:Int):NbtNode {
            if(depth>MAX_DEPTH || ++nodes>MAX_NODES) throw NbtFormatException("Batas kedalaman/jumlah tag NBT")
            val at=pos
            var children:List<NbtNode> = emptyList()
            var component:Int?=null
            val value:Any?=when(t) {
                1 -> u8().toByte()
                2 -> u16().toShort()
                3 -> i32()
                4 -> i64()
                5 -> Float.fromBits(i32())
                6 -> Double.fromBits(i64())
                8 -> string()
                7,11,12 -> {
                    val count=i32(); val width=if(t==7) 1 else if(t==11) 4 else 8
                    if(count<0 || count>(limit-pos)/width) throw NbtFormatException("Panjang array NBT tidak valid")
                    pos+=count*width; NbtArray(count)
                }
                9 -> {
                    val et=u8(); val count=i32(); component=et
                    if(count<0 || count>MAX_NODES-nodes || et !in 0..12 || (et==0 && count!=0) || count>limit-pos)
                        throw NbtFormatException("Header list NBT tidak valid")
                    children=List(count) { node(et,null,depth+1) }; null
                }
                10 -> {
                    val list=ArrayList<NbtNode>(); val seen=HashSet<String>()
                    while(true) {
                        val childType=u8()
                        if(childType==0) break
                        if(childType !in 1..12) throw NbtFormatException("Tipe tag tidak didukung: $childType")
                        val key=string(); if(!seen.add(key)) ambiguous=true
                        list.add(node(childType,key,depth+1))
                    }; children=list; null
                }
                else -> throw NbtFormatException("Tipe tag tidak didukung: $t")
            }
            return NbtNode(t,name,value,children,at,pos,component)
        }
    }
}
