// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.storage

import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class WorldStorageException(message: String) : IOException(message)
internal fun need(ok: Boolean, message: String) { if (!ok) throw WorldStorageException(message) }

data class StorageProgress(val files: Int, val bytes: Long)
internal data class Limits(
    val total: Long = 2L * 1024 * 1024 * 1024,
    val entry: Long = 512L * 1024 * 1024,
    val count: Int = 32_000,
    val reserve: Long = 32L * 1024 * 1024,
    val ratio: Long = 300
)
internal data class DigestEntry(val bytes: Long, val digest: String)
internal typealias Inventory = Map<String, DigestEntry>
internal fun Inventory.byteCount() = values.sumOf { it.bytes }
internal class JobCheck(
    val stop: () -> Unit = {},
    private val progress: (StorageProgress) -> Unit = {}
) {
    private var tick = 0L
    private var files = 0
    private var bytes = 0L
    fun copied(n: Int) { stop(); bytes += n; report(false) }
    fun completed() { files++; report(false) }
    fun finish() = report(true)
    private fun report(force: Boolean) {
        val now = System.nanoTime()
        if (force || now - tick > 160_000_000L) { tick = now; progress(StorageProgress(files, bytes)) }
    }
}
internal class WorldFiles(val limits: Limits = Limits(), private val space: (File) -> Long = File::getUsableSpace) {
    private val hex = "0123456789abcdef"
    private fun hex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (b in bytes) { val n = b.toInt() and 255; append(hex[n ushr 4]); append(hex[n and 15]) }
    }
    fun capacity(root: File, bytes: Long) {
        need(bytes >= 0 && space(root) - limits.reserve >= bytes, "Ruang penyimpanan tidak mencukupi.")
    }
    fun name(value: String): String {
        need(value.isNotEmpty() && value != "." && value != ".." && value.toByteArray(UTF_8).size <= 240 &&
            value.none { it < ' ' || it == '\u007f' || it in "/\\:" }, "Nama file world tidak didukung.")
        return value
    }
    private fun parts(rel: String): List<String> {
        val p = rel.split('/')
        need(p.size <= 40 && rel.toByteArray(UTF_8).size <= 1000, "Struktur folder terlalu dalam.")
        p.forEach(::name); return p
    }
    internal fun checkedRel(rel: String) = parts(rel).joinToString("/")
    private fun fold(rel: String) = Normalizer.normalize(rel, Normalizer.Form.NFC).lowercase(Locale.ROOT)
    fun copyStream(input: InputStream, out: OutputStream?, max: Long, job: JobCheck, report: Boolean,
                   spaceRoot: File? = null, crc: CRC32? = null): DigestEntry {
        val buf = ByteArray(64 * 1024); val digest = MessageDigest.getInstance("SHA-256")
        var n = 0L; var nextSpaceCheck = 0L
        while (true) {
            job.stop()
            val got = input.read(buf); if (got < 0) break
            need(got > 0 && n <= max - got, "Ukuran data melebihi batas.")
            if (spaceRoot != null && n >= nextSpaceCheck) { capacity(spaceRoot, got.toLong()); nextSpaceCheck = n + 1024 * 1024 }
            out?.write(buf, 0, got); digest.update(buf, 0, got); crc?.update(buf, 0, got); n += got
            if (report) job.copied(got)
        }
        return DigestEntry(n, hex(digest.digest()))
    }
    fun entries(root: File, job: JobCheck, visit: (File, String, Boolean) -> Unit) {
        need(Files.isDirectory(root.toPath(), NOFOLLOW_LINKS), "Folder world tidak valid.")
        var count = 0
        fun walk(dir: File, path: String) {
            job.stop()
            // DirectoryStream avoids allocating an array before enforcing the entry budget.
            Files.newDirectoryStream(dir.toPath()).use { stream ->
                for (f in stream) {
                    job.stop(); need(++count <= limits.count, "Terlalu banyak file.")
                    val file = f.toFile(); val rel = checkedRel(if (path.isEmpty()) file.name else path + "/" + file.name)
                    val isDir = Files.isDirectory(f, NOFOLLOW_LINKS)
                    need(isDir || Files.isRegularFile(f, NOFOLLOW_LINKS), "Tautan dan file khusus tidak didukung.")
                    visit(file,rel,isDir); if (isDir) walk(file,rel)
                }
            }
        }
        walk(root,"")
    }
    fun inventory(root: File, job: JobCheck, duplicate: File? = null): Inventory {
        val map = sortedMapOf<String,DigestEntry>(); val seen = HashSet<String>(); var total = 0L
        if (duplicate != null) need(duplicate.mkdir(), "Gagal membuat salinan world.")
        entries(root,job) { src, rel, dir ->
            need(seen.add(fold(rel)), "Nama file bertabrakan.")
            val target = duplicate?.let { File(it, rel) }
            if (dir) {
                if (target != null) need(target.mkdir(), "Gagal membuat direktori.")
                map["$rel/"] = DigestEntry(0,"dir")
            } else {
                val len = src.length(); need(len in 0..limits.entry && len <= limits.total - total, "World terlalu besar.")
                if (target != null) capacity(duplicate!!, len)
                val row = src.inputStream().buffered().use { input ->
                    if (target == null) copyStream(input,null,len,job,false) else target.outputStream().buffered().use { copyStream(input,it,len,job,true) }
                }
                need(row.bytes == len, "File berubah saat disalin."); map[rel] = row; total += row.bytes
                if (target != null) job.completed()
            }
        }
        return map
    }
    fun validateWorld(root: File) {
        val level = File(root,"level.dat")
        need(level.isFile && level.length() in 12L..(32L*1024*1024), "level.dat Bedrock tidak valid.")
        val header = ByteArray(9); DataInputStream(level.inputStream()).use { it.readFully(header) }
        val v = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        need(v.int > 0 && v.int.toLong() == level.length()-8 && v.get().toInt() == 10, "Header atau ukuran level.dat tidak cocok.")
        val db = File(root,"db"); val current = File(db,"CURRENT")
        need(db.isDirectory && current.isFile && current.length() in 1L..80L, "db/CURRENT tidak tersedia.")
        val manifest = current.readText(UTF_8).trimEnd('\r','\n')
        need(Regex("MANIFEST-[0-9]{1,18}").matches(manifest), "Penunjuk manifest LevelDB tidak dikenali.")
        val mf = File(db,manifest)
        need(mf.isFile && mf.length() >= 7, "Manifest LevelDB tidak tersedia.")
    }
    private fun checkCentral(file: File, job: JobCheck) {
        // java.util.zip does not expose Unix file type. Preflight bounded central directory
        // before inflating anything. This preview declines split archives, encryption and ZIP64.
        RandomAccessFile(file,"r").use { r ->
            fun u16(): Int { val a = r.readUnsignedByte(); return a or (r.readUnsignedByte() shl 8) }
            fun u32() = u16().toLong() or (u16().toLong() shl 16)
            val length = r.length(); need(length in 22..limits.total, "ZIP kosong atau terlalu besar.")
            val tail = ByteArray(minOf(length,65557L).toInt()); r.seek(length-tail.size); r.readFully(tail)
            fun at(i:Int) = tail[i].toInt() and 255
            val eoc = (tail.size-22 downTo 0).firstOrNull { i ->
                at(i)==0x50 && at(i+1)==0x4b && at(i+2)==5 && at(i+3)==6 &&
                    i+22+at(i+20)+(at(i+21) shl 8)==tail.size
            } ?: throw WorldStorageException("Direktori ZIP tidak terbaca.")
            val end = length-tail.size+eoc; r.seek(end+4)
            need(u16()==0 && u16()==0, "ZIP multi-volume tidak didukung.")
            val perDisk = u16(); val count = u16(); val size=u32(); val start=u32()
            need(count in 1..minOf(limits.count,65534) && perDisk==count && size<=16L*1024*1024 && start+size==end, "Format atau jumlah entri ZIP tidak didukung.")
            r.seek(start)
            repeat(count) {
                job.stop()
                val pos=r.filePointer; need(pos+46<=end && u32()==0x02014b50L,"Direktori ZIP rusak.")
                val host=u16() ushr 8; u16(); val flags=u16(); val method=u16()
                need(flags and 0x2041==0 && method in listOf(0,8),"ZIP terenkripsi atau kompresi tidak didukung.")
                r.seek(pos+28); val names=u16(); val extras=u16(); val comment=u16(); val disk=u16(); u16(); val attrs=u32(); val local=u32()
                val mode=((attrs ushr 16).toInt() and 0xf000)
                need(disk==0 && local<start && attrs and 0x400L==0L && (host !in listOf(3,19) || mode in listOf(0,0x4000,0x8000)), "Tautan atau file khusus ZIP ditolak.")
                need(names in 1..1001 && pos+46+names+extras+comment<=end,"Nama atau header ZIP tidak valid.")
                r.seek(pos+46+names+extras+comment)
            }
            need(r.filePointer==end,"Struktur ZIP tidak cocok.")
        }
    }
    private fun zipInventory(file: File, dest: File?, job: JobCheck): Inventory {
        checkCentral(file,job)
        val map=sortedMapOf<String,DigestEntry>(); val normalized=HashMap<String,String>()
        val explicit=HashSet<String>(); var total=0L
        fun declare(rel:String,dir:Boolean,actual:Boolean) {
            val k=fold(rel); val typed=rel+(if(dir) "/" else "")
            val old=normalized.put(k,typed)
            need(old==null || old==typed && dir,"Path ZIP bertabrakan.")
            need(normalized.size<=limits.count,"Terlalu banyak direktori.")
            if(actual) need(explicit.add(k),"Duplikat entri ZIP.")
            if(dir) map[typed]=DigestEntry(0,"dir")
        }
        ZipFile(file).use { zip ->
            val entries=zip.entries()
            while(entries.hasMoreElements()) {
                job.stop(); val e=entries.nextElement(); val p=parts(e.name.removeSuffix("/")); val rel=p.joinToString("/")
                for(i in 1 until p.size) declare(p.take(i).joinToString("/"),true,false)
                declare(rel,e.isDirectory,true)
                val target=dest?.let { File(it,rel) }
                if(e.isDirectory) { need(e.size==0L,"Direktori ZIP memuat data."); if(target!=null) need(target.mkdirs() || target.isDirectory,"Gagal membuat direktori."); continue }
                val n=e.size; val compressed=e.compressedSize
                need(n in 0..limits.entry && n<=limits.total-total && compressed>=0 && n<=maxOf(1024L*1024,compressed*limits.ratio),"Ukuran atau rasio kompresi tidak didukung.")
                if(target!=null) { capacity(dest,n); target.parentFile!!.mkdirs() }
                val crc=CRC32()
                val row=zip.getInputStream(e).buffered().use { input ->
                    if(target==null) copyStream(input,null,n,job,false,crc=crc) else target.outputStream().buffered().use { copyStream(input,it,n,job,true,crc=crc) }
                }
                need(row.bytes==n && crc.value==e.crc,"Integritas file ZIP tidak cocok.")
                total+=n; map[rel]=row; if(target!=null) job.completed()
            }
        }
        return map
    }
    fun unpack(file:File,dest:File,job:JobCheck): Inventory {
        need(dest.mkdir(),"Gagal membuat area impor.")
        return zipInventory(file,dest,job)
    }
    fun archive(src:File, dest:File, job:JobCheck): DigestEntry {
        validateWorld(src); val expected=inventory(src,job)
        capacity(dest.parentFile!!,expected.byteCount()+expected.size*128L+4096)
        ZipOutputStream(dest.outputStream().buffered()).use { zip ->
            zip.setLevel(1)
            for((rel,value) in expected) {
                job.stop(); zip.putNextEntry(ZipEntry(rel))
                if(value.digest!="dir") {
                    val written=File(src,rel).inputStream().buffered().use { copyStream(it,zip,value.bytes,job,true,dest.parentFile) }
                    need(written==value,"World berubah saat diekspor."); job.completed()
                }
                zip.closeEntry()
            }
        }
        need(zipInventory(dest,null,job)==expected,"Verifikasi ulang arsip gagal.")
        return dest.inputStream().buffered().use { copyStream(it,null,limits.total,job,false) }
    }
}
