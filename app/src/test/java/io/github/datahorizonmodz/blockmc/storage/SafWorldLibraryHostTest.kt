// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.storage

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Real Android ContentResolver and SAF URI construction against a synthetic provider.
 * This verifies the provider boundary, not a physical system picker or 26.71 game.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36])
class SafWorldLibraryHostTest {
    @get:Rule val temp=TemporaryFolder()
    private val authority="io.github.datahorizonmodz.blockmc.fixture"
    private class PickedProvider(private val docs:File) : ContentProvider() {
        var writes=0
        val childrenRead=mutableListOf<String>()
        override fun onCreate()=true
        private fun doc(id:String):File = when {
            id=="fixture" -> docs
            id.startsWith("fixture/") -> File(docs,id.substringAfter('/'))
            else -> throw IOException("Bad fixture ID")
        }
        override fun query(uri:Uri, projection:Array<out String>?, selection:String?,
                           selectionArgs:Array<out String>?, sortOrder:String?):Cursor {
            val id=DocumentsContract.getDocumentId(uri); childrenRead+=id
            val cols=projection ?: error("Expected projection")
            val cursor=MatrixCursor(cols)
            for(child in doc(id).listFiles().orEmpty()) {
                val childId=id+"/"+child.name
                cursor.addRow(cols.map { column ->
                    when(column) {
                        Document.COLUMN_DOCUMENT_ID -> childId
                        Document.COLUMN_DISPLAY_NAME -> child.name
                        Document.COLUMN_MIME_TYPE -> if(child.isDirectory) Document.MIME_TYPE_DIR else "application/octet-stream"
                        Document.COLUMN_SIZE -> if(child.isFile) child.length() else null
                        Document.COLUMN_LAST_MODIFIED -> child.lastModified()
                        Document.COLUMN_FLAGS -> 0
                        else -> null
                    }
                })
            }
            return cursor
        }
        override fun openFile(uri:Uri,mode:String):ParcelFileDescriptor {
            val file=doc(DocumentsContract.getDocumentId(uri))
            if('w' in mode) writes++
            return ParcelFileDescriptor.open(file,ParcelFileDescriptor.parseMode(mode))
        }
        override fun getType(uri:Uri)="application/octet-stream"
        override fun insert(uri:Uri,values:ContentValues?):Uri? = throw UnsupportedOperationException()
        override fun delete(uri:Uri,selection:String?,selectionArgs:Array<out String>?):Int = throw UnsupportedOperationException()
        override fun update(uri:Uri,values:ContentValues?,selection:String?,selectionArgs:Array<out String>?):Int = throw UnsupportedOperationException()
    }
    @Test fun pickedFolderThenArchiveAndVerifiedExportNeverWritesOriginal()= runBlocking {
        val app:Context=RuntimeEnvironment.getApplication()
        val remote=temp.newFolder(); val source=File(remote,"world").apply { mkdir() }
        File(source,"level.dat").writeBytes(ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putInt(10).putInt(4).put(byteArrayOf(10,0,0,0)).array())
        File(source,"levelname.txt").writeText("Fixture SAF")
        File(source,"db").mkdir()
        File(source,"db/CURRENT").writeText("MANIFEST-000002\n")
        File(source,"db/MANIFEST-000002").writeBytes(byteArrayOf(0,0,0,0,0,0,1))
        File(source,"db/000003.log").writeBytes(byteArrayOf(1,2,3))
        val out=File(remote,"save.mcworld").apply { createNewFile() }
        val provider=PickedProvider(remote)
        provider.attachInfo(app,ProviderInfo().apply { authority=this@SafWorldLibraryHostTest.authority; exported=false; grantUriPermissions=true })
        ShadowContentResolver.registerProviderInternal(authority,provider)
        val tree=DocumentsContract.buildTreeDocumentUri(authority,"fixture/world")
        val export=DocumentsContract.buildDocumentUri(authority,"fixture/save.mcworld")
        val baseline=WorldFiles().inventory(source,JobCheck())
        val library=WorldLibrary(app)
        val first=library.importFolder(tree)
        assertEquals("Fixture SAF",first.name); assertEquals(0,provider.writes)
        assertTrue(provider.childrenRead.containsAll(listOf("fixture/world","fixture/world/db")))
        library.exportWorld(first.id,export)
        assertTrue(out.length()>40); assertEquals(1,provider.writes)
        val second=library.importArchive(export)
        assertNotEquals(first.id,second.id); assertEquals(first.bytes,second.bytes)
        library.edit(second.id) { File(it,"levelname.txt").writeText("Staging only") }
        assertEquals("Staging only",library.list().first { it.id==second.id }.name)
        assertEquals("Fixture SAF",library.undo(second.id).name)
        val denied=try { library.exportWorld(second.id,export); false } catch(_:WorldStorageException){ true }
        assertTrue(denied); assertEquals(1,provider.writes)
        val alreadyFilled=try { library.exportWorld(first.id,export); false } catch(_:WorldStorageException){ true }
        assertTrue(alreadyFilled); assertEquals(1,provider.writes)
        assertEquals(baseline,WorldFiles().inventory(source,JobCheck()))
    }
}
