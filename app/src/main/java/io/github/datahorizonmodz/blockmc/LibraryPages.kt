// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc

import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.datahorizonmodz.blockmc.storage.*
import io.github.datahorizonmodz.blockmc.nbt.*
import kotlinx.coroutines.*
import java.io.File
import java.util.Date

internal fun dateLabel(t:Long):String=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT).format(Date(t))
@Composable private fun WorldThumb(file:File?,size:Int=52) {
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,file){
        value=null
        if(file!=null)value=withContext(Dispatchers.IO){
            try {
                if(!file.isFile||file.length()>8_000_000L) return@withContext null
                val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                BitmapFactory.decodeFile(file.path,opts)
                if(opts.outWidth !in 1..10000||opts.outHeight !in 1..10000)return@withContext null
                var sample=1
                while(maxOf(opts.outWidth,opts.outHeight)/sample>256)sample*=2
                BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply{inSampleSize=sample})?.asImageBitmap()
            }catch(e:IllegalArgumentException){null}
        }
    }
    val mod=Modifier.size(size.dp).clip(RoundedCornerShape(12.dp))
    bitmap?.let { Image(it,null,mod,contentScale=ContentScale.Crop) }?:Image(painterResource(R.drawable.blockmc_icon),null,mod)
}
@Composable internal fun LibraryPage(worlds:List<WorldEntry>,ready:Boolean,onOpen:(String)->Unit,onSettings:()->Unit,onZip:()->Unit,onFolder:()->Unit,onFavorite:(WorldEntry)->Unit){
    var sort by rememberSaveable{mutableStateOf("Terbaru")}
    val displayed=remember(worlds,sort){
        when(sort){"Favorit"->worlds.filter{it.favorite};"Nama"->worlds.sortedBy{it.name.lowercase(java.util.Locale.ROOT)};else->worlds.sortedByDescending{maxOf(it.lastOpened,it.importedAt)}}
    }
    Column{
        TopLine("BlockMC",trailing={ TextButton(onClick=onSettings){Text("Pengaturan")} })
        LazyColumn(contentPadding=PaddingValues(start=16.dp,end=16.dp,top=8.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            item(key="intro"){Panel{
                SectionLabel("ATLAS LOKAL")
                IntroText("Pustaka world","Impor satu salinan untuk melihat peta dan memeriksa data. World Minecraft asli tidak akan diubah.")
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Button(onClick=onZip){Text("Impor .mcworld")}
                    OutlinedButton(onClick=onFolder){Text("Folder")}
                }
            }}
            item(key="sort"){
                Column{SectionLabel("Salinan tersimpan · ${worlds.size}")
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        listOf("Terbaru","Favorit","Nama").forEach{Choice(it,it==sort){sort=it}}
                    }
                }
            }
            if(displayed.isEmpty())item(key="empty"){Text(if(!ready)"Membaca pustaka…" else if(worlds.isEmpty())"Belum ada world. Pilih arsip .mcworld atau folder yang berisi level.dat dan db/." else "Belum ada world favorit.",color=MaterialTheme.colorScheme.onSurfaceVariant)}
            items(displayed,key={it.id},contentType={"world"}){e->
                Panel{
                    Row(Modifier.fillMaxWidth().clickable{onOpen(e.id)}.padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        WorldThumb(e.thumbnail)
                        Column(Modifier.weight(1f)){Text(e.name,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold);Text(humanBytes(e.bytes),style=MaterialTheme.typography.bodySmall)}
                    }
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text(dateLabel(e.importedAt),Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick={onFavorite(e)}){Text(if(e.favorite)"★ Favorit" else "☆ Favorit")}
                    }
                }
            }
        }
    }
}
internal fun readLevelBytes(dir:File):ByteArray{
    val f=File(dir,"level.dat")
    require(f.isFile&&f.length() in 8..(BedrockNbt.MAX_BYTES.toLong()+8L))
    return f.readBytes()
}
@Composable internal fun OverviewPage(e:WorldEntry,lib:WorldLibrary,revision:Int,back:()->Unit,map:()->Unit,data:()->Unit,players:()->Unit,operation:(String)->Unit,export:()->Unit){
    var info by remember(e.id){mutableStateOf<List<Pair<String,String>>>(emptyList())}
    var state by remember(e.id){mutableStateOf("Membaca level.dat…")}
    LaunchedEffect(e.id,revision){
        try{
            info=lib.withWorkingDirectory(e.id){dir->
                val doc=BedrockNbt.readLevel(readLevelBytes(dir));val root=doc.root
                val out=mutableListOf<Pair<String,String>>()
                doc.levelDatVersion?.let{out+="Versi wadah level.dat" to it.toString()}
                listOf("StorageVersion" to "Versi penyimpanan","RandomSeed" to "Seed","GameType" to "Mode permainan (ID)","Difficulty" to "Kesulitan (ID)","SpawnX" to "Spawn X","SpawnY" to "Spawn Y","SpawnZ" to "Spawn Z").forEach{(key,label)->root.number(key)?.let{out+=label to it.toString()}}
                out.toList()
            };state="Metadata NBT terbaca. Versi permainan yang belum diuji tidak dianggap kompatibel otomatis."
        }catch(x:CancellationException){throw x}catch(x:Exception){state="Metadata belum dapat dibaca. Tidak ada edit level.dat tanpa format yang terverifikasi."}
    }
    Column{
        TopLine("Ringkasan world",back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Panel{SectionLabel("SALINAN LOKAL");Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                WorldThumb(e.thumbnail);Text(e.name,style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
            };Text(state);Button(onClick=map,modifier=Modifier.fillMaxWidth()){Text("Buka peta world")}}
            Panel{SectionLabel("Data world");PairLine("Ukuran",humanBytes(e.bytes));PairLine("Diimpor",dateLabel(e.importedAt));if(e.lastOpened>0)PairLine("Terakhir dibuka",dateLabel(e.lastOpened))
                info.forEach{PairLine(it.first,it.second)}
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    OutlinedButton(onClick=players){Text("Pemain & inventori")};OutlinedButton(onClick=data){Text("Pohon NBT")}
                }
            }
            Panel{SectionLabel("Cadangan & ekspor");Text("Simpan cadangan sebelum mengubah data. Ekspor selalu ke dokumen .mcworld terpisah.")
                Text(if(e.hasBackup)"Cadangan manual tersedia." else "Salinan awal tersedia untuk pemulihan.",style=MaterialTheme.typography.bodySmall)
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    OutlinedButton(onClick={operation("backup")}){Text("Cadangkan")};OutlinedButton(onClick={operation("restore")}){Text("Pulihkan")};TextButton(enabled=e.canUndo,onClick={operation("undo")}){Text("Urungkan edit")}
                };Button(onClick=export){Text("Ekspor .mcworld")}
            }
        }
    }
}
@Composable internal fun SettingsPage(theme:String,reduced:Boolean,choose:(String)->Unit,motion:(Boolean)->Unit,count:Int,totalBytes:Long,back:()->Unit){
    val app=LocalContext.current
    var licenses by rememberSaveable{mutableStateOf(false)}
    var legalFile by rememberSaveable{mutableStateOf("")}
    val prefs=remember(app){app.getSharedPreferences("blockmc_ui_v1",android.content.Context.MODE_PRIVATE)}
    var tileLimit by remember{mutableIntStateOf(prefs.getInt("tileLimit",96).coerceIn(32,160))}
    Column{TopLine("Pengaturan",back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Panel{SectionLabel("Tampilan");Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                listOf("Sistem","Terang","Gelap").forEach{Choice(it,theme==it){choose(it)}}
            };Row(verticalAlignment=Alignment.CenterVertically){Text("Kurangi gerak",Modifier.weight(1f));Switch(reduced,motion,modifier=Modifier.semantics{contentDescription="Kurangi gerak"})}}
            Panel{SectionLabel("Atlas");Text("Batas tile yang disimpan sementara saat membaca peta. Lebih sedikit tile menggunakan lebih sedikit memori.")
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){listOf(32,96,160).forEach{n->Choice("$n tile",n==tileLimit){tileLimit=n;prefs.edit().putInt("tileLimit",n).apply()}}}
            }
            Panel{SectionLabel("Diagnostik lokal");PairLine("Versi aplikasi","${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})");PairLine("Android","API "+Build.VERSION.SDK_INT);PairLine("Arsitektur",Build.SUPPORTED_ABIS.firstOrNull()?:"Tidak tersedia");PairLine("World di pustaka",count.toString());PairLine("Data world (tanpa cadangan)",humanBytes(totalBytes));Text("Pemrosesan hanya di perangkat. Tidak ada pengunggahan diagnostik atau pengambilan data dunia dari server.")}
            Panel{SectionLabel("Tentang BlockMC");Text("Aplikasi independen untuk melihat dan menyunting salinan world Bedrock. Bukan produk resmi Minecraft, Mojang, atau Microsoft.")
                TextButton(onClick={licenses=!licenses}){Text(if(licenses)"Tutup info lisensi" else "Lisensi & atribusi")}
                if(licenses){Text("BlockMC • GNU AGPL-3.0-or-later. Blocktopograph: © 2016 Proto Lambda, para kontributor, dan fork ezmeo. Ikon dan antarmuka BlockMC dibuat khusus untuk proyek ini.")
                    TextButton(onClick={legalFile="AGPL-3.0.txt"}){Text("Baca lisensi lengkap")}
                    TextButton(onClick={legalFile="NOTICE.txt"}){Text("Komponen & atribusi")}}}
        }}
    if(legalFile.isNotEmpty()){
        val body by produceState("Memuat teks lokal…",legalFile){
            value=withContext(Dispatchers.IO){try{ app.assets.open("licenses/"+legalFile).bufferedReader().use{it.readText()} }catch(_:java.io.IOException){"Teks lokal tidak tersedia pada build ini."}}
        }
        AlertDialog(onDismissRequest={legalFile=""},title={Text(if(legalFile=="NOTICE.txt")"Atribusi" else "GNU AGPL versi 3")},
            text={LazyColumn{items(body.lines()){Text(it,style=MaterialTheme.typography.bodySmall)}}},
            confirmButton={TextButton(onClick={legalFile=""}){Text("Tutup")}})
    }
}
