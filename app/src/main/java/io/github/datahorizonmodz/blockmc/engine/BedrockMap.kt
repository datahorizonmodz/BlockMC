// SPDX-License-Identifier: AGPL-3.0-or-later
// Chunk key and packed X-Z-Y indexing adapted from ezmeo/blocktopograph (23bb1e0),
// ChunkTag, WorldData and V1_2_13_TerrainSubChunk. See THIRD_PARTY_NOTICES.md.
package io.github.datahorizonmodz.blockmc.engine

import io.github.datahorizonmodz.blockmc.nbt.BedrockNbt
import io.github.datahorizonmodz.blockmc.nbt.NbtNode
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException


data class ChunkPos(val x:Int,val z:Int,val dimension:Int)
data class WorldMarker(val kind:String,val label:String,val x:Double,val y:Double,val z:Double,val dimension:Int)
enum class MapMode { SURFACE, HEIGHT, BIOME, SLICE }
data class MapCell(val block:String?,val y:Int?,val biome:Int?)
data class MapTile(val colors:IntArray,val cells:List<MapCell>)

internal data class ChunkKey(val chunk:ChunkPos,val tag:Int,val section:Int?)
internal fun decodeKey(k:ByteArray):ChunkKey? {
    if(k.size!=9 && k.size!=10 && k.size!=13 && k.size!=14)return null
    val dim=if(k.size>=13)i32(k,8) else 0
    if(dim !in 0..2)return null
    val at=if(k.size>=13)12 else 8
    val tag=b(k,at)
    if((tag !in 0x2b..0x32 && tag!=0x76) ||
        (tag==0x2f)!=(k.size==at+2))return null
    val x=i32(k,0);val z=i32(k,4)
    if (x !in -1875000..1875000 || z !in -1875000..1875000)return null
    return ChunkKey(ChunkPos(x,z,dim),tag,if(tag==0x2f)k[at+1].toInt() else null)
}
private class Packed(private val src:ByteArray, private val at:Int, val bits:Int){
    fun index(x:Int,y:Int,z:Int):Int{
        if(bits==0)return 0
        val i=x*256+z*16+y;val per=32/bits;val word=i32(src,at+(i/per)*4)
        return (word ushr ((i%per)*bits)) and ((1 shl bits)-1)
    }
}
private fun packed(c:Cursor,bits:Int):Packed{
    guard(bits in setOf(0,1,2,3,4,5,6,8,16),"Bit palet tidak didukung")
    val n=if(bits==0)0 else {val per=32/bits;(4096+per-1)/per}
    return Packed(c.a,c.take(4*n),bits)
}
private data class Layer(val bits:Packed,val names:List<String>){
    fun name(x:Int,y:Int,z:Int):String {val idx=bits.index(x,y,z);guard(idx<names.size,"Indeks palet di luar data");return names[idx]}
}
private fun section(data:ByteArray,sectionY:Int):List<Layer>{
    val c=Cursor(data);val version=c.byte()
    guard(version==8 || version==9,"Versi subchunk belum didukung")
    val count=c.byte();guard(count in 0..8,"Jumlah storage tidak didukung")
    if(version==9)guard(c.byte().toByte().toInt()==sectionY,"Indeks Y subchunk tidak cocok")
    val layers=ArrayList<Layer>(count)
    repeat(count){
        val h=c.byte();guard(h and 1==0,"Palet runtime tanpa registry tidak didukung");val bits=packed(c,h ushr 1)
        val n=if(bits.bits==0)1 else i32(data,c.take(4))
        guard(n in 1..minOf(4096,1 shl bits.bits))
        val names=ArrayList<String>(n)
        repeat(n){val (doc,end)=BedrockNbt.readAt(data,c.p);c.p=end;val id=doc.root.string("name")
            guard(doc.root.type==10 && id!=null && id.length in 1..512,"Nama blok tidak tersedia");names.add(id!!)}
        layers.add(Layer(bits,names))
    }
    guard(c.p==data.size,"Data subchunk tambahan tidak dipahami");return layers
}
private val playerKey="~local_player".toByteArray(Charsets.US_ASCII)
private val actorPrefix="actorprefix".toByteArray(Charsets.US_ASCII)
private val knownMobs=setOf("cow","pig","sheep","chicken","wolf","cat","horse","zombie","skeleton","creeper","enderman","villager","villager_v2","iron_golem","spider","slime","warden","drowned","bee","axolotl","fox","llama","rabbit","goat","camel","frog","allay","squid","glow_squid","dolphin","turtle","salmon","cod","polar_bear","panda","ghast","blaze","piglin","strider","endermite","ender_dragon","wither")
private val air=setOf("minecraft:air","minecraft:cave_air","minecraft:void_air")
private fun visible(layers:List<Layer>,x:Int,y:Int,z:Int):String?{
    if(layers.isEmpty())return null
    var id=layers[0].name(x,y,z)
    if(id in air)for(idx in 1 until layers.size){val other=layers[idx].name(x,y,z);if(other !in air){id=other;break}}
    return id
}
private class BiomeLayer(val bits:Packed,val ids:IntArray){
    fun id(x:Int,y:Int,z:Int):Int? = ids.getOrNull(bits.index(x,y,z))
}
private fun biomeColumn(data:ByteArray,dim:Int):Map<Int,BiomeLayer>{
    guard(data.size>=512);val c=Cursor(data,512);val out=HashMap<Int,BiomeLayer>()
    var sy=if(dim==0)-4 else 0;var prev:BiomeLayer?=null
    while(c.p<c.end){guard(sy<64);val h=c.byte()
        if(h==0xff){if(prev!=null)out[sy]=prev} else {
            val bits=packed(c,h ushr 1)
            val n=if(bits.bits==0)1 else i32(data,c.take(4))
            guard(n in 1..minOf(4096,1 shl bits.bits))
            val ids=IntArray(n){i32(data,c.take(4))}
            prev=BiomeLayer(bits,ids);out[sy]=prev
        };sy++
    }
    return out
}

/** Read-only snapshot backed by saved bytes, never a generator. Load/tile/close under the UI's IO owner. */
class BedrockMap private constructor(private val db:BedrockDb):Closeable{
    private data class Records(val sections:MutableMap<Int,ByteArray> = sortedMapOf(reverseOrder()),var biome3:ByteArray?=null,var biome2:ByteArray?=null)
    private val records=HashMap<ChunkPos,Records>()
    var chunks:List<ChunkPos> = emptyList();private set
    var markers:List<WorldMarker> = emptyList();private set
    private val messages=linkedSetOf<String>()
    val notes:List<String> @Synchronized get()=messages.toList()
    private fun note(text:String){if(messages.size<20)messages.add(text)}
    private data class TileKey(val pos:ChunkPos,val mode:MapMode,val y:Int)
    private val lru=LinkedHashMap<TileKey,MapTile>(48,0.75f,true)
    @Synchronized fun tile(pos:ChunkPos,mode:MapMode,y:Int):MapTile {
        val k=TileKey(pos,mode,if(mode==MapMode.SURFACE || mode==MapMode.HEIGHT)0 else y)
        lru[k]?.let{return it}
        val colors=IntArray(256);val cells=Array(256){MapCell(null,null,null)}
        val r=records[pos]?:return MapTile(colors,cells.asList())
        // Read only the selected section for a Y slice; descend once for observed surface/elevation.
        val done=BooleanArray(256)
        if(mode!=MapMode.BIOME || y==Int.MIN_VALUE){
            val slice=mode==MapMode.SLICE
            for((sy,key) in r.sections){
                if(slice && sy!=Math.floorDiv(y,16))continue
                if(Thread.currentThread().isInterrupted)throw CancellationException()
                try{val raw=db.get(key)?:continue;val layers=section(raw,sy)
                    for(z in 0..15)for(x in 0..15){val i=z*16+x;if(done[i])continue
                        val first=if(slice)y and 15 else 15;val last=if(slice)first else 0
                        for(ly in first downTo last){val id=visible(layers,x,ly,z)
                            if(id!=null && (slice || id !in air)){cells[i]=MapCell(id,sy*16+ly,null);done[i]=true;break}}
                    }
                }catch(e:IOException){
                    // Unknown high section: a lower surface must not masquerade as the top.
                    for(i in done.indices)if(!done[i])done[i]=true
                    note("Sebagian subchunk tidak dikenali; sel terkait ditampilkan tanpa data.");break
                }
                if(done.all{it})break
            }
        }
        val b3=try{r.biome3?.let(db::get)?.let{biomeColumn(it,pos.dimension)}}catch(e:IOException){note("Palet biom 3D tidak dikenali.");null}
        val b2=if(r.biome3==null)r.biome2?.let(db::get)?.takeIf{it.size==768} else null
        for(i in cells.indices){val x=i and 15;val z=i ushr 4;val cell=cells[i]
            val by=if(mode==MapMode.BIOME && y!=Int.MIN_VALUE)y else cell.y
            val id=if(by!=null)b3?.get(Math.floorDiv(by,16))?.id(x,by and 15,z)?:b2?.let{b(it,512+i)} else b2?.let{b(it,512+i)}
            cells[i]=MapCell(cell.block,if(mode==MapMode.BIOME)by else cell.y,id)
            colors[i]=when(mode){
                MapMode.BIOME->id?.let(::biomeColor)?:0
                MapMode.HEIGHT->cell.y?.let{val l=(58+(it.coerceIn(-64,319)+64)*167/383);0xff000000.toInt() or (l shl 16) or (l shl 8) or l}?:0
                MapMode.SLICE,MapMode.SURFACE->cell.block?.let(::blockColor)?:0
            }
        }
        val result=MapTile(colors,cells.asList());if(lru.size>=48){val it=lru.entries.iterator();it.next();it.remove()};lru[k]=result;return result
    }
    private fun index(cancelled:()->Boolean){
        val marks=ArrayList<WorldMarker>();val seenActors=HashSet<String>()
        var inspected=0;var capped=false
        fun check(){if(cancelled() || Thread.currentThread().isInterrupted)throw CancellationException()}
        fun add(tag:NbtNode, kind:String, dim:Int?, fallback:String){
            if(marks.size>=2048){capped=true;return};if(tag.type!=10)return
            val n=tag.child("Pos")?.children
            fun xyz(i:Int,key:String):Double?=(n?.getOrNull(i)?.value as? Number)?.toDouble() ?: tag.number(key)?.toDouble()
            val x=xyz(0,"x")?:return;val y=xyz(1,"y")?:return;val z=xyz(2,"z")?:return
            val d=dim ?: tag.number("DimensionId")?.toInt() ?: tag.number("Dimension")?.toInt() ?:return
            if(d !in 0..2 || !x.isFinite() || !y.isFinite() || !z.isFinite())return
            val id=tag.string("identifier")?:tag.string("id")?:fallback
            val category=when {
                kind=="block_entity" && id.lowercase(java.util.Locale.ROOT).removePrefix("minecraft:") in setOf("chest","trapped_chest","ender_chest","enderchest")->"chest"
                kind=="entity" && id.startsWith("minecraft:") && id.substringAfter(':') in knownMobs -> "mob"
                else -> kind
            }
            marks.add(WorldMarker(category,id.take(160),x,y,z,d))
        }
        db.forEachKey(cancelled){key->
            val chunk=decodeKey(key)
            if(chunk!=null){
                val r=records.getOrPut(chunk.chunk){Records()}
                when(chunk.tag){
                    0x2f->r.sections[chunk.section!!]=key
                    0x2b->r.biome3=key
                    0x2d->r.biome2=key
                }
            }
            val player=key.contentEquals(playerKey) || starts(key,"player_server_")
            val digp=(key.size==12 || key.size==16) && starts(key,"digp")
            if(!player && !digp && chunk?.tag!=0x31 && chunk?.tag!=0x32) return@forEachKey
            if(inspected++>=4096 || marks.size>=2048){capped=true;return@forEachKey}
            try{val raw=db.get(key)?:return@forEachKey
                if(digp){
                    val dim=if(key.size==12)0 else i32(key,12);if(dim !in 0..2 || raw.size%8!=0)return@forEachKey
                    var o=0;while(o<raw.size && seenActors.size<4096 && marks.size<2048){
                        check();val id=raw.copyOfRange(o,o+8);o+=8
                        if(!seenActors.add(id.toString(Charsets.ISO_8859_1)))continue
                        val v=db.get(actorPrefix+id)?:continue
                        val doc=BedrockNbt.readAt(v,0);if(doc.second==v.size)add(doc.first.root,"entity",dim,"Entitas")
                    };if(o<raw.size)capped=true
                }else{
                    var o=0;var n=0
                    while(o<raw.size && n++<1024 && marks.size<2048){
                        val (doc,end)=BedrockNbt.readAt(raw,o);o=end
                        if(player)add(doc.root,"player",null,"Pemain")
                        else add(doc.root,if(chunk!!.tag==0x31)"block_entity" else "entity",chunk.chunk.dimension,"Entitas")
                        if(player)break
                    };if(o<raw.size)capped=true
                }
            }catch(e:IOException){note("Sebagian record marker tidak dapat dibaca.")}
        }
        if(capped)note("Indeks marker dibatasi; tidak semua entitas ditampilkan.")
        chunks=records.keys.sortedWith(compareBy<ChunkPos>{it.dimension}.thenBy{it.z}.thenBy{it.x})
        markers=marks.toList()
        if(records.values.any{it.sections.isEmpty()})note("Sebagian chunk hanya memiliki metadata, tanpa terrain yang dapat ditampilkan.")
    }
    @Synchronized override fun close(){lru.clear();records.clear();db.close()}
    companion object{
        fun open(worldDir:File,cancelled:()->Boolean={false}):BedrockMap {
            val db=BedrockDb.open(File(worldDir,"db"),cancelled)
            var done=false;try{return BedrockMap(db).also{it.index(cancelled);done=true}}finally{if(!done)db.close()}
        }
    }
}
private fun starts(a:ByteArray,s:String):Boolean {if(a.size<s.length)return false;for(i in s.indices)if(b(a,i)!=s[i].code)return false;return true}
private fun blockColor(full:String):Int{
    if(!full.startsWith("minecraft:"))return 0xff9a91a8.toInt()
    val id=full.substringAfter(':')
    // Original categorical cartography (not bundled game textures). Surface names remain exact from NBT.
    val rgb=when{
        full in air->0x242C36
        id.contains("water")->0x4786ae
        id.contains("lava")||id=="magma"->0xe58148
        id.contains("snow")||id.contains("ice")||id=="quartz_block"->0xc9dbe1
        id.contains("sand")||id=="end_stone"->0xc7b784
        id.contains("leaves")||id.contains("grass")||id.contains("moss") ||id.contains("fern")->0x719a6c
        id.contains("log")||id.contains("wood")||id.contains("planks")||id.contains("dirt")||id.contains("mud")->0x95775d
        id.contains("netherrack")||id.contains("nether_brick")->0x99544e
        id.contains("stone")||id.contains("slate")||id.contains("ore")||id.contains("gravel")->0x8b9093
        else->0xa59daf
    };return 0xff000000.toInt() or rgb
}
private fun biomeColor(id:Int):Int{var v=id*0x9e3779b9.toInt();v=v xor(v ushr 16)
    return 0xff000000.toInt() or ((72+(v and 127)) shl 16) or ((72+((v ushr 8) and 127)) shl 8) or (72+((v ushr 16) and 127))}
