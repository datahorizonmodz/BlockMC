// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.storage

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CancellationException
import java.util.zip.ZipFile

/** Synthetic container/metadata envelope: storage semantics only; not a real-game compatibility fixture. */
class WorldStoreTest {
    @get:Rule val temp=TemporaryFolder()
    private val check=JobCheck()
    private fun fixture(root:File) {
        root.mkdir(); File(root,"db").mkdir()
        File(root,"level.dat").writeBytes(ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putInt(10).putInt(4).put(byteArrayOf(10,0,0,0)).array())
        File(root,"levelname.txt").writeText("Batas utara")
        File(root,"db/CURRENT").writeText("MANIFEST-000001\n")
        File(root,"db/MANIFEST-000001").writeBytes(byteArrayOf(3,3,3,3,0,0,1))
        File(root,"db/000003.log").writeBytes(byteArrayOf(2,7,9))
        File(root,"resource_packs/empty").mkdirs()
        File(root,"resource_packs/unknown.bin").writeBytes(byteArrayOf(0,-1,0,22,88))
    }
    private fun store(io:WorldFiles=WorldFiles()):WorldStore=WorldStore(temp.newFolder(),io).also { it.clean() }
    private fun imported(s:WorldStore):WorldEntry=s.importWorld("synthetic",check,::fixture)
    @Test fun importArchiveExportReimportAndOriginalPreservation(){
        val s=store(); val source=temp.newFolder(); fixture(source)
        val original=s.io.inventory(source,check)
        val input=File(temp.root,"input.mcworld"); val originalZip=s.io.archive(source,input,check)
        val first=s.importWorld("uri-digest",check){ s.io.unpack(input,it,check) }
        assertEquals("Batas utara",first.name); assertEquals(original.byteCount(),first.bytes)
        val out=File(temp.root,"separate.mcworld"); s.prepareExport(first.id,out,check)
        ZipFile(out).use { assertNotNull(it.getEntry("level.dat")); assertNotNull(it.getEntry("db/CURRENT")); assertNotNull(it.getEntry("resource_packs/empty/")) }
        val second=s.importWorld("other",check){s.io.unpack(out,it,check)}
        assertNotEquals(first.id,second.id); assertEquals(original,s.io.inventory(s.work(second.id),check))
        assertEquals(original,s.io.inventory(source,check))
        input.inputStream().use { assertEquals(originalZip,s.io.copyStream(it,null,input.length(),check,false)) }
    }
    @Test fun snapshotRollbackBackupRestoreAndRestart(){
        val s=store(); val first=imported(s)
        s.update(first.id,"favorite","true"); s.update(first.id,"opened","17")
        s.backup(first.id,check)
        val mod=s.edit(first.id,check) {
            assertTrue(File(it.parentFile,"EDITING").exists())
            File(it,"levelname.txt").writeText("Sky")
        }
        assertTrue(mod.canUndo); assertTrue(mod.hasBackup); assertTrue(mod.favorite); assertEquals(17L,mod.lastOpened)
        assertFalse(File(s.work(first.id).parentFile,"EDITING").exists())
        assertArrayEquals(byteArrayOf(0,-1,0,22,88),File(s.work(first.id),"resource_packs/unknown.bin").readBytes())
        val reopen=WorldStore(s.root).also { it.clean() }
        assertEquals("Sky",reopen.list().single().name)
        assertEquals("Batas utara",reopen.undo(first.id,check).name)
        s.edit(first.id,check){File(it,"levelname.txt").writeText("Update")}
        assertEquals("Batas utara",s.restore(first.id,check).name)
        assertEquals("Update",s.undo(first.id,check).name)
        assertEquals("Batas utara",s.restore(first.id,check,true).name)
    }
    @Test fun failedOrCancelledEditNeverBecomesVisibleAndReclaimsStaging(){
        val s=store(); val a=imported(s); val index=s.io.inventory(s.work(a.id),check)
        assertThrows(IOException::class.java){s.edit(a.id,check){File(it,"db/CURRENT").delete(); throw IOException("synthetic failure")}}
        assertThrows(CancellationException::class.java){s.edit(a.id,JobCheck({throw CancellationException()})){} }
        val interrupted=File(s.root,"stage-interrupted"); interrupted.mkdir()
        val orphan=File(File(s.root,a.id),"generations/unpublished"); orphan.mkdirs()
        s.clean(); assertFalse(interrupted.exists()); assertFalse(orphan.exists())
        assertEquals(index,s.io.inventory(s.work(a.id),check)); assertFalse(s.list().single().canUndo)
    }
    @Test fun invalidEditAndDamagedCurrentAreNotExported(){
        val s=store(); val a=imported(s)
        assertThrows(IOException::class.java){s.edit(a.id,check){File(it,"level.dat").writeBytes(byteArrayOf(0))}}
        File(s.work(a.id),"db/000003.log").appendBytes(byteArrayOf(1))
        assertThrows(IOException::class.java){s.prepareExport(a.id,File(temp.root,"bad.mcworld"),check)}
        assertEquals("Batas utara",s.restore(a.id,check,true).name)
    }
    @Test fun invalidContainersCountsAndQuotaDoNotPublish(){
        val s=store(); val garbage=temp.newFile(); garbage.writeText("Not an archive")
        assertThrows(IOException::class.java){s.importWorld("fixture",check){s.io.unpack(garbage,it,check)}}
        assertThrows(IOException::class.java){s.importWorld("fixture",check){it.mkdir(); File(it,"levelname.txt").writeText("Not a world")}}
        assertTrue(s.list().isEmpty())
        val low=store(WorldFiles(Limits()){0}); assertThrows(IOException::class.java){imported(low)}; assertTrue(low.list().isEmpty())
        val small=store(WorldFiles(Limits(count=2))); assertThrows(IOException::class.java){imported(small)}; assertTrue(small.list().isEmpty())
    }
    @Test fun consistentRootNormalizationAndRefusesAmbiguity(){
        val s=store()
        val a=s.importWorld("fixture",check){root->root.mkdir();fixture(File(root,"Wrapped"))}
        assertEquals("Batas utara",a.name)
        assertThrows(IOException::class.java){s.importWorld("fixture",check){r->r.mkdir();fixture(File(r,"One"));fixture(File(r,"Two"))}}
        assertEquals(1,s.list().size)
    }
    @Test fun pathNameRulesAreStrictAndUnknownFilesRoundtrip(){
        val files=WorldFiles()
        for (n in listOf("",".","..","a/b","C:","a\\b","a\tb")) assertThrows(IOException::class.java){files.name(n)}
        assertEquals("packs/資料.txt",files.checkedRel("packs/資料.txt"))
    }
}
