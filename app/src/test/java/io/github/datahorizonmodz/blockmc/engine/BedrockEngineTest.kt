// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.engine

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CancellationException

/** Physical table written by the pinned, unmodified native C++ Bedrock LevelDB library.
 * Test data is original/synthetic, not a Minecraft/game version compatibility certificate. */
class BedrockEngineTest {
    @get:Rule val tmp = TemporaryFolder()
    private val local = "~local_player".toByteArray()
    private val opaque = "blockmc:opaque".toByteArray()
    private val hex = "0123456789abcdef"
    private fun hex(bytes:ByteArray) = buildString { for(v in bytes) {append(hex[(v.toInt() ushr 4) and 15]);append(hex[v.toInt() and 15])} }
    private fun unhex(s:String) = s.chunked(2).map{it.toInt(16).toByte()}.toByteArray()
    private fun resource(name:String) = requireNotNull(javaClass.getResourceAsStream("/engine/bedrock-mcpe/$name")){name}.use{it.readBytes()}
    private fun keys() = resource("before/keys").decodeToString().lines().filter{it.isNotEmpty()}
    private fun db(stage:Boolean=false):File{
        val d=if(stage)File(tmp.root,"generations/"+UUID.randomUUID()+"/world/db") else File(tmp.root,"read/world/db")
        check(d.mkdirs())
        listOf("CURRENT","MANIFEST-000002","000005.ldb").forEach{File(d,it).writeBytes(resource("world/db/$it"))}
        File(d,"000004.log").createNewFile()
        if(stage)File(d.parentFile!!.parentFile,"EDITING").createNewFile()
        return d
    }
    private fun inventoryExpected() = resource("before/"+hex(local))
    @Test fun independentTableAndReadOnlyIdentity(){
        val d=db();val before=d.listFiles()!!.associate{it.name to it.readBytes().toList()}
        BedrockDb.open(d).use{s->
            val seen=mutableSetOf<String>();s.forEachKey{seen.add(hex(it))}
            assertEquals(keys().toSet(),seen)
            seen.forEach{assertArrayEquals(resource("before/$it"),s.get(unhex(it)))}
            assertNull(s.get("missing".toByteArray()))
        }
        assertEquals(before,d.listFiles()!!.associate{it.name to it.readBytes().toList()})
    }
    @Test fun observedBlockPaletteAxesHeightBiomeAndMarkerLinks(){
        val d=db()
        BedrockMap.open(d.parentFile!!).use{map->
            val pos=ChunkPos(-3,-5,0);assertEquals(listOf(pos),map.chunks)
            val surface=map.tile(pos,MapMode.SURFACE,0);assertEquals(MapCell("minecraft:stone",-52,4),surface.cells[7*16+3])
            assertEquals(MapCell("minecraft:stone",-60,4),surface.cells[3*16+7])
            assertEquals(255,surface.colors[7*16+3] ushr 24)
            assertEquals(-52,map.tile(pos,MapMode.HEIGHT,0).cells[7*16+3].y)
            assertEquals("minecraft:air",map.tile(pos,MapMode.SLICE,-52).cells[3*16+7].block)
            assertTrue(map.tile(pos,MapMode.BIOME,64).cells.all{it.biome==4})
            assertTrue(map.tile(pos,MapMode.BIOME,-80).cells.all{it.biome==null})
            assertEquals(0,map.tile(ChunkPos(200,200,0),MapMode.SURFACE,0).colors[0])
            val m=map.markers.associateBy{it.kind}
            assertEquals(setOf("player","mob","chest"),m.keys)
            assertEquals("minecraft:pig",m.getValue("mob").label)
            assertEquals(-45.5,m.getValue("mob").x,0.0)
            assertEquals(-74.0,m.getValue("chest").z,0.0)
            assertEquals(-56.0,m.getValue("player").y,0.0)
        }
    }
    @Test fun nativeWriterNewerWalAndNativeTombstoneOverrideOriginalTable(){
        val d=db()
        listOf("CURRENT","MANIFEST-000006","000007.log").forEach{File(d,it).writeBytes(resource("latest/$it"))}
        BedrockDb.open(d).use{s->
            assertArrayEquals(resource("player-count-eight.nbt"),s.get(local))
            assertNull(s.get(opaque))
            val found=mutableSetOf<String>();s.forEachKey{found.add(hex(it))}
            assertEquals(keys().toSet()-hex(opaque),found)
            (found-hex(local)).forEach{assertArrayEquals(resource("before/$it"),s.get(unhex(it)))}
        }
    }
    @Test fun latestWalWinsEarlierRowAndTombstonesRemainDeleted(){
        val d=db()
        fun batch(seq:Long,tag:Int,key:ByteArray,new:ByteArray=byteArrayOf())=ByteArrayOutputStream().apply{
            le64(seq);le32(1);write(tag);var32(key.size);write(key);if(tag==1){var32(new.size);write(new)}
        }.toByteArray()
        val f=File(d,"000004.log");val new=ByteArray(81000){(it*17).toByte()};appendLog(f,batch(500,1,local,new))
        appendLog(f,batch(501,0,opaque));appendLog(f,batch(400,1,opaque,byteArrayOf(12)))
        appendLog(File(d,"000001.log"),batch(700,1,opaque,byteArrayOf(77))) // obsolete log, never replay
        File(d,"999999.ldb").writeBytes(byteArrayOf(1)) // not in CURRENT's live table set
        BedrockDb.open(d).use{s->assertArrayEquals(new,s.get(local));assertNull(s.get(opaque));val ks=ArrayList<String>()
            s.forEachKey{ks.add(hex(it))};assertEquals(7,ks.size);assertFalse(hex(opaque) in ks)}
    }
    @Test fun netherAndEndV8StoredAtTheirCoordinatesOnly(){
        val d=db();val f=File(d,"000004.log")
        val v9=resource("before/fdfffffffbffffff2ffc");val v8=byteArrayOf(8,1)+v9.copyOfRange(3,v9.size)
        fun chunkKey(dim:Int,tag:Int,sy:Int?=null)=ByteArrayOutputStream().apply{
            le32(-11);le32(2);le32(dim);write(tag);if(sy!=null)write(sy)
        }.toByteArray()
        var seq=50L
        fun put(k:ByteArray,v:ByteArray){appendLog(f,ByteArrayOutputStream().apply{
            le64(seq++);le32(1);write(1);var32(k.size);write(k);var32(v.size);write(v)
        }.toByteArray())}
        val col=ByteArray(768){0};col[512+7*16+3]=42
        for(dim in 1..2){put(chunkKey(dim,0x2f,3),v8);put(chunkKey(dim,0x2d),col)}
        BedrockMap.open(d.parentFile!!).use{m->
            assertEquals(setOf(0,1,2),m.chunks.map{it.dimension}.toSet())
            for(dim in 1..2){val pos=ChunkPos(-11,2,dim)
                assertEquals(MapCell("minecraft:stone",60,42),m.tile(pos,MapMode.SURFACE,0).cells[7*16+3])
                assertEquals(MapCell("minecraft:air",59,42),m.tile(pos,MapMode.SLICE,59).cells[7*16+3])
                assertEquals(42,m.tile(pos,MapMode.BIOME,50).cells[7*16+3].biome)
            }
        }
    }
    @Test fun unknownUpperSectionDoesNotRevealFictitiousLowerSurface(){
        val d=db();val f=File(d,"000004.log");val k=unhex("fdfffffffbffffff2ffd")
        appendLog(f,ByteArrayOutputStream().apply{le64(100);le32(1);write(1);var32(k.size);write(k);var32(2);write(byteArrayOf(105,0))}.toByteArray())
        BedrockMap.open(d.parentFile!!).use{m->
            val pos=ChunkPos(-3,-5,0);assertTrue(m.tile(pos,MapMode.SURFACE,0).colors.all{it==0})
            assertTrue(m.notes.isNotEmpty())
            assertEquals("minecraft:stone",m.tile(pos,MapMode.SLICE,-52).cells[7*16+3].block)
        }
    }
    @Test fun stagedWriteHonorsExpectedAndPreservesOtherSevenRecords(){
        val d=db(true);val updated=resource("player-count-eight.nbt")
        assertThrows(IOException::class.java){BedrockDb.replaceInStage(d,local,byteArrayOf(9),updated)}
        assertThrows(IOException::class.java){BedrockDb.replaceInStage(d,opaque,resource("before/"+hex(opaque)),updated)}
        BedrockDb.replaceInStage(d,local,inventoryExpected(),updated)
        BedrockDb.open(d).use{s->keys().forEach{assertArrayEquals(if(it==hex(local))updated else resource("before/$it"),s.get(unhex(it)))}}
        assertTrue(File(d.parentFile!!.parentFile,"EDITING").delete())
        assertThrows(IOException::class.java){BedrockDb.replaceInStage(d,local,updated,inventoryExpected())}
    }
    @Test fun corruptTableAndCancelledIndexRefusedWithoutMutation(){
        val d=db()
        assertThrows(CancellationException::class.java){BedrockDb.open(d){true}}
        val f=File(d,"000005.ldb");val bytes=f.readBytes();bytes[10]=(bytes[10].toInt() xor 1).toByte();f.writeBytes(bytes)
        assertThrows(IOException::class.java){BedrockDb.open(d)}
        assertArrayEquals(bytes,f.readBytes())
    }
    @Test fun journalEndingAtHeaderBoundaryRemainsReadable(){
        val f=tmp.newFile("physical-log.bin");val a=ByteArray(32754){13} // physical record 32761 = 7 bytes free
        val c=ByteArray(20){64}
        appendLog(f,a);appendLog(f,c)
        val read=mutableListOf<ByteArray>();readLog(f,{}){read.add(it)}
        assertEquals(2,read.size);assertArrayEquals(a,read[0]);assertArrayEquals(c,read[1])
    }
}
