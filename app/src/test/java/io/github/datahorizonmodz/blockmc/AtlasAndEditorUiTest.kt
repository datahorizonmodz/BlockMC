package io.github.datahorizonmodz.blockmc

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.github.datahorizonmodz.blockmc.storage.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN

/** One real saved chunk prepared by an independent LevelDB binary; not a game or a device test. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36],qualifiers="w393dp-h852dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AtlasAndEditorUiTest {
    @get:Rule val ui=createAndroidComposeRule<ComponentActivity>()
    private fun awaitText(text:String,partial:Boolean=false){
        ui.waitUntil(20_000){ui.onAllNodesWithText(text,substring=partial).fetchSemanticsNodes().isNotEmpty()}
    }
    @Test fun savedChunkAndPreviewedLevelEditUseTheWorkingCopy() {
        val ctx=ui.activity.applicationContext
        val library=WorldLibrary(ctx)
        val storage=WorldStore(File(ctx.noBackupFilesDir,"blockmc-worlds-v1"))
        val payload=ByteArrayOutputStream()
        fun str(s:String){val b=s.toByteArray();payload.write(b.size and 255);payload.write(b.size ushr 8);payload.write(b)}
        fun integer(s:String,n:Int){payload.write(3);str(s);payload.write(ByteBuffer.allocate(4).order(LITTLE_ENDIAN).putInt(n).array())}
        payload.write(10);str("");integer("StorageVersion",10);integer("Difficulty",1);payload.write(0)
        val nbt=ByteBuffer.allocate(8+payload.size()).order(LITTLE_ENDIAN).putInt(10).putInt(payload.size()).put(payload.toByteArray()).array()
        storage.clean()
        val e=storage.importWorld("test-only",JobCheck()){dir->
            val db=File(dir,"db");check(db.mkdirs())
            for(name in listOf("000004.log","000005.ldb","CURRENT","MANIFEST-000002")){
                checkNotNull(javaClass.getResourceAsStream("/engine/bedrock-mcpe/world/db/$name")).use{source->
                    File(db,name).outputStream().use{source.copyTo(it)}
                }
            }
            File(dir,"level.dat").writeBytes(nbt)
        }
        ui.setContent{var page by remember{mutableStateOf("map")};var rev by remember{mutableStateOf(0)}
            MaterialTheme { if(page=="map") MapPage(e.id,library,ctx.getSharedPreferences("atlas-ui-test",Context.MODE_PRIVATE)){page="nbt"}
                else EditorPage(e,library,rev,false,{}, {rev++},{}) }
        }
        awaitText("1/1 chunk",true)
        ui.onNodeWithText("Lapisan").performClick()
        awaitText("1 chunk terindeks",true)
        ui.onNodeWithText("Tutup").performClick()
        ui.onNodeWithText("Kembali").performClick()
        awaitText("Difficulty")
        ui.onNodeWithText("Difficulty").performClick()
        ui.onNodeWithText("Mudah (1)").assertIsSelected()
        ui.onNodeWithText("Pratinjau").assertIsNotEnabled()
        ui.onNodeWithText("Sulit (3)").performClick().assertIsSelected()
        ui.onNodeWithText("Pratinjau").performClick()
        ui.onNodeWithText("Simpan ke salinan?").assertExists()
        ui.onNodeWithText("Sebelum").assertIsDisplayed()
        ui.onNodeWithText("Sesudah").assertIsDisplayed()
        assertArrayEquals("Preview must not write before confirmation",nbt,runBlocking{library.withWorkingDirectory(e.id){readLevelBytes(it)}})
        ui.onNodeWithText("Simpan").performClick()
        ui.waitUntil(20_000){ runBlocking{library.list().any{it.id==e.id&&it.canUndo}} }
        val bytes=runBlocking{library.withWorkingDirectory(e.id){readLevelBytes(it)}}
        assertEquals(3,io.github.datahorizonmodz.blockmc.nbt.BedrockNbt.readLevel(bytes).root.number("Difficulty")?.toInt())
        runBlocking { library.undo(e.id) }
        assertArrayEquals(nbt,runBlocking{library.withWorkingDirectory(e.id){readLevelBytes(it)}})
    }
}
