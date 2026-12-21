// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.storage

import java.io.*
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.Properties
import java.util.UUID

data class WorldEntry(
    val id:String, val name:String, val bytes:Long, val importedAt:Long, val lastOpened:Long,
    val favorite:Boolean, val thumbnail:File?, val hasBackup:Boolean, val canUndo:Boolean
)

/** Blocking private storage core; access through the one process-wide WorldLibrary IO mutex.
 * Only the atomically replaced state pointer names a committed, complete generation.
 */
internal class WorldStore(val root:File, val io:WorldFiles = WorldFiles()) {
    private val idPattern=Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    private fun newId()=UUID.randomUUID().toString()
    private fun id(value:String):String {
        need(idPattern.matches(value),"Identitas world tidak valid.")
        return value
    }
    private fun purge(f:File) {
        if (Files.isSymbolicLink(f.toPath())) { f.delete(); return }
        if (f.isDirectory) f.listFiles()?.forEach(::purge)
        f.delete()
    }
    fun clean() {
        need(root.mkdirs() || root.isDirectory,"Penyimpanan lokal tidak tersedia.")
        root.listFiles()?.forEach { world ->
            if(world.name.startsWith("stage-")) purge(world)
            else if(world.name.length==36 && world.isDirectory) {
                val state=try { state(world) } catch(_:IOException) { return@forEach }
                prune(world,state); File(world,"state.tmp").delete()
            }
        }
    }
    private fun stage()=File(root,"stage-"+newId()).also { need(it.mkdir(),"Gagal membuat area sementara.") }
    fun <T> scratch(block:(File)->T):T { val t=stage(); return try { block(t) } finally { purge(t) } }
    private fun state(world:File):Properties {
        val f=File(world,"state.properties")
        need(f.isFile && f.length() in 1L..16_384L,"Metadata world tidak dapat dibaca.")
        val p=Properties()
        try { f.inputStream().buffered().use(p::load) } catch(_:IllegalArgumentException) { throw WorldStorageException("Metadata world rusak.") }
        need(p.getProperty("schema")=="1","Versi koleksi tidak didukung.")
        for (k in listOf("base","work")) need(p.getProperty(k)?.let(idPattern::matches)==true,"Metadata generasi rusak.")
        for (k in listOf("backup","undo")) p.getProperty(k)?.let { id(it) }
        return p
    }
    private fun commit(world:File,p:Properties) {
        val temp=File(world,"state.tmp")
        FileOutputStream(temp).use { p.store(it,null); it.fd.sync() }
        Files.move(temp.toPath(),File(world,"state.properties").toPath(),ATOMIC_MOVE,REPLACE_EXISTING)
    }
    private fun prune(world:File,p:Properties) {
        val keep=listOf("base","work","backup","undo").mapNotNull(p::getProperty).toSet()
        File(world,"generations").listFiles()?.forEach { if(it.name !in keep) purge(it) }
    }
    private fun gen(world:File,g:String)=File(File(world,"generations"),id(g))
    private fun data(world:File,g:String)=File(gen(world,g),"world")
    private fun writeManifest(g:File,inventory:Inventory){
        FileOutputStream(File(g,"index")).use { stream ->
            val out=stream.bufferedWriter(UTF_8)
            for((path,row) in inventory.toSortedMap()) {
                out.append(row.digest).append('\t').append(row.bytes.toString()).append('\t').append(path).append('\n')
            }
            out.flush(); stream.fd.sync()
        }
    }
    private fun matches(g:File,inventory:Inventory):Boolean {
        val f=File(g,"index")
        if(!f.isFile || f.length()>42L*1024*1024) return false
        val it=inventory.toSortedMap().iterator()
        f.bufferedReader(UTF_8).use { reader ->
            while(true) { val line=reader.readLine() ?: break; if(!it.hasNext()) return false
                val (path,row)=it.next()
                if (line!=row.digest+"\t"+row.bytes+"\t"+path) return false
            }
        }
        return !it.hasNext()
    }
    private fun verifiedCopy(src:File,g:File,job:JobCheck,from:File?=null):Inventory {
        need(g.mkdir(),"Gagal membuat generasi world.")
        val dst=File(g,"world")
        val copied=io.inventory(src,job,dst)
        if(from!=null) need(matches(from,copied),"Salinan asal berubah. Batalkan untuk melindungi world.")
        io.validateWorld(dst)
        need(io.inventory(dst,job)==copied,"Pemeriksaan salinan gagal.")
        writeManifest(g,copied); return copied
    }
    private fun verify(world:File,g:String,job:JobCheck):Inventory {
        val dir=data(world,g); io.validateWorld(dir)
        val inventory=io.inventory(dir,job); need(matches(gen(world,g),inventory),"Integritas world tidak cocok.")
        return inventory
    }
    /** Source callback produces just the world root in a new private directory. */
    fun importWorld(sourceFingerprint:String, job:JobCheck, populate:(File)->Unit):WorldEntry {
        val workStage=stage()
        try {
            val worldId=newId(); val baseId=newId(); val workId=newId()
            need(File(workStage,"generations").mkdir(),"Gagal membuat koleksi.")
            val baseG=gen(workStage,baseId); need(baseG.mkdir(),"Gagal membuat baseline.")
            val baseDir=data(workStage,baseId)
            populate(baseDir)
            val accepted=if(File(baseDir,"level.dat").isFile) baseDir else {
                val only=baseDir.listFiles()?.singleOrNull()
                need(only!=null && only.isDirectory && File(only,"level.dat").isFile,"Pilih satu folder world dengan level.dat dan db.")
                val unpacked=File(baseG,"normalized")
                Files.move(only!!.toPath(),unpacked.toPath(),ATOMIC_MOVE)
                Files.delete(baseDir.toPath()); Files.move(unpacked.toPath(),baseDir.toPath(),ATOMIC_MOVE); baseDir
            }
            io.validateWorld(accepted)
            val original=io.inventory(accepted,job)
            writeManifest(baseG,original); io.capacity(workStage,original.byteCount())
            verifiedCopy(accepted,gen(workStage,workId),job,baseG)
            val p=Properties().apply {
                setProperty("schema","1"); setProperty("base",baseId); setProperty("work",workId)
                setProperty("imported",System.currentTimeMillis().toString()); setProperty("opened","0")
                setProperty("favorite","false"); setProperty("bytes",original.byteCount().toString())
                setProperty("source",sourceFingerprint)
            }
            job.stop(); commit(workStage,p)
            val world=File(root,worldId); Files.move(workStage.toPath(),world.toPath(),ATOMIC_MOVE)
            return describe(world,p)
        } finally { if(workStage.exists()) purge(workStage) }
    }
    private fun describe(world:File,p:Properties):WorldEntry {
        val d=data(world,p.getProperty("work")); val nameFile=File(d,"levelname.txt")
        val name = if(nameFile.isFile && nameFile.length() in 1L..4096L)
            nameFile.readText(UTF_8).filterNot(Char::isISOControl).trim().take(100).ifBlank { "World Bedrock" } else "World Bedrock"
        val thumb=listOf("world_icon.jpeg","world_icon.jpg","world_icon.png").asSequence().map { File(d,it) }
            .firstOrNull { it.isFile && it.length() in 1L..(4L*1024*1024) }
        fun num(k:String)=p.getProperty(k)?.toLongOrNull() ?: 0L
        return WorldEntry(world.name,name,num("bytes"),num("imported"),num("opened"),p.getProperty("favorite")=="true",thumb,
            p.containsKey("backup"),p.containsKey("undo"))
    }
    fun list():List<WorldEntry> = root.listFiles().orEmpty().filter { it.isDirectory && !it.name.startsWith("stage-") }
        .mapNotNull { world -> try { describe(world,state(world)) } catch(_:IOException) { null } }
        .sortedWith(compareByDescending<WorldEntry> { it.favorite }.thenByDescending { maxOf(it.lastOpened,it.importedAt) }.thenBy { it.id })
    private fun directory(worldId:String)=File(root,id(worldId))
    fun work(worldId:String):File { val w=directory(worldId); return data(w,state(w).getProperty("work")) }
    fun source(worldId:String):String? = state(directory(worldId)).getProperty("source")
    fun update(worldId:String,key:String,value:String) {
        require(key in setOf("opened","favorite"))
        val w=directory(worldId); val p=state(w); p.setProperty(key,value); commit(w,p)
    }
    fun backup(worldId:String,job:JobCheck) {
        val w=directory(worldId); val p=state(w); val old=p.getProperty("work"); val next=newId(); val g=gen(w,next)
        try {
            val n=p.getProperty("bytes")?.toLongOrNull() ?: 0L
            io.capacity(w,n); verifiedCopy(data(w,old),g,job,gen(w,old))
            job.stop(); p.setProperty("backup",next); commit(w,p)
        } catch(e:Exception) { purge(g); throw e }
        prune(w,p)
    }
    fun restore(worldId:String,job:JobCheck,fromBase:Boolean=false):WorldEntry {
        val w=directory(worldId); val p=state(w)
        val target=if(fromBase) p.getProperty("base") else p.getProperty("backup") ?: p.getProperty("base")
        return replace(w,p,target,job,null)
    }
    fun edit(worldId:String,job:JobCheck,change:(File)->Unit):WorldEntry {
        val w=directory(worldId); val p=state(w); return replace(w,p,p.getProperty("work"),job,change)
    }
    private fun replace(w:File,p:Properties,source:String,job:JobCheck,change:((File)->Unit)?):WorldEntry {
        val old=p.getProperty("work"); val next=newId(); val g=gen(w,next)
        try {
            val copied=verifiedCopy(data(w,source),g,job,gen(w,source)); val d=data(w,next)
            if(change!=null) {
                val permit=File(g,"EDITING"); need(permit.createNewFile(),"Izin staging tidak tersedia.")
                try { change(d) } finally { Files.deleteIfExists(permit.toPath()) }
            }
            io.validateWorld(d); val edited=if(change==null) copied else io.inventory(d,job)
            if(change!=null) writeManifest(g,edited)
            job.stop(); p.setProperty("work",next); p.setProperty("undo",old); p.setProperty("bytes",edited.byteCount().toString()); commit(w,p)
        } catch(e:Exception) { purge(g); throw e }
        prune(w,p); return describe(w,p)
    }
    fun undo(worldId:String,job:JobCheck):WorldEntry {
        val w=directory(worldId); val p=state(w)
        val prior=p.getProperty("undo") ?: throw WorldStorageException("Tidak ada perubahan yang dapat diurungkan.")
        val rows=verify(w,prior,job); job.stop(); p.setProperty("work",prior); p.remove("undo"); p.setProperty("bytes",rows.byteCount().toString())
        commit(w,p); prune(w,p); return describe(w,p)
    }
    fun prepareExport(worldId:String,zip:File,job:JobCheck):DigestEntry {
        val w=directory(worldId); val p=state(w)
        verify(w,p.getProperty("work"),job)
        return io.archive(data(w,p.getProperty("work")),zip,job)
    }
}
