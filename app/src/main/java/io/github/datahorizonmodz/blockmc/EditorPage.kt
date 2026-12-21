// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.datahorizonmodz.blockmc.nbt.*
import io.github.datahorizonmodz.blockmc.storage.*
import kotlinx.coroutines.*

private val supportedLevelKeys=setOf<String?>("Difficulty","GameType","LevelName")
internal data class TreeRow(val path:String,val label:String,val depth:Int,val node:NbtNode)
internal fun rowsFor(root:NbtNode,expanded:Set<String>,query:String,limit:Int):List<TreeRow>{
    val result=ArrayList<TreeRow>();val find=query.trim()
    fun visit(node:NbtNode,path:String,depth:Int,fallback:String){
        if(result.size>=limit)return
        val label=node.name?.ifBlank{fallback}?:fallback
        val match=find.isEmpty()||label.contains(find,true)||node.typeName.equals(find,true)||
            (node.type !in 9..10 && node.summary.contains(find,true))
        if(match)result.add(TreeRow(path,label,depth,node))
        if(find.isNotEmpty()||path in expanded){
            for((i,child) in node.children.withIndex()){
                visit(child,"$path/$i",depth+1,"[$i]")
                if(result.size>=limit)break
            }
        }
    }
    visit(root,"0",0,"Root");return result
}
private data class EditInput(val node:NbtNode?,val slot:InventorySlot?,val hint:String,val old:String,val enchantIndex:Int?=null)
private val difficultyOptions=listOf("Damai (0)","Mudah (1)","Normal (2)","Sulit (3)")
private val modeOptions=listOf("Survival (0)","Kreatif (1)","Petualangan (2)")
@Composable internal fun EditorPage(entry:WorldEntry,lib:WorldLibrary,revision:Int,playerMode:Boolean,back:()->Unit,updated:()->Unit,note:(String)->Unit){
    var records by remember(entry.id){mutableStateOf<List<PlayerRecord>>(emptyList())}
    var player by rememberSaveable(entry.id){mutableIntStateOf(0)}
    var inspect by rememberSaveable {mutableStateOf(false)}
    var group by rememberSaveable {mutableStateOf("Inventory")}
    var doc by remember{mutableStateOf<NbtDocument?>(null)}
    var message by remember{mutableStateOf("Membaca data…")}
    val rec=records.getOrNull(player)
    var saved by remember(entry.id){mutableStateOf<SavedRecord?>(null)}
    var recordPage by remember(entry.id){mutableStateOf<RecordPage?>(null)}
    var showSaved by rememberSaveable {mutableStateOf(false)}
    var scanStatus by remember{mutableStateOf("")}
    LaunchedEffect(entry.id,revision,showSaved){
        if(!playerMode && showSaved && recordPage==null){
            scanStatus="Membaca record tersimpan…"
            try{val c=currentCoroutineContext();recordPage=lib.withWorkingDirectory(entry.id){SavedRecords.listIn(it){!c.isActive}};scanStatus=""}
            catch(e:CancellationException){throw e}catch(e:Exception){scanStatus=safeProblem(e)}
        }
    }
    LaunchedEffect(entry.id,playerMode,revision){
        if(playerMode){records=emptyList();doc=null;message="Mencari pemain tersimpan…"
            try{val c=currentCoroutineContext();records=lib.withWorkingDirectory(entry.id){PlayerRecords.listIn(it){!c.isActive}}
                if(player !in records.indices)player=0;if(records.isEmpty())message="Tidak ada record pemain tersimpan yang didukung."}
            catch(e:CancellationException){throw e}catch(e:Exception){message=safeProblem(e)}
        }
    }
    LaunchedEffect(entry.id,rec,saved,playerMode,revision){
        doc=null
        if(playerMode&&rec==null)return@LaunchedEffect
        message="Membaca NBT…"
        try{doc=lib.withWorkingDirectory(entry.id){dir->if(rec!=null&&playerMode)PlayerRecords.readIn(dir,rec) else saved?.let{SavedRecords.readIn(dir,it)} ?: BedrockNbt.readLevel(readLevelBytes(dir))};message=""}
        catch(e:CancellationException){throw e}catch(e:Exception){message="Data tidak dapat disunting. "+safeProblem(e)}
    }
    val current=doc
    val containerMode=!playerMode&&saved?.isContainer==true
    val isTree=(!playerMode&&!containerMode)||inspect
    var expanded by remember(current){mutableStateOf(setOf("0"))}
    var query by rememberSaveable{mutableStateOf("")}
    var limit by remember(current,query){mutableIntStateOf(500)}
    var rows by remember(current){mutableStateOf<List<TreeRow>>(emptyList())}
    LaunchedEffect(current,expanded,query,limit,isTree){
        if(current!=null&&isTree){if(query.isNotEmpty())delay(125);rows=withContext(Dispatchers.Default){rowsFor(current.root,expanded,query,limit)}}
    }
    val slots by produceState<List<InventorySlot>>(emptyList(),current){value=if(current!=null&&(playerMode||containerMode))withContext(Dispatchers.Default){PlayerNbt.slots(current)}else emptyList()}
    var input by remember(current){mutableStateOf<EditInput?>(null)}
    var preview by remember(current){mutableStateOf<NbtChange?>(null)}
    var saving by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val edit=input
    if(edit!=null){
        // Keep real IME input in the activity window, never in a second dialog root over a
        // focused search field. Numeric enums choose actual supported values instead of text.
        EditFields(edit,back={input=null}){value->
            try{
                val source=requireNotNull(current)
                preview=when{
                    edit.slot!=null&&edit.enchantIndex!=null->PlayerNbt.enchantPreview(source,edit.slot,edit.enchantIndex,requireNotNull(value.toIntOrNull()))
                    edit.slot!=null->PlayerNbt.countPreview(source,edit.slot,requireNotNull(value.toIntOrNull()))
                    else->NbtEdit.levelPreview(source,requireNotNull(edit.node),value)
                }
                input=null
                null
            }catch(_:IllegalArgumentException){"Nilai tidak valid atau sama dengan nilai saat ini."}
        }
        return
    }
    Column{
        TopLine(if(playerMode)"Pemain & inventori" else "Pohon NBT",back)
        if(!playerMode){
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){
                TextButton(onClick={saved=null;query="";inspect=false}){Text("level.dat")}
                TextButton(onClick={showSaved=true}){Text("Entitas & wadah")}
                if(containerMode)TextButton(onClick={inspect=!inspect}){Text(if(inspect)"Lihat slot" else "Lihat NBT")}
                saved?.let{Text(it.label,style=MaterialTheme.typography.bodySmall)}
            }
            if(showSaved)AlertDialog(onDismissRequest={showSaved=false},title={Text("Record teramati")},text={Column{
                if(scanStatus.isNotBlank())Text(scanStatus)
                recordPage?.let{list->
                    if(list.records.isEmpty())Text("Tidak ada record yang dapat dikenali dalam pemindaian ini.")
                    if(list.limited||list.skipped>0)Text("Cakupan parsial · dilewati: ${list.skipped}",style=MaterialTheme.typography.bodySmall)
                    LazyColumn{items(list.records){item->TextButton(onClick={saved=item;showSaved=false;query="";inspect=false}){Text(item.label+(if(item.isContainer)" · Wadah" else ""))}}}
                }
            }},confirmButton={TextButton(onClick={showSaved=false}){Text("Tutup")}})
        }
        if(playerMode&&records.isNotEmpty()){
            var choose by remember{mutableStateOf(false)}
            Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){
                TextButton(onClick={choose=true}){Text((rec?.label?:"Pilih pemain")+" ▾")}
                TextButton(onClick={inspect=!inspect}){Text(if(inspect)"Lihat inventori" else "Lihat NBT")}
            }
            if(choose)AlertDialog(onDismissRequest={choose=false},title={Text("Pemain tersimpan")},text={
                LazyColumn{itemsIndexed(records){i,r->TextButton(onClick={player=i;choose=false}){Text(r.label)}}}
            },confirmButton={TextButton(onClick={choose=false}){Text("Tutup")}})
        }
        if(message.isNotEmpty())Text(message,Modifier.padding(16.dp),color=MaterialTheme.colorScheme.onSurfaceVariant)
        if(current!=null&&isTree){
            OutlinedTextField(query,{query=it.take(96)},Modifier.fillMaxWidth().padding(horizontal=12.dp),
                singleLine=true,label={Text("Cari nama, tipe, atau nilai")})
            LazyColumn(contentPadding=PaddingValues(12.dp), verticalArrangement=Arrangement.spacedBy(1.dp)){
                items(rows,key={it.path},contentType={it.node.type}){r->
                    val branch=r.node.type in 9..10
                    val rule=if(!playerMode&&saved==null&&r.depth==1&&r.node.name in supportedLevelKeys)NbtEdit.levelRules(current,r.node)else null
                    Row(Modifier.fillMaxWidth().then(if(branch||rule!=null)Modifier.clickable{
                        if(branch){expanded=if(r.path in expanded)expanded-r.path else expanded+r.path}
                        else if(rule!=null)input=EditInput(r.node,null,rule,r.node.value.toString())
                    }else Modifier).padding(start=(4+minOf(r.depth,7)*9).dp,end=5.dp,top=6.dp,bottom=6.dp)
                        .heightIn(min=40.dp),verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f)){
                            Text((if(branch){if(r.path in expanded)"▾ " else "▸ "}else "")+r.label,maxLines=2,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.SemiBold)
                            Text(r.node.summary,style=MaterialTheme.typography.bodySmall,maxLines=3,overflow=TextOverflow.Ellipsis)
                        }
                        Text(r.node.typeName+(if(rule!=null)" · Edit" else ""),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                    };HorizontalDivider(color=MaterialTheme.colorScheme.outline.copy(alpha=.2f))
                }
                if(rows.size>=limit&&limit<10000)item{TextButton(onClick={limit+=500}){Text("Tampilkan lebih banyak")}}
                if(rows.isEmpty()&&query.isNotEmpty())item{Text("Tidak ada tag yang cocok.")}
            }
        } else if(current!=null){
            val groups=(if(containerMode)listOf("Items")else listOf("Inventory","Armor","Offhand","EnderChestInventory")).filter{current.root.child(it)!=null}
            val selectedGroup=group.takeIf{it in groups}?:groups.firstOrNull()
            val selectedSlots=slots.filter{it.group==selectedGroup}
            val slotMap=selectedSlots.groupBy{it.index}
            val maxSlots=when(selectedGroup){"Inventory"->36;"Armor"->4;"Offhand"->1;"EnderChestInventory","Items"->27;else->0}
            var chosen by remember(current,selectedGroup){mutableStateOf<InventorySlot?>(null)}
            LazyColumn(contentPadding=PaddingValues(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                item{Panel{SectionLabel(if(containerMode)"Wadah tersimpan · hanya baca" else "Record pemain")
                    val pos=current.root.child("Pos")?.children?.takeIf{it.size==3}
                    if(pos!=null)PairLine("X / Y / Z",pos.joinToString(" / "){it.summary})
                    listOf("DimensionId","PlayerLevel","Health").forEach{k->current.root.number(k)?.let{PairLine(k,it.toString())}}
                    Text("Slot bertanda — tidak berisi item yang terbaca. Tag tambahan tetap tersimpan.",style=MaterialTheme.typography.bodySmall)
                }}
                item{Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    groups.forEach{g->Choice(when(g){"Armor"->"Armor";"Offhand"->"Tangan kedua";"EnderChestInventory"->"Ender chest";"Items"->"Isi wadah";else->"Inventori"},selectedGroup==g){group=g}}
                }}
                if(groups.isEmpty())item{Text("Tidak ada daftar inventori yang dikenali. Periksa pohon NBT pemain.")}
                items((maxSlots+3)/4,key={it}){row->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    repeat(4){c->val idx=row*4+c
                        if(idx>=maxSlots)Spacer(Modifier.weight(1f))else{
                            val el=slotMap[idx]?.firstOrNull()
                            Surface(Modifier.weight(1f).heightIn(min=66.dp),shape=MaterialTheme.shapes.small,color=MaterialTheme.colorScheme.surfaceVariant){
                                Column(Modifier.then(if(el!=null)Modifier.clickable{chosen=el}else Modifier).padding(6.dp)){
                                    Text("#$idx",style=MaterialTheme.typography.labelSmall);Text(el?.itemId?.substringAfter(':')?:"—",maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
                                    if(el!=null)Text("× ${el.count?:"?"}",style=MaterialTheme.typography.labelSmall)
                                }
                            }
                        }}
                }}
                if(selectedSlots.any{it.index !in 0 until maxSlots || (slotMap[it.index]?.size?:0)>1})item{Text("Beberapa slot tidak standar atau ambigu. Periksa seluruh data melalui NBT.")}
            }
            chosen?.let{s->val rule=if(playerMode)PlayerNbt.countRule(current,s)else null
                val ench=remember(current,s){if(playerMode)PlayerNbt.editableEnchantments(current,s)else emptyList()}
                AlertDialog(onDismissRequest={chosen=null},title={Text(s.itemId)},text={Column(Modifier.verticalScroll(rememberScrollState())){PairLine("Slot","${s.group} #${s.index}");PairLine("Jumlah",s.count?.toString()?:"?");s.damage?.let{PairLine("Damage",it.toString())}
                    if(s.enchantments.isNotEmpty())PairLine("Enchant (ID · level)",s.enchantments.joinToString());if(rule!=null)Text(rule)else if(ench.isEmpty())Text("Hanya baca. Tidak ada perubahan yang tervalidasi untuk slot ini.")
                    ench.forEach{en->TextButton(onClick={chosen=null;input=EditInput(null,s,"Turunkan level Unbreaking (#17) menjadi 1–${en.level-1}.",en.level.toString(),en.index)}){Text("Turunkan Unbreaking · ${en.level}")}}}},
                    dismissButton={TextButton(onClick={chosen=null}){Text("Tutup")}},confirmButton={if(rule!=null)Button(onClick={chosen=null;input=EditInput(null,s,rule,s.count.toString())}){Text("Ubah jumlah")}})
            }
        }
    }
    preview?.let{change->
        AlertDialog(onDismissRequest={if(!saving)preview=null},title={Text("Simpan ke salinan?")},text={Column{Text(change.label,fontWeight=FontWeight.Bold);PairLine("Sebelum",change.before);PairLine("Sesudah",change.after);Text("World asli tidak ditulis. Urungkan edit dari ringkasan world.")}},
            dismissButton={TextButton(enabled=!saving,onClick={preview=null}){Text("Batal")}},confirmButton={Button(enabled=!saving,onClick={
                if(!saving){saving=true;scope.launch{try{
                    lib.edit(entry.id){stage->if(playerMode)PlayerRecords.applyInStage(stage,requireNotNull(rec),change)else NbtEdit.applyLevelInStage(stage,change)}
                    preview=null;note("Edit tersimpan pada salinan kerja.");updated()
                }catch(e:CancellationException){throw e}catch(e:Exception){note(safeProblem(e));preview=null}finally{saving=false}}}
            }){Text(if(saving)"Menyimpan…" else "Simpan")}})
    }
}


@Composable private fun EditFields(i:EditInput,back:()->Unit,submit:(String)->String?){
    var value by remember(i){mutableStateOf(i.old)}
    var error by remember(i){mutableStateOf("")}
    val options=when(i.node?.name){"Difficulty"->difficultyOptions;"GameType"->modeOptions;else->emptyList()}
    BackHandler(onBack=back)
    Column(Modifier.fillMaxSize()){
        TopLine(i.node?.name?:i.slot?.itemId?:"Edit",back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Panel{
                SectionLabel("PERUBAHAN PADA SALINAN")
                PairLine("Nilai sekarang",i.old)
                Text(i.hint)
                if(options.isNotEmpty())Column(Modifier.selectableGroup()){
                    options.forEachIndexed{index,label->
                        val chosen=value==index.toString()
                        Row(Modifier.fillMaxWidth().heightIn(min=48.dp)
                            .selectable(selected=chosen,role=Role.RadioButton,onClick={value=index.toString();error=""}),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                            RadioButton(chosen,onClick=null)
                            Text(label)
                        }
                    }
                } else OutlinedTextField(value,{value=it.take(120);error=""},modifier=Modifier.fillMaxWidth(),
                    label={Text("Nilai baru")},singleLine=true,
                    keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType=if(i.slot!=null)androidx.compose.ui.text.input.KeyboardType.Number else androidx.compose.ui.text.input.KeyboardType.Text))
                if(error.isNotEmpty())Text(error,color=MaterialTheme.colorScheme.error)
            }
            Button(enabled=value!=i.old,onClick={error=submit(value).orEmpty()}){Text("Pratinjau")}
        }
    }
}
