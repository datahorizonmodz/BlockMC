// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc

import android.content.SharedPreferences
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import io.github.datahorizonmodz.blockmc.engine.*
import io.github.datahorizonmodz.blockmc.storage.WorldLibrary
import io.github.datahorizonmodz.blockmc.nbt.BedrockNbt
import kotlinx.coroutines.*
import kotlin.math.*

private data class Coverage(val count:Int,val minX:Int,val maxX:Int,val minZ:Int,val maxZ:Int)
private data class Atlas(val map:BedrockMap,val positions:Set<ChunkPos>,val dims:List<Int>,val origin:Map<Int,ChunkPos>,val spawn:JumpPoint?,val coverage:Map<Int,Coverage>,val notes:List<String>)
private data class TileKey(val pos:ChunkPos,val layer:MapMode,val y:Int)
private data class ReadyTile(val info:MapTile,val image:ImageBitmap)
private data class Dot(val x:Double,val y:Double?,val z:Double,val label:String,val kind:String,val dim:Int)
private fun dimName(d:Int)=when(d){0->"Overworld";1->"Nether";2->"The End";else->"Dimensi $d"}
private fun markerName(k:String)=when(k){"player"->"Pemain";"mob"->"Mob";"entity"->"Entitas";"chest"->"Peti";"block_entity"->"Blok berdata";"waypoint"->"Titik simpan";else->k}
private fun modeName(m:MapMode)=when(m){MapMode.SURFACE->"Permukaan";MapMode.BIOME->"Bioma";MapMode.HEIGHT->"Ketinggian";MapMode.SLICE->"Irisan Y"}
private fun spread(a:Int,b:Int):Int=(a.toLong()+b.toLong()).div(2).toInt()
private fun formatY(y:Double?)=y?.let{floor(it).toInt().toString()}?:"?"
@Composable internal fun MapPage(id:String,lib:WorldLibrary,prefs:SharedPreferences,back:()->Unit){
    val context=LocalContext.current
    val host=remember(context){context.hostActivity()}
    var active by remember(host){mutableStateOf(host?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED)!=false)}
    DisposableEffect(host){
        val observer=LifecycleEventObserver{owner,_->active=owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)}
        host?.lifecycle?.addObserver(observer)
        onDispose{host?.lifecycle?.removeObserver(observer)}
    }
    var atlas by remember(id){mutableStateOf<Atlas?>(null)}
    var reason by remember(id){mutableStateOf("Membaca indeks chunk tersimpan…")}
    var cx by rememberSaveable(id){mutableDoubleStateOf(0.0)}
    var cz by rememberSaveable(id){mutableDoubleStateOf(0.0)}
    var zoom by rememberSaveable(id){mutableFloatStateOf(3f)}
    var dim by rememberSaveable(id){mutableIntStateOf(prefs.getInt("d:$id",0))}
    var initialized by rememberSaveable(id){mutableStateOf(false)}
    var modeId by rememberSaveable(id){mutableStateOf(prefs.getString("m:$id","SURFACE")?:"SURFACE")}
    val layer=MapMode.values().firstOrNull{it.name==modeId}?:MapMode.SURFACE
    var height by rememberSaveable(id){mutableIntStateOf(prefs.getInt("y:$id",64))}
    var biomeSurface by rememberSaveable(id){mutableStateOf(prefs.getBoolean("bs:$id",true))}
    var grid by rememberSaveable(id){mutableStateOf(prefs.getBoolean("g:$id",false))}
    var enabledKinds by rememberSaveable(id){mutableStateOf(prefs.getString("k:$id","*")?:"*")}
    var labelMarkers by rememberSaveable(id){mutableStateOf(prefs.getBoolean("labels:$id",false))}
    var opacity by rememberSaveable(id){mutableFloatStateOf(prefs.getFloat("o:$id",1f))}
    var picker by rememberSaveable{mutableStateOf("")}
    var packId by rememberSaveable(id){mutableStateOf(prefs.getString("pack:$id","").orEmpty())}
    var packList by remember(id){mutableStateOf<List<PackRef>?>(null)}
    var palette by remember(id,packId){mutableStateOf<PackPalette?>(null)}
    var packStatus by remember(id,packId){mutableStateOf("")}
    LaunchedEffect(id,active,picker){
        if(active&&picker=="layers"&&packList==null)try{packList=lib.withWorkingDirectory(id,LocalPack::available)}
        catch(x:CancellationException){throw x}catch(_:Exception){packStatus="Daftar paket tidak dapat dibaca."}
    }
    LaunchedEffect(id,active,packId){
        if(active && packId.isNotEmpty() && palette==null){
            packStatus="Membaca warna dari PNG lokal…"
            val c=currentCoroutineContext()
            try{val found=lib.withWorkingDirectory(id){LocalPack.colors(it,packId){!c.isActive}}
                palette=found;packStatus="${found.colors.size} warna blok terbaca · ${found.skipped} entri dilewati"+(if(found.limited)" · batas baca tercapai" else "")
            }catch(x:CancellationException){throw x}catch(_:Exception){packStatus="Format paket belum didukung. Menggunakan palet BlockMC."}
        }
    }
    var tappedX by rememberSaveable { mutableStateOf<Int?>(null) }
    var tappedZ by rememberSaveable { mutableStateOf<Int?>(null) }
    val density=LocalDensity.current.density
    val px=zoom*density
    var size by remember{mutableStateOf(IntSize.Zero)}
    var waypoints by remember(id){ mutableStateOf(prefs.getString("w:$id","").orEmpty()) }
    val allDots=remember(atlas,waypoints,dim){
        val regular=atlas?.map?.markers.orEmpty().asSequence().filter{it.dimension==dim}
            .map{Dot(it.x,it.y,it.z,it.label,it.kind,it.dimension)}
        val custom=waypoints.lines().mapNotNull{it.split(",").takeIf{p->p.size==3}?.let{p->
            val d=p[0].toIntOrNull()?:return@let null;val x=p[1].toIntOrNull()?:return@let null;val z=p[2].toIntOrNull()?:return@let null
            if(d==dim)Dot(x+0.5,null,z+0.5,"Titik simpan","waypoint",d) else null}}
        regular.plus(custom).toList()
    }
    val kinds=remember(allDots){allDots.map{it.kind}.distinct().sorted()}
    val shownKinds=remember(enabledKinds,kinds){if(enabledKinds=="*")kinds.toSet() else enabledKinds.split("|").toSet()}
    val markers=remember(allDots,shownKinds){allDots.filter{it.kind in shownKinds}}
    LaunchedEffect(id,active){
        if(!active)return@LaunchedEffect
        var opened:BedrockMap?=null
        val task=currentCoroutineContext()
        try{
            val indexed=lib.withWorkingDirectory(id){dir->
                val m=BedrockMap.open(dir){!task.isActive};opened=m
                val sp=try{val root=BedrockNbt.readLevel(readLevelBytes(dir)).root
                    val x=root.number("SpawnX")?.toInt();val z=root.number("SpawnZ")?.toInt();if(x!=null&&z!=null)JumpPoint(x,z)else null
                }catch(e:CancellationException){throw e}catch(_:Exception){null}
                val grouped=m.chunks.groupBy{it.dimension};val orig=grouped.mapValues{(_,cs)->cs.minByOrNull{p->p.x.toDouble()*p.x+p.z.toDouble()*p.z}!!}
                val area=grouped.mapValues{(_,cs)->Coverage(cs.size,cs.minOf{it.x},cs.maxOf{it.x},cs.minOf{it.z},cs.maxOf{it.z})}
                Atlas(m,m.chunks.toHashSet(),grouped.keys.sorted(),orig,sp,area,m.notes)
            }
            atlas=indexed; reason=if(indexed.dims.isEmpty())"Tidak ada chunk tersimpan yang dapat didekode." else ""
            if(!initialized&&indexed.dims.isNotEmpty()){
                if(dim !in indexed.dims)dim=indexed.dims.first()
                val origin=indexed.origin[dim];cx=(origin?.x?:0)*16.0+8;cz=(origin?.z?:0)*16.0+8;initialized=true
            }
            awaitCancellation()
        } catch(x:CancellationException){throw x}catch(e:Exception){reason="Peta tidak dapat dibuka. "+safeProblem(e)}
        finally { atlas=null;withContext(NonCancellable+Dispatchers.IO){opened?.let{synchronized(it){it.close()}}} }
    }
    val left=blockToChunk(floor(cx-size.width/(2f*px)).toInt())
    val right=blockToChunk(floor(cx+size.width/(2f*px)).toInt())
    val north=blockToChunk(floor(cz-size.height/(2f*px)).toInt())
    val south=blockToChunk(floor(cz+size.height/(2f*px)).toInt())
    val visible=remember(atlas,dim,left,right,north,south){
        val indices=atlas?.positions.orEmpty()
        val count=(right.toLong()-left+1)*(south.toLong()-north+1)
        val window=if(indices.size.toLong()<count)indices.filter{it.dimension==dim&&it.x in left..right&&it.z in north..south}
            else buildList{for(z in north..south)for(x in left..right){val p=ChunkPos(x,z,dim);if(p in indices)add(p)}}
        window.sortedBy{abs(it.x-spread(left,right))+abs(it.z-spread(north,south))}
    }
    val cache=remember(id,palette){object:LinkedHashMap<TileKey,ReadyTile>(128,.75f,true){}}
    var limit by remember{mutableIntStateOf(prefs.getInt("tileLimit",96).coerceIn(32,160))}
    var cacheEpoch by remember{mutableIntStateOf(0)}
    val tileY=when(layer){MapMode.SLICE->height;MapMode.BIOME->if(biomeSurface)Int.MIN_VALUE else height;else->0}
    var tiles by remember(atlas,dim,layer,tileY,palette){mutableStateOf<Map<ChunkPos,ReadyTile>>(emptyMap())}
    var tileError by remember{mutableStateOf(false)}
    var decodeNotes by remember(atlas){mutableStateOf(atlas?.notes.orEmpty())}
    LaunchedEffect(atlas,visible,layer,tileY,limit,cacheEpoch,palette){
        val a=atlas; tileError=false
        val window=visible.take(limit)
        val result=linkedMapOf<ChunkPos,ReadyTile>()
        for(p in window)cache[TileKey(p,layer,tileY)]?.let{result[p]=it}
        tiles=result.toMap()
        if(a!=null){
            try{
                for(p in window){
                    ensureActive();val k=TileKey(p,layer,tileY)
                    if(result[p]==null){
                        val next=withContext(Dispatchers.IO){synchronized(a.map){
                            val info=a.map.tile(p,layer,tileY)
                            val custom=palette?.colors
                            val argb=if(!custom.isNullOrEmpty() && (layer==MapMode.SURFACE||layer==MapMode.SLICE))
                                IntArray(256){i->info.cells[i].block?.let(custom::get)?:info.colors[i]} else info.colors
                            ReadyTile(info,Bitmap.createBitmap(argb,16,16,Bitmap.Config.ARGB_8888).asImageBitmap())
                        }}
                        cache[k]=next;result[p]=next
                        while(cache.size>limit)cache.remove(cache.keys.first())
                        if(result.size%6==0)tiles=result.toMap()
                    }
                }
            }catch(e:CancellationException){throw e}catch(e:Exception){tileError=true}
            tiles=result.toMap()
            decodeNotes=withContext(Dispatchers.IO){a.map.notes}
        }
    }
    fun zoomBy(f:Float){zoom=(zoom*f).coerceIn(1.8f,32f)}
    fun move(x:Double,z:Double){cx=x;cz=z;tappedX=null;tappedZ=null}
    val detailX=tappedX?:floor(cx).toInt();val detailZ=tappedZ?:floor(cz).toInt()
    val cell=tiles[ChunkPos(blockToChunk(detailX),blockToChunk(detailZ),dim)]?.info?.cells?.getOrNull(blockInChunk(detailZ)*16+blockInChunk(detailX))
    val visibleMarkers=remember(markers,left,right,north,south,zoom.toInt()){
        val minX=left*16.0;val maxX=(right+1)*16.0;val minZ=north*16.0;val maxZ=(south+1)*16.0
        val seen=mutableSetOf<Pair<Int,Int>>()
        markers.asSequence().filter{it.x>=minX&&it.x<maxX&&it.z>=minZ&&it.z<maxZ}
            .filter{zoom>4||seen.add(Pair(floor(it.x/8).toInt(),floor(it.z/8).toInt()))}.take(600).toList()
    }
    val radius=4.5f*density
    val playerShape=remember(radius){Path().apply{moveTo(0f,-radius*1.3f);lineTo(radius,radius);lineTo(0f,radius*.55f);lineTo(-radius,radius);close()}}
    val waypointShape=remember(radius){Path().apply{moveTo(0f,-radius*1.2f);lineTo(radius,0f);lineTo(0f,radius*1.2f);lineTo(-radius,0f);close()}}
    val fontScale=LocalDensity.current.fontScale
    val labelPaint=remember(density,fontScale,opacity){android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{
        textSize=12f*density*fontScale.coerceIn(1f,2f);color=android.graphics.Color.WHITE;alpha=(255*opacity).toInt();setShadowLayer(2.0f*density,0f,1f*density,android.graphics.Color.BLACK)
    }}
    val labels=remember(labelMarkers,visibleMarkers,zoom.toInt(),fontScale){
        if(!labelMarkers)emptyList() else{
            val occupied=mutableSetOf<Pair<Int,Int>>()
            visibleMarkers.asSequence().filter{m->occupied.add(floor(m.x*maxOf(1,zoom.toInt())/(120*fontScale)).toInt() to floor(m.z*maxOf(1,zoom.toInt())/(24*fontScale)).toInt())}
                .take(15).map{m->m to m.label.removePrefix("minecraft:").take(20)}.toList()
        }
    }
    val exactLayer=layer
    Column(Modifier.fillMaxSize()){
        TopLine("Atlas",back){TextButton(onClick={picker="layers"}){Text("Lapisan")};TextButton(onClick={picker="jump"}){Text("Cari")}}
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
            SectionLabel(dimName(dim));Text("·");Text(modeName(layer));if(layer==MapMode.BIOME&&biomeSurface)Text("di permukaan") else if(layer==MapMode.SLICE||layer==MapMode.BIOME)Text("Y $height")
        }
        Box(Modifier.fillMaxWidth().weight(1f)){
            Canvas(Modifier.fillMaxSize().background(Color(0xFF29322E)).onSizeChanged{size=it}
                .semantics{
                    contentDescription="Peta data tersimpan. X $detailX, Z $detailZ. Gunakan Cari untuk menuju koordinat."
                    customActions=listOf(
                        CustomAccessibilityAction("Periksa sel tengah"){tappedX=floor(cx).toInt();tappedZ=floor(cz).toInt();picker="cell";true},
                        CustomAccessibilityAction("Ke koordinat"){picker="jump";true}
                    )
                }
                .pointerInput(density){detectTransformGestures{centroid,pan,z,_->
                    val prior=zoom*density;val next=(zoom*z).coerceIn(1.8f,32f)
                    cx=zoomAnchor(cx,centroid.x,size.width/2f,pan.x,prior,next*density)
                    cz=zoomAnchor(cz,centroid.y,size.height/2f,pan.y,prior,next*density);zoom=next;tappedX=null;tappedZ=null
                }}.pointerInput(Unit){detectTapGestures{p->
                    tappedX=floor(cx+(p.x-size.width/2f)/(zoom*density)).toInt();tappedZ=floor(cz+(p.y-size.height/2f)/(zoom*density)).toInt();picker="cell"
                }}){
                val mx=this.size.width/2f;val mz=this.size.height/2f
                val step=(22*density)
                var t=-this.size.height
                while(t<this.size.width){ drawLine(Color.White.copy(alpha=.055f),Offset(t,0f),Offset(t+this.size.height,this.size.height),1f);t+=step }
                tiles.forEach{(p,v)->
                    val x=(mx+(p.x*16.0-cx)*px).roundToInt();val z=(mz+(p.z*16.0-cz)*px).roundToInt()
                    val w=(mx+((p.x+1)*16.0-cx)*px).roundToInt()-x
                    val h=(mz+((p.z+1)*16.0-cz)*px).roundToInt()-z
                    if(w>0&&h>0){drawImage(v.image,dstOffset=IntOffset(x,z),dstSize=IntSize(w,h),filterQuality=FilterQuality.None)
                        if(grid) drawRect(Color.White.copy(alpha=.3f),Offset(x.toFloat(),z.toFloat()),Size(w.toFloat(),h.toFloat()),style=Stroke(1f))}
                }
                visibleMarkers.forEach{m->val pos=Offset((mx+(m.x-cx)*px).toFloat(),(mz+(m.z-cz)*px).toFloat())
                    val r=4.5f*density;val tint=when(m.kind){"player"->Color(0xFF84DDFF);"chest","block_entity"->Color(0xFFEDBD77);"waypoint"->Color(0xFFF6E99E);else->Color(0xFFFFAD9D)}
                    if(m.kind=="chest"||m.kind=="block_entity"){drawRect(Color.Black.copy(alpha=.75f*opacity),pos-Offset(r,r),Size(2*r,2*r));drawRect(tint.copy(alpha=opacity),pos-Offset(r*.7f,r*.7f),Size(1.4f*r,1.4f*r))}
                    else if(m.kind=="player"||m.kind=="waypoint"){
                        val shape=if(m.kind=="player")playerShape else waypointShape
                        translate(pos.x,pos.y){drawPath(shape,Color.Black.copy(alpha=opacity),style=Stroke(2*density));drawPath(shape,tint.copy(alpha=opacity))}
                    } else {drawCircle(Color.Black.copy(alpha=.75f*opacity),r+1f,pos);drawCircle(tint.copy(alpha=opacity),r*.78f,pos)}

                }
                labels.forEach{(m,s)->drawContext.canvas.nativeCanvas.drawText(s,(mx+(m.x-cx)*px).toFloat()+radius*1.5f,(mz+(m.z-cz)*px).toFloat()-radius,labelPaint)}
                val c=Offset(mx,mz);drawCircle(Color.Black.copy(alpha=.65f),5*density,c,style=Stroke(3*density));drawCircle(Color.White,5*density,c,style=Stroke(1*density))
            }
            Surface(Modifier.align(Alignment.TopStart).padding(8.dp),shape=MaterialTheme.shapes.small,color=Color(0xDF1E2922)){Text("↑  U",Modifier.padding(8.dp),color=Color.White)}
            if(reason.isNotEmpty())Surface(Modifier.align(Alignment.Center).padding(16.dp),shape=MaterialTheme.shapes.medium){Text(reason,Modifier.padding(12.dp))}
            Row(Modifier.align(Alignment.BottomEnd).padding(8.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                Button(onClick={zoomBy(.75f)},modifier=Modifier.semantics{contentDescription="Perkecil peta"}){Text("−")}
                Button(onClick={zoomBy(1.4f)},modifier=Modifier.semantics{contentDescription="Perbesar peta"}){Text("+")}
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=6.dp)){
            Text("X $detailX    Y ${cell?.y?:"?"}    Z $detailZ",style=MaterialTheme.typography.titleMedium)
            Text(if(tileError)"Sebagian tile tidak dapat dibaca." else "${tiles.size}/${visible.size} chunk pada jendela · arsir = tidak teramati",style=MaterialTheme.typography.bodySmall)
        }
    }
    if(picker=="layers")AlertDialog(onDismissRequest={picker=""},title={Text("Lapisan & legenda")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(5.dp)){
        SectionLabel("Dimensi terindeks")
        Row(Modifier.horizontalScroll(rememberScrollState())){atlas?.dims.orEmpty().forEach{d->Choice(dimName(d),dim==d){dim=d;prefs.edit().putInt("d:$id",d).apply();atlas?.origin?.get(d)?.let{move(it.x*16.0+8,it.z*16.0+8)}}}}
        atlas?.coverage?.get(dim)?.let{bounds->
            Text("${bounds.count} chunk terindeks · X ${bounds.minX*16L}…${bounds.maxX*16L+15}, Z ${bounds.minZ*16L}…${bounds.maxZ*16L+15}. Area di antaranya belum tentu tersimpan.",style=MaterialTheme.typography.bodySmall)
        }
        SectionLabel("Representasi")
        Row(Modifier.horizontalScroll(rememberScrollState())){MapMode.values().forEach{m->Choice(modeName(m),m==layer){modeId=m.name;prefs.edit().putString("m:$id",m.name).apply()}}}
        Text(when(layer){MapMode.SURFACE->"Warna menunjukkan kategori blok tersimpan.";MapMode.HEIGHT->"Warna menunjukkan tinggi kolom dari data tersimpan.";MapMode.BIOME->"Warna mewakili ID bioma teramati; ketuk untuk nilai.";MapMode.SLICE->"Irisan blok pada Y yang dipilih."})
        if(layer==MapMode.BIOME)Row(verticalAlignment=Alignment.CenterVertically){Text("Bioma pada permukaan",Modifier.weight(1f));Switch(biomeSurface,{biomeSurface=it;prefs.edit().putBoolean("bs:$id",it).apply()})}
        if(layer==MapMode.SLICE||(layer==MapMode.BIOME&&!biomeSurface)){var yInput by remember(height){mutableStateOf(height.toString())};OutlinedTextField(yInput,{yInput=it.take(6)},label={Text("Ketinggian Y")},singleLine=true)
            TextButton(enabled=(yInput.toIntOrNull() ?: 2048) in -2048..2047,onClick={height=yInput.toInt();prefs.edit().putInt("y:$id",height).apply()}){Text("Terapkan Y")}}
        Row(verticalAlignment=Alignment.CenterVertically){Text("Garis chunk",Modifier.weight(1f));Switch(grid,{grid=it;prefs.edit().putBoolean("g:$id",it).apply()})}
        SectionLabel("Marker tersimpan")
        if(kinds.isEmpty())Text("Belum ada marker teramati di dimensi ini.")
        kinds.forEach{k->Row(verticalAlignment=Alignment.CenterVertically){Text(markerName(k),Modifier.weight(1f));Checkbox(k in shownKinds,{
            val s=shownKinds.toMutableSet();if(it)s.add(k)else s.remove(k);enabledKinds=s.joinToString("|");prefs.edit().putString("k:$id",enabledKinds).apply()
        })}}
        Row(verticalAlignment=Alignment.CenterVertically){Text("Label marker",Modifier.weight(1f));Switch(labelMarkers,{labelMarkers=it;prefs.edit().putBoolean("labels:$id",it).apply()})}
        Text("Opasitas marker ${(opacity*100).toInt()}%");Slider(opacity,{opacity=it},valueRange=.2f..1f,onValueChangeFinished={prefs.edit().putFloat("o:$id",opacity).apply()})
        SectionLabel("Palet blok lokal")
        Text("Gunakan warna rata-rata tekstur PNG muka atas dari resource pack di dalam salinan world, jika Anda berhak menggunakannya. Hanya memengaruhi permukaan dan irisan Y.",style=MaterialTheme.typography.bodySmall)
        if(packList?.isEmpty()==true)Text("Tidak ada paket dengan blocks.json dan atlas terpetakan.",style=MaterialTheme.typography.bodySmall)
        if(!packList.isNullOrEmpty()||packId.isNotEmpty()){
            Choice("Palet BlockMC",packId.isEmpty()){packId="";prefs.edit().remove("pack:$id").apply()}
            packList.orEmpty().forEach{pack->Choice(pack.label,packId==pack.uuid){packId=pack.uuid;prefs.edit().putString("pack:$id",pack.uuid).apply()}}
        }
        if(packStatus.isNotEmpty())Text(packStatus,style=MaterialTheme.typography.bodySmall)
        SectionLabel("Cache render sementara");Row(Modifier.horizontalScroll(rememberScrollState())){listOf(32,96,160).forEach{n->Choice("$n tile",n==limit){limit=n;prefs.edit().putInt("tileLimit",n).apply();cache.clear();cacheEpoch++}}}
        TextButton(onClick={cache.clear();cacheEpoch++}){Text("Muat ulang tile terlihat")}
        decodeNotes.forEach{Text(it,style=MaterialTheme.typography.bodySmall)}
    }},confirmButton={TextButton(onClick={picker=""}){Text("Tutup")}})
    if(picker=="jump") {
        var x by remember{mutableStateOf(detailX.toString())};var z by remember{mutableStateOf(detailZ.toString())}
        var query by remember{mutableStateOf("")}
        val hits=remember(query,allDots){allDots.filter{it.label.contains(query,ignoreCase=true)||it.kind.contains(query,ignoreCase=true)}.take(20)}
        AlertDialog(onDismissRequest={picker=""},title={Text("Menuju lokasi")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){OutlinedTextField(x,{x=it.take(10)},Modifier.weight(1f),label={Text("X")},singleLine=true);OutlinedTextField(z,{z=it.take(10)},Modifier.weight(1f),label={Text("Z")},singleLine=true)}
            Button(enabled=jumpPoint(x,z)!=null,onClick={jumpPoint(x,z)?.let{move(it.x+.5,it.z+.5);picker=""}}){Text("Ke koordinat")}
            if(dim==0&&atlas?.spawn!=null)TextButton(onClick={atlas?.spawn?.let{move(it.x.toDouble(),it.z.toDouble());picker=""}}){Text("Ke spawn world")}
            OutlinedTextField(query,{query=it.take(80)},label={Text("Cari marker pada dimensi ini")},singleLine=true)
            hits.forEach{m->TextButton(onClick={move(m.x,m.z);picker=""}){Text("${m.label} · ${floor(m.x).toInt()}, ${formatY(m.y)}, ${floor(m.z).toInt()}")}}
            if(hits.isEmpty())Text("Tidak ada marker yang cocok.")
        }},confirmButton={TextButton(onClick={picker=""}){Text("Tutup")}})
    }
    if(picker=="cell"){
        val around=markers.filter{abs(it.x-detailX-.5)<2&&abs(it.z-detailZ-.5)<2}.take(12)
        val point="$dim,$detailX,$detailZ";val saved=point in waypoints.lines()
        val biome=cell?.biome
        val observed=if(exactLayer==MapMode.BIOME&&biome!=null)tiles.values.sumOf{t->t.info.cells.count{it.biome==biome}}else null
        AlertDialog(onDismissRequest={picker=""},title={Text("Sel peta")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(5.dp)){
            PairLine("Koordinat","X $detailX · Y ${cell?.y?:"?"} · Z $detailZ");PairLine("Dimensi",dimName(dim))
            PairLine("Blok",cell?.block?:"Tidak teramati");PairLine("Bioma",biome?.let{"ID $it"}?:"Tidak teramati")
            observed?.let{Text("Luas teramati: $it blok² pada tile yang telah dimuat, bukan total world.")}
            around.forEach{Text("${markerName(it.kind)} · ${it.label} · Y ${formatY(it.y)}")}
            TextButton(onClick={val l=waypoints.lines().filter{it.isNotBlank()&&it!=point}.toMutableList();if(!saved)l.add(point);waypoints=l.takeLast(128).joinToString("\n");prefs.edit().putString("w:$id",waypoints).apply()}){Text(if(saved)"Hapus titik simpan" else "Simpan titik ini")}
        }},confirmButton={TextButton(onClick={picker=""}){Text("Tutup")}})
    }
}
