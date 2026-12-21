// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.github.datahorizonmodz.blockmc.storage.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Opt-in host screenshot, ONLY the known MIT sample from microsoft/minecraft-samples.
 * Never pass files from a user. Screenshot is build output, not a shipped texture or world.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36],qualifiers="w393dp-h852dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ParkourMapCaptureTest {
    @get:Rule val ui=createAndroidComposeRule<ComponentActivity>()
    @Test fun recordsAndroidHostAtlasWithVerifiedLegacySample() {
        val path=System.getenv("BLOCKMC_QA_PARKOUR")
        assumeTrue("Public legacy sample not supplied",!path.isNullOrBlank())
        val sample=File(checkNotNull(path))
        val tree=java.security.MessageDigest.getInstance("SHA-256")
        sample.walkTopDown().filter{it.isFile}.sortedBy{it.relativeTo(sample).invariantSeparatorsPath}.forEach{f->
            tree.update(f.relativeTo(sample).invariantSeparatorsPath.toByteArray());tree.update(0.toByte())
            tree.update(java.security.MessageDigest.getInstance("SHA-256").digest(f.readBytes()))
        }
        check(tree.digest().joinToString(""){"%02x".format(it)}=="6b6ee9985a07dc19a61630e17cf445dc70aaf4966c42c2dbde8e424998584930"){"Capture only accepts the unmodified official MIT Parkour sample"}
        val ctx=ui.activity.applicationContext
        val storage=WorldStore(File(ctx.noBackupFilesDir,"blockmc-worlds-v1"))
        storage.clean()
        val e=storage.importWorld("public-mit-parkour",JobCheck()){work->check(sample.copyRecursively(work,overwrite=false))}
        val library=WorldLibrary(ctx)
        ui.setContent {
            MaterialTheme(colorScheme=forestDark) {
                Scaffold(Modifier.fillMaxSize(),containerColor=MaterialTheme.colorScheme.background,contentWindowInsets=WindowInsets.safeDrawing){pad->
                    Box(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad)){
                        MapPage(e.id,library,ctx.getSharedPreferences("capture-only",Context.MODE_PRIVATE)){}
                    }
                }
            }
        }
        // Wait for indexed, decoded data rather than capturing a placeholder or a hand-drawn facsimile.
        ui.waitUntil(45_000){
            ui.onAllNodes(hasText("chunk pada jendela",substring=true))
                .fetchSemanticsNodes().any{node->
                    node.config[androidx.compose.ui.semantics.SemanticsProperties.Text].any hit@{raw->
                        val counts=Regex("""^(\d+)/(\d+) chunk""").find(raw.text)?:return@hit false
                        counts.groupValues[1].toInt()>0 && counts.groupValues[1]==counts.groupValues[2]
                    }
                }
        }
        ui.onNodeWithText("Lapisan").performClick()
        ui.onNodeWithText("92 chunk terindeks",substring=true).assertExists()
        ui.onNodeWithText("Tutup").performClick()
        fun hasTerrain(b:android.graphics.Bitmap):Boolean{
            if(b.width<320||b.height<480)return false
            var real=0
            for(y in 0 until b.height step 5)for(x in 0 until b.width step 5){
                val rgb=b.getPixel(x,y) and 0xffffff
                // Verified from the pinned sample in the independently checked Kotlin atlas.
                if(rgb==0x719a6c||rgb==0xa59daf||rgb==0x8b9093)real++
            }
            return real>=30
        }
        val drawn=ui.runOnIdle{
            val view=ui.activity.window.decorView
            android.graphics.Bitmap.createBitmap(view.width,view.height,android.graphics.Bitmap.Config.ARGB_8888).also{
                view.draw(android.graphics.Canvas(it))
            }
        }
        val bitmap=if(hasTerrain(drawn))drawn else ui.onRoot().captureToImage().asAndroidBitmap()
        assertTrue("Captured host view must contain actual fixture terrain, not only app chrome",hasTerrain(bitmap))
        val f=File("build/reports/blockmc/parkour-api36.png")
        f.parentFile.mkdirs();f.outputStream().use{assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))}
        assertTrue(f.length()>2000)
    }
}
