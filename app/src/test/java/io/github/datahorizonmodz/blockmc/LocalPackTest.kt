package io.github.datahorizonmodz.blockmc

import android.graphics.Bitmap
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LocalPackTest{
    @get:Rule val tmp=TemporaryFolder()
    @Test fun resolvesTopAliasFromLocalManifestWithoutInventingOtherColors(){
        val world=tmp.newFolder("world");val root=File(world,"resource_packs/local")
        val textures=File(root,"textures/blocks");assertTrue(textures.mkdirs())
        val id="30b5e26d-e398-4387-a47d-a53d17a7ce15"
        File(root,"manifest.json").writeText("""{"format_version":2,"header":{"name":"Test offline","uuid":"$id","version":[1,0,0],"min_engine_version":[1,20,0]},"modules":[{"type":"resources","uuid":"8845ce85-5bcc-414a-b1bf-543b9e07c671","version":[1,0,0]}]}""")
        File(root,"blocks.json").writeText("""{"format_version":"1.1.0","stone":{"textures":{"up":"sky_top","side":"unknown"}},"test:glass":{"textures":"missing"},"test:complex":{"textures":"varied"}}""")
        File(root,"textures/terrain_texture.json").writeText("""{"texture_name":"atlas.terrain","resource_pack_name":"test","texture_data":{"sky_top":{"textures":"textures/blocks/top"},"varied":{"textures":["textures/blocks/top"]}}}""")
        val bitmap=Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xff428650.toInt());bitmap.setPixel(1,1,0) // transparent texel must not darken the average
        File(textures,"top.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) };bitmap.recycle()
        assertEquals(listOf(PackRef(id,"Test offline")),LocalPack.available(world))
        val p=LocalPack.colors(world,id){false}
        assertEquals(mapOf("minecraft:stone" to 0xff428650.toInt()),p.colors)
        assertEquals(2,p.skipped);assertFalse(p.limited)
    }
}
