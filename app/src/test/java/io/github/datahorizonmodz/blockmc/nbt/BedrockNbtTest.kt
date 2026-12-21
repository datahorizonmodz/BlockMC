// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.nbt

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Independent, byte-level synthetic Bedrock vectors. No user or game worlds. */
class BedrockNbtTest {
    private fun i(n:Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array()
    private fun str(s:String):ByteArray { val b=s.toByteArray();require(b.size<65536);return byteArrayOf(b.size.toByte(),(b.size ushr 8).toByte())+b }
    private fun named(t:Int,k:String,b:ByteArray)=byteArrayOf(t.toByte())+str(k)+b
    private fun root(vararg tags:ByteArray)=named(10,"",ByteArrayOutputStream().apply { tags.forEach { write(it) };write(0) }.toByteArray())
    private fun frame(r:ByteArray,v:Int=10)=i(v)+i(r.size)+r
    private val storage=named(3,"StorageVersion",i(10))
    private val alien=named(10,"future-addon",named(5,"customNaN",i(0x7fc01234))+named(7,"blob",i(4)+byteArrayOf(3,0,7,-1))+byteArrayOf(0))
    private fun item(id:String,n:Int,idx:Int):ByteArray=named(1,"Slot",byteArrayOf(idx.toByte()))+
        named(8,"Name",str(id))+named(1,"Count",byteArrayOf(n.toByte()))+named(2,"Damage",byteArrayOf(9,0))+
        named(10,"tag",named(9,"ench",byteArrayOf(10)+i(1)+named(2,"id",byteArrayOf(17,0))+named(2,"lvl",byteArrayOf(2,0))+byteArrayOf(0))+alien+byteArrayOf(0))+byteArrayOf(0)
    private fun inv(vararg items:ByteArray)=root(named(9,"Inventory",byteArrayOf(10)+i(items.size)+items.fold(byteArrayOf()){acc,b->acc+b}))
    private inline fun rejected(f:()->Unit){var ok=false;try{f()}catch(_:IllegalArgumentException){ok=true}catch(_:NbtFormatException){ok=true};assertTrue("expected validation failure",ok)}

    @Test fun framedPatchPreservesExactUnknownDataAndOpposingVersion() {
        val old=frame(root(alien,storage,named(8,"LevelName",str("Old"))))
        val exp=frame(root(alien,storage,named(8,"LevelName",str("Peta ☆"))))
        val d=BedrockNbt.readLevel(old);val change=NbtEdit.levelPreview(d,d.root.child("LevelName")!!,"Peta ☆")
        assertEquals("Old",change.before);assertArrayEquals(exp,change.applyTo(old))
        rejected { change.applyTo(exp) }
        val future=BedrockNbt.readLevel(frame(root(storage,named(8,"LevelName",str("Old"))),11))
        assertNull(NbtEdit.levelRules(future,future.root.child("LevelName")!!))
    }
    @Test fun framesAreExactAndReadAtAdvances() {
        val r=root(storage);val a=r+r;val (d,next)=BedrockNbt.readAt(a,0)
        assertEquals(r.size,next);assertEquals(10,d.root.number("StorageVersion"));assertEquals(a.size,BedrockNbt.readAt(a,next).second)
        rejected{BedrockNbt.read(a)};rejected{BedrockNbt.readLevel(frame(r)+byteArrayOf(0))}
    }
    @Test fun duplicatePathsAreReadOnlyAndNonstandardTypesFailClosed() {
        val dup=BedrockNbt.readLevel(frame(root(storage,named(8,"LevelName",str("a")),named(8,"LevelName",str("b")))))
        assertNull(dup.root.child("LevelName"));assertNull(NbtEdit.levelRules(dup,dup.root.children[1]))
        rejected { BedrockNbt.read(root(named(77,"x",byteArrayOf(0)))) }
        rejected { BedrockNbt.read(root(named(9,"L",byteArrayOf(0)+i(1)))) }
        rejected { BedrockNbt.read(root(named(11,"A",i(Int.MAX_VALUE)))) }
    }
    @Test fun safeLimitsAndExactIntegerEncoding() {
        val repeated=ByteArray(65539);repeated[0]=8;repeated[3]=-1;repeated[4]=-1
        rejected { BedrockNbt.read(repeated) }
        val path=generateSequence(root()){prior->named(10,"",prior+byteArrayOf(0))}.take(51).last()
        rejected { BedrockNbt.read(path) }
        val tags=BedrockNbt.read(root(named(2,"neg",byteArrayOf(-2,-1)),named(4,"long",byteArrayOf(-1,-1,-1,-1,0,0,0,0))))
        assertEquals((-2).toShort(),tags.root.number("neg"));assertEquals(4294967295L,tags.root.number("long"))
    }
    @Test fun rangesAndForeignNodeDenied() {
        val b=frame(root(storage,named(3,"Difficulty",i(3)),named(8,"LevelName",str("Name"))))
        val doc=BedrockNbt.readLevel(b)
        rejected {NbtEdit.levelPreview(doc,doc.root.child("Difficulty")!!,"4")}
        rejected {NbtEdit.levelPreview(doc,BedrockNbt.readLevel(b).root.child("Difficulty")!!,"0")}
        assertArrayEquals(frame(root(storage,named(3,"Difficulty",i(0)),named(8,"LevelName",str("Name")))),NbtEdit.levelPreview(doc,doc.root.child("Difficulty")!!,"0").applyTo(b))
    }
    @Test fun playerReadsTypedItemsAndSingleByteChangesOnly() {
        val b=inv(item("minecraft:stone",63,4));val d=BedrockNbt.read(b)
        val s=PlayerNbt.slots(d).single();assertEquals(4,s.index);assertEquals(9,s.damage);assertEquals(listOf("#17 · 2"),s.enchantments)
        val patch=PlayerNbt.countPreview(d,s,64)
        val actual=patch.applyTo(b);assertArrayEquals(inv(item("minecraft:stone",64,4)),actual)
        assertEquals(1,b.indices.count { b[it]!=actual[it] });rejected{PlayerNbt.countPreview(d,s,65)}
    }
    @Test fun unknownItemCapAndAmbiguousSlotsAreNotAssumed() {
        val d=BedrockNbt.read(inv(item("addon:wand",3,1)));val s=PlayerNbt.slots(d).single()
        rejected { PlayerNbt.countPreview(d,s,4) }
        assertEquals("1",PlayerNbt.countPreview(d,s,1).after)
        val dup=BedrockNbt.read(inv(item("minecraft:stone",4,1),item("minecraft:stone",8,1)))
        PlayerNbt.slots(dup).forEach{assertNull(PlayerNbt.countRule(dup,it))}
    }
    @Test fun listsArrayAndEmptySlotsDoNotManufactureItems() {
        val b=root(named(9,"EnderChestInventory",byteArrayOf(0)+i(0)),
            named(11,"ints",i(2)+i(12)+i(15)),named(12,"longs",i(0)))
        val d=BedrockNbt.read(b);assertTrue(PlayerNbt.slots(d).isEmpty());assertEquals(NbtArray(2),d.root.child("ints")!!.value)
    }
    @Test fun existingVanillaEnchantCanOnlyBeLowered() {
        val b=inv(item("minecraft:iron_pickaxe",1,0));val d=BedrockNbt.read(b);val s=PlayerNbt.slots(d).single()
        assertEquals(listOf(EnchantmentLevel(0,17,2)),PlayerNbt.editableEnchantments(d,s))
        val r=PlayerNbt.enchantPreview(d,s,0,1).applyTo(b);assertEquals(1,b.indices.count{b[it]!=r[it]})
        assertEquals(listOf("#17 · 1"),PlayerNbt.slots(BedrockNbt.read(r)).single().enchantments)
        rejected{PlayerNbt.enchantPreview(d,s,0,3)};rejected{PlayerNbt.enchantPreview(d,s,0,0)}
        val unknown=BedrockNbt.read(inv(item("addon:tool",1,0)))
        assertTrue(PlayerNbt.editableEnchantments(unknown,PlayerNbt.slots(unknown).single()).isEmpty())
    }
    @Test fun stagedMetadataChangeNeverWritesSourceAndReopens() {
        val temp=java.nio.file.Files.createTempDirectory("blockmc-nbt-test").toFile()
        try {
            val bytes=frame(root(storage,named(8,"LevelName",str("Old")),alien))
            val original=temp.resolve("original").also{it.mkdirs()}
            original.resolve("level.dat").writeBytes(bytes);original.resolve("levelname.txt").writeText("Old")
            val d=BedrockNbt.readLevel(bytes);val preview=NbtEdit.levelPreview(d,d.root.child("LevelName")!!,"Selamat")
            rejected{NbtEdit.applyLevelInStage(original,preview)}
            val generation=temp.resolve("generations").resolve(java.util.UUID.randomUUID().toString())
            val stage=generation.resolve("world");check(original.copyRecursively(stage))
            rejected{NbtEdit.applyLevelInStage(stage,preview)};check(generation.resolve("EDITING").createNewFile())
            NbtEdit.applyLevelInStage(stage,preview);assertEquals("Selamat",stage.resolve("levelname.txt").readText())
            assertEquals("Selamat",BedrockNbt.readLevel(stage.resolve("level.dat").readBytes()).root.string("LevelName"))
            assertArrayEquals(bytes,original.resolve("level.dat").readBytes());assertEquals("Old",original.resolve("levelname.txt").readText())
            rejected {NbtEdit.applyLevelInStage(stage,preview)}
        }finally{temp.deleteRecursively()}
    }
    @Test fun savedChestShowsOnlyRecordedItemsAndCannotBeWritten() {
        val r=root(named(8,"id",str("Chest")),named(9,"Items",byteArrayOf(10)+i(1)+item("minecraft:stone",17,6)))
        val d=BedrockNbt.readAt(r,0).first;val s=PlayerNbt.slots(d).single();assertEquals("Items",s.group)
        assertEquals(6,s.index);assertEquals(17,s.count);assertNull(PlayerNbt.countRule(d,s))
    }
}
