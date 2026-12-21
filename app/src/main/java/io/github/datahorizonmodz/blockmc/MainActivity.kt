// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc

import android.os.Bundle
import android.provider.Settings
import androidx.core.view.WindowCompat
import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.datahorizonmodz.blockmc.storage.*
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException

class MainActivity:ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        setContent { BlockApp() }
    }
}

internal fun Context.hostActivity():ComponentActivity?{
    var next:Context=this
    repeat(8){
        if(next is ComponentActivity)return next as ComponentActivity
        val wrapped=(next as? android.content.ContextWrapper)?.baseContext?:return null
        if(wrapped===next)return null
        next=wrapped
    }
    return null
}
private enum class Page { LIBRARY, OVERVIEW, MAP, DATA, PLAYERS, SETTINGS }
@Composable internal fun humanBytes(bytes:Long):String=android.text.format.Formatter.formatShortFileSize(LocalContext.current,bytes)
internal fun safeProblem(e:Exception):String = when(e){
    is WorldStorageException -> e.message ?: "Salinan world tidak dapat diproses."
    is SecurityException -> "Izin membaca atau menulis dokumen tidak tersedia."
    is java.io.FileNotFoundException -> "Berkas tidak lagi tersedia."
    is java.util.zip.ZipException -> "Arsip tidak dapat dibaca. Pilih file .mcworld yang lengkap."
    is IllegalArgumentException -> "Data atau nilai tidak memenuhi format yang didukung."
    is IOException -> "Operasi penyimpanan gagal. Periksa format, ruang kosong, dan izin."
    else -> "Operasi tidak dapat diselesaikan (${e.javaClass.simpleName})."
}

@Composable private fun BlockApp(){
    val context=LocalContext.current
    val app=context.applicationContext
    val lib=remember(app){WorldLibrary(app)}
    val prefs=remember(app){app.getSharedPreferences("blockmc_ui_v1",Context.MODE_PRIVATE)}
    var theme by remember { mutableStateOf(prefs.getString("theme","Sistem") ?: "Sistem") }
    var reduced by remember { mutableStateOf(prefs.getBoolean("reduce",false)) }
    val systemReduced=remember { Settings.Global.getFloat(app.contentResolver,Settings.Global.ANIMATOR_DURATION_SCALE,1f)==0f }
    var route by rememberSaveable { mutableStateOf(Page.LIBRARY.name) }
    var selected by rememberSaveable { mutableStateOf("") }
    var worlds by remember { mutableStateOf<List<WorldEntry>>(emptyList()) }
    var ready by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    var confirm by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf("") }
    var counts by remember { mutableStateOf("") }
    var currentTask by remember { mutableStateOf<Job?>(null) }
    val scope=rememberCoroutineScope()
    val holder=rememberSaveableStateHolder()
    val snack=remember { SnackbarHostState() }
    fun note(msg:String){ status=msg }
    LaunchedEffect(status){ status?.let { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(it); status=null } }
    LaunchedEffect(revision){try{worlds=withContext(Dispatchers.IO){lib.list()};ready=true}
        catch(e:CancellationException){throw e}catch(e:Exception){ready=true;note(safeProblem(e))}}
    val entry=worlds.firstOrNull{it.id==selected}
    fun go(page:Page){route=page.name}
    fun back(){ when(Page.valueOf(route)){
        Page.MAP,Page.DATA,Page.PLAYERS->go(Page.OVERVIEW)
        else -> go(Page.LIBRARY)
    }}
    fun work(label:String, task:suspend ()->Unit){
        if(currentTask?.isActive==true)return
        busy=label; counts=""
        currentTask=scope.launch{
            try{task(); revision++}
            catch(e:CancellationException){revision++; throw e}
            catch(e:Exception){note(safeProblem(e)); revision++}
            finally{busy=""; counts=""}
        }
    }
    val progress:(StorageProgress)->Unit=remember(scope){
        var last=0L;
        { p -> val t=android.os.SystemClock.elapsedRealtime()
            if(t-last>200L){last=t; scope.launch { if(busy.isNotEmpty()) counts="${p.files} berkas · ${android.text.format.Formatter.formatShortFileSize(app,p.bytes)}" } }
        }
    }
    fun select(id:String){
        if(selected.isNotEmpty()&&selected!=id){
            listOf(Page.OVERVIEW,Page.MAP,Page.DATA,Page.PLAYERS).forEach{holder.removeState("${it.name}:$selected")}
        }
        selected=id
    }
    fun open(id:String){
        select(id); go(Page.OVERVIEW)
        scope.launch{ try{withContext(Dispatchers.IO){lib.markOpened(id)};revision++}catch(e:CancellationException){throw e}catch(e:Exception){note(safeProblem(e))} }
    }
    fun imported(e:WorldEntry){worlds=listOf(e)+worlds.filterNot{it.id==e.id};select(e.id);go(Page.OVERVIEW);note("Salinan world siap. Sumber asli tidak diubah.")}
    val zip=rememberLauncherForActivityResult(OpenDocument()){uri-> if(uri!=null)work("Mengimpor .mcworld"){imported(lib.importArchive(uri,progress))}}
    val tree=rememberLauncherForActivityResult(OpenDocumentTree()){uri-> if(uri!=null)work("Menyalin folder world"){imported(lib.importFolder(uri,progress))}}
    var exportId by rememberSaveable{mutableStateOf("")}
    val save=rememberLauncherForActivityResult(CreateDocument("application/octet-stream")){uri->
        val id=exportId;exportId=""; if(uri!=null&&id.isNotEmpty())work("Mengekspor salinan"){lib.exportWorld(id,uri,progress);note("Salinan .mcworld telah diekspor.")}
    }
    BackHandler(enabled=route!=Page.LIBRARY.name&&busy.isEmpty()){back()}
    val dark=when(theme){"Terang"->false;"Gelap"->true;else->isSystemInDarkTheme()}
    DisposableEffect(context,dark){
        context.hostActivity()?.window?.let{w->
            WindowCompat.getInsetsController(w,w.decorView).apply{
                isAppearanceLightStatusBars=!dark
                isAppearanceLightNavigationBars=!dark
            }
        }
        onDispose{}
    }
    MaterialTheme(colorScheme=if(dark)forestDark else forestLight){
        Scaffold(modifier=Modifier.fillMaxSize(),containerColor=MaterialTheme.colorScheme.background,
            contentWindowInsets=WindowInsets.safeDrawing,snackbarHost={ SnackbarHost(snack) }){pad->
            Box(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()){
                AnimatedContent(targetState=route,transitionSpec={
                    if(reduced||systemReduced) EnterTransition.None togetherWith ExitTransition.None
                    else fadeIn(tween(155)) togetherWith fadeOut(tween(110))
                },label="Halaman"){ key ->
                    holder.SaveableStateProvider("$key:${if(key==Page.LIBRARY.name||key==Page.SETTINGS.name) "" else selected}") {
                        when(Page.valueOf(key)){
                            Page.LIBRARY->LibraryPage(worlds,ready,onOpen=::open,onSettings={go(Page.SETTINGS)},
                                onZip={zip.launch(arrayOf("*/*"))},onFolder={tree.launch(null)},onFavorite={e->
                                    work("Memperbarui favorit"){lib.setFavorite(e.id,!e.favorite)}
                                })
                            Page.SETTINGS->SettingsPage(theme,reduced,{theme=it;prefs.edit().putString("theme",it).apply()},
                                {reduced=it;prefs.edit().putBoolean("reduce",it).apply()},worlds.size,worlds.sumOf{it.bytes},::back)
                            else -> if(entry==null){Column{TopLine("World lokal",::back);Text(if(ready)"Salinan belum tersedia." else "Membaca pustaka…",Modifier.padding(16.dp))}} else when(Page.valueOf(key)){
                                Page.OVERVIEW->OverviewPage(entry,lib,revision,::back,{go(Page.MAP)},{go(Page.DATA)},{go(Page.PLAYERS)},
                                    {confirm=it},{exportId=entry.id;save.launch("BlockMC-"+entry.name.filter { it.isLetterOrDigit() || it=='-' || it=='_' }.take(60).ifBlank{"world"}+"-salinan.mcworld")})
                                Page.MAP->MapPage(entry.id,lib,prefs,::back)
                                Page.DATA,Page.PLAYERS->EditorPage(entry,lib,revision,key==Page.PLAYERS.name,::back,{revision++},::note)
                                else -> Unit
                            }
                        }
                    }
                }
            }
        }
        if(busy.isNotEmpty()) AlertDialog(onDismissRequest={},title={Text(busy)},text={Column{LinearProgressIndicator(Modifier.fillMaxWidth());if(counts.isNotEmpty())Text(counts,Modifier.padding(top=10.dp))}},
            confirmButton={TextButton(onClick={currentTask?.cancel()}){Text("Batalkan")}})
        if(confirm.isNotEmpty()&&entry!=null){val e=entry;val op=confirm
            val title=when(op){"undo"->"Urungkan edit terakhir?";"restore"->"Pulihkan salinan world?";else->"Buat cadangan?"}
            AlertDialog(onDismissRequest={confirm=""},title={Text(title)},text={Text(when(op){
                "undo"->"Salinan kerja akan dikembalikan ke keadaan sebelum edit terakhir."
                "restore"->"Salinan kerja akan diganti dengan cadangan manual terbaru, atau salinan impor awal bila belum ada cadangan."
                else->"Simpan keadaan salinan kerja sekarang sebagai cadangan pemulihan. World asli tetap terpisah."
            })},dismissButton={TextButton(onClick={confirm=""}){Text("Batal")}},confirmButton={Button(onClick={confirm="";work("Memproses salinan"){
                when(op){"undo"->lib.undo(e.id);"restore"->lib.restore(e.id,progress);else->lib.backup(e.id,progress)}
                note("Salinan kerja telah diperbarui.")
            }}){Text("Lanjutkan")}})
        }
    }
}
