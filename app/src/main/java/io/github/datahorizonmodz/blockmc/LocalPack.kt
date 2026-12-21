// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc

import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

internal data class PackRef(val uuid:String,val label:String)
internal data class PackPalette(val colors:Map<String,Int>,val skipped:Int,val limited:Boolean)

/**
 * Optional top-face *color* from a user-selected resource pack in the imported world's private copy.
 * Not a general pack interpreter: no scripts, attachables, online references, PBR, TGA, UV/variant
 * rules or animated textures. Only explicit, unambiguous blocks.json -> atlas -> local PNG mappings.
 */
internal object LocalPack {
    private val namespaced=Regex("[a-z0-9_.-]{1,64}:[a-z0-9_./-]{1,100}")
    private val texturePath=Regex("textures/(?:[A-Za-z0-9_-]+/){1,7}[A-Za-z0-9_.-]{1,100}")
    private val uuid=Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    private const val MAX_IMAGES=192
    private fun json(f:File,max:Int):JSONObject {
        if(!f.isFile||f.length() !in 1L..max.toLong())throw IOException("Ukuran metadata paket tidak didukung.")
        val text=f.readText(Charsets.UTF_8);var depth=0;var quoted=false;var escape=false
        for(ch in text){if(quoted){if(escape)escape=false else if(ch=='\\')escape=true else if(ch=='"')quoted=false}
            else if(ch=='"')quoted=true else if(ch=='{' || ch=='['){if(++depth>48)throw IOException("Metadata paket terlalu dalam.")}
            else if(ch=='}'||ch==']'){if(--depth<0)throw IOException("Metadata paket tidak valid.")}
            else if(ch=='/' || ch.code==39)throw IOException("Paket memerlukan JSON tanpa komentar.")}
        if(depth!=0||quoted)throw IOException("Metadata paket tidak lengkap.")
        return JSONObject(text)
    }
    private fun realFile(root:File,name:String):File?{
        val f=File(root,name)
        return f.takeIf{it.isFile && it.canonicalFile.toPath().startsWith(root.canonicalFile.toPath())}
    }
    private fun catalogs(world:File):List<Pair<PackRef,File>>{
        val dir=File(world,"resource_packs")
        if(!dir.isDirectory || !dir.canonicalFile.toPath().startsWith(world.canonicalFile.toPath()))return emptyList()
        val packs=mutableListOf<Pair<PackRef,File>>()
        java.nio.file.Files.newDirectoryStream(dir.toPath()).use{entries->
            var checked=0
            for(p in entries){if(++checked>64)break
                val root=p.toFile()
                if(!root.isDirectory|| !root.canonicalFile.toPath().startsWith(dir.canonicalFile.toPath()))continue
                try{
                    val m=json(realFile(root,"manifest.json")?:continue,64*1024)
                    val modules=m.optJSONArray("modules")?:continue
                    if((0 until minOf(modules.length(),32)).none{modules.optJSONObject(it)?.optString("type")=="resources"})continue
                    val h=m.optJSONObject("header")?:continue
                    val id=h.optString("uuid").lowercase(Locale.ROOT);if(!uuid.matches(id))continue
                    if(realFile(root,"blocks.json")==null || realFile(root,"textures/terrain_texture.json")==null)continue
                    val name=h.optString("name").take(80).filterNot{it.isISOControl()}.ifBlank{"Paket lokal"}
                    packs+=PackRef(id,name) to root
                }catch(_:org.json.JSONException){}catch(_:IOException){}
            }
        }
        return packs.groupBy{it.first.uuid}.values.mapNotNull{it.singleOrNull()}.sortedBy{it.first.label}
    }
    fun available(world:File)=catalogs(world).map{it.first}
    fun colors(world:File,id:String,cancelled:()->Boolean):PackPalette {
        val dir=catalogs(world).singleOrNull{it.first.uuid==id}?.second?:throw IOException("Paket tidak ditemukan.")
        val blocks=json(realFile(dir,"blocks.json")?:throw IOException(),1024*1024)
        val terrain=json(realFile(dir,"textures/terrain_texture.json")?:throw IOException(),1024*1024)
        val atlas=terrain.optJSONObject("texture_data")?:throw IOException("Atlas tekstur tidak tersedia.")
        val imageCache=mutableMapOf<String,Int?>()
        val out=linkedMapOf<String,Int>();var skipped=0;var limited=false;var bytes=0L
        val keys=blocks.keys()
        while(keys.hasNext()){
            if(cancelled())throw CancellationException()
            val key=keys.next();if(key=="format_version")continue
            if(out.size+skipped>=1024){limited=true;break}
            val name=if(':' in key)key else "minecraft:$key";if(!namespaced.matches(name)){skipped++;continue}
            val field=blocks.optJSONObject(key)?.opt("textures")
            val alias=when(field){is String->field;is JSONObject->(field.opt("up") ?: field.opt("all")) as? String;else->null}
            if(alias==null){skipped++;continue}
            val relative=atlas.optJSONObject(alias)?.opt("textures") as? String
            if(relative==null||!texturePath.matches(relative)){skipped++;continue}
            if(!imageCache.containsKey(relative)){
                if(imageCache.size>=MAX_IMAGES){limited=true;skipped++;continue}
                val image=realFile(dir,if(relative.endsWith(".png"))relative else "$relative.png")
                if(image!=null && image.length() in 1..1_048_576L && bytes+image.length()<=16L*1024*1024){
                    bytes+=image.length();imageCache[relative]=sample(image)
                }else{if(bytes>=15L*1024*1024)limited=true;imageCache[relative]=null}
            }
            imageCache[relative]?.let{out[name]=it}?:run{skipped++}
        }
        return PackPalette(out,skipped,limited)
    }
    private fun sample(f:File):Int?{
        val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeFile(f.path,opts)
        if(opts.outMimeType!="image/png"||opts.outWidth !in 1..2048||opts.outWidth!=opts.outHeight)return null
        var scale=1;while(opts.outWidth/scale>32)scale*=2
        val img=BitmapFactory.decodeFile(f.path,BitmapFactory.Options().apply{inSampleSize=scale})?:return null
        try{
            val colors=IntArray(img.width*img.height);img.getPixels(colors,0,img.width,0,0,img.width,img.height)
            var alpha=0L;var red=0L;var green=0L;var blue=0L
            for(c in colors){val a=(c ushr 24).toLong();alpha+=a;red+=((c ushr 16)and 255)*a;green+=((c ushr 8)and 255)*a;blue+=(c and 255)*a}
            if(alpha==0L)return null
            return 0xff000000.toInt() or ((red/alpha).toInt() shl 16) or ((green/alpha).toInt() shl 8) or (blue/alpha).toInt()
        }finally{img.recycle()}
    }
}
