// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale

/** SAF selection is one-time: source access is read-only, never persisted or written. */
class WorldLibrary(context:Context) {
    private val app=context.applicationContext
    private val resolver=app.contentResolver
    private val core=WorldStore(File(app.noBackupFilesDir,"blockmc-worlds-v1"))

    companion object {
        // Independent composables and Activity recreation must serialize the same library.
        private val gate=Mutex()
    }
    private suspend fun <T> run(onProgress:(StorageProgress)->Unit={}, block:(JobCheck)->T):T = withContext(Dispatchers.IO) {
        gate.withLock {
            val owner=currentCoroutineContext(); owner.ensureActive()
            core.clean()
            val job=JobCheck({ owner.ensureActive() },onProgress)
            block(job).also { job.finish() }
        }
    }
    private fun content(uri:Uri) = need(uri.scheme=="content" && !uri.authority.isNullOrBlank(),"Pilih berkas lewat pemilih dokumen Android.")
    private fun fingerprint(uri:Uri):String =
        MessageDigest.getInstance("SHA-256").digest(uri.normalizeScheme().toString().toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    suspend fun list():List<WorldEntry> = run { core.list() }
    suspend fun setFavorite(id:String,value:Boolean)=run { core.update(id,"favorite",value.toString()) }
    suspend fun markOpened(id:String)=run { core.update(id,"opened",System.currentTimeMillis().toString()) }
    /** For short-lived readers only. Re-acquire after restore/edit. Prefer withWorkingDirectory. */
    suspend fun workingDirectory(id:String):File = run { core.work(id) }
    suspend fun <T> withWorkingDirectory(id:String,read:(File)->T):T = run { read(core.work(id)) }
    suspend fun importArchive(uri:Uri,onProgress:(StorageProgress)->Unit={}):WorldEntry = run(onProgress) { job ->
        content(uri)
        core.scratch { t ->
            val archive=File(t,"input")
            val input=resolver.openInputStream(uri) ?: throw WorldStorageException("File tidak dapat dibuka.")
            input.buffered().use { ins -> archive.outputStream().buffered().use { out ->
                core.io.copyStream(ins,out,core.io.limits.total,job,true,t)
            }}
            core.importWorld(fingerprint(uri),job) { dir -> core.io.unpack(archive,dir,job) }
        }
    }
    suspend fun importFolder(uri:Uri,onProgress:(StorageProgress)->Unit={}):WorldEntry = run(onProgress) { job ->
        content(uri); need(DocumentsContract.isTreeUri(uri),"Pilih satu folder world.")
        val first=DocumentsContract.getTreeDocumentId(uri)
        core.importWorld(fingerprint(uri),job) { dst -> copyFolder(uri,first,dst,job) }
    }
    private data class Child(val id:String,val name:String,val dir:Boolean,val length:Long?,val modified:Long?)
    private fun children(tree:Uri,id:String,limit:Int,job:JobCheck):List<Child> {
        val childUri=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id)
        val projection=arrayOf(Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_SIZE,Document.COLUMN_LAST_MODIFIED,Document.COLUMN_FLAGS)
        val cursor=resolver.query(childUri,projection,null,null,null) ?: throw WorldStorageException("Folder tidak dapat dibaca.")
        return cursor.use { c ->
            val items=ArrayList<Child>(); var textUnits=0L
            while(c.moveToNext()) {
                job.stop(); need(items.size<limit,"Terlalu banyak dokumen dalam world.")
                val docId=c.getString(0) ?: throw WorldStorageException("ID dokumen tidak tersedia.")
                val name=c.getString(1) ?: throw WorldStorageException("Nama dokumen tidak ada.")
                val flags=if(c.isNull(5)) 0 else c.getInt(5)
                need(flags and (Document.FLAG_VIRTUAL_DOCUMENT or Document.FLAG_PARTIAL)==0,"Dokumen virtual atau belum selesai tidak didukung.")
                need(docId.length in 1..4096,"ID dokumen tidak valid.")
                textUnits+=docId.length+name.length; need(textUnits<=4_000_000L,"Metadata folder terlalu besar.")
                items+=Child(docId,core.io.name(name),c.getString(2)==Document.MIME_TYPE_DIR,
                    if(c.isNull(3) || c.getLong(3)<0) null else c.getLong(3),if(c.isNull(4)) null else c.getLong(4))
            }
            if(c.extras?.getBoolean(DocumentsContract.EXTRA_LOADING,false)==true)
                throw WorldStorageException("Penyedia belum selesai memuat folder; coba lagi.")
            items
        }
    }
    private fun copyFolder(tree:Uri,sourceId:String,dst:File,job:JobCheck) {
        val files=core.io; val limits=files.limits; val seen=hashSetOf(sourceId)
        val observed=LinkedHashMap<String,List<Child>>()
        var fileCount=0; var total=0L; var metadataUnits=0L
        need(dst.mkdir(),"Gagal membuat area impor.")
        fun walk(id:String,dir:File,path:String) {
            val entries=children(tree,id,limits.count-fileCount,job); fileCount+=entries.size
            metadataUnits+=entries.sumOf { (it.id.length+it.name.length).toLong() }; need(metadataUnits<=4_000_000L,"Metadata world terlalu besar.")
            observed[id]=entries
            val normalized=HashSet<String>()
            for(c in entries) {
                job.stop(); val relative=if(path.isEmpty()) c.name else path+"/"+c.name; files.checkedRel(relative)
                need(seen.add(c.id) && normalized.add(java.text.Normalizer.normalize(c.name,java.text.Normalizer.Form.NFC).lowercase(Locale.ROOT)),
                    "Dokumen duplikat atau nama bertabrakan.")
                val out=File(dir,c.name)
                if(c.dir) { need(out.mkdir(),"Tidak dapat menyalin subfolder."); walk(c.id,out,relative) } else {
                    val cap=minOf(limits.entry,limits.total-total)
                    c.length?.let { need(it<=cap,"World terlalu besar."); files.capacity(dir,it) }
                    val input=resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree,c.id))
                        ?: throw WorldStorageException("Gagal membuka dokumen world.")
                    val row=input.buffered().use { ins -> out.outputStream().buffered().use { os ->
                        files.copyStream(ins,os,cap,job,true,dir)
                    }}
                    need(c.length==null || c.length==row.bytes,"File sumber berubah selama impor.")
                    total+=row.bytes; job.completed()
                }
            }
        }
        walk(sourceId,dst,"")
        // Reject a moving source (e.g. a still-open game), where the provider exposes changes.
        for((id,prior) in observed) {
            val now=children(tree,id,prior.size+1,job)
            need(now.size==prior.size && now.toSet()==prior.toSet(),"Folder sumber berubah. Tutup Minecraft lalu impor kembali.")
        }
    }
    suspend fun edit(id:String,change:(File)->Unit):WorldEntry = run { core.edit(id,it,change) }
    suspend fun undo(id:String):WorldEntry = run { core.undo(id,it) }
    suspend fun backup(id:String,onProgress:(StorageProgress)->Unit={})=run(onProgress) { core.backup(id,it) }
    suspend fun restore(id:String,onProgress:(StorageProgress)->Unit={}):WorldEntry=run(onProgress) { core.restore(id,it) }
    suspend fun restoreOriginal(id:String,onProgress:(StorageProgress)->Unit={}):WorldEntry=run(onProgress) { core.restore(id,it,true) }

    suspend fun exportWorld(id:String,destination:Uri,onProgress:(StorageProgress)->Unit={})=run(onProgress) { job ->
        content(destination)
        need(fingerprint(destination)!=core.source(id),"Pilih berkas baru, bukan sumber.")
        core.scratch { t ->
            val zip=File(t,"world.mcworld")
            val expected=core.prepareExport(id,zip,job)
            // Independently refuse existing non-empty content, even for a misbehaving picker.
            val empty=resolver.openInputStream(destination)?.use { it.read()==-1 } ?: false
            need(empty,"Tujuan harus berupa dokumen baru yang kosong.")
            val output=resolver.openOutputStream(destination,"wt") ?: throw WorldStorageException("Tujuan ekspor tidak dapat dibuka.")
            try {
                val sent=output.buffered().use { out -> zip.inputStream().buffered().use { input ->
                    core.io.copyStream(input,out,expected.bytes,job,true)
                }}
                need(sent==expected,"Data ekspor tidak cocok.")
                val received=resolver.openInputStream(destination)?.buffered()?.use { core.io.copyStream(it,null,expected.bytes,job,false) }
                need(received==expected,"Verifikasi berkas tujuan gagal.")
            } catch(e:Exception) {
                // The destination was verified empty. Do not delete picked documents.
                try { resolver.openOutputStream(destination,"wt")?.close() } catch(_:IOException) {} catch(_:SecurityException) {}
                throw e
            }
        }
    }
}
