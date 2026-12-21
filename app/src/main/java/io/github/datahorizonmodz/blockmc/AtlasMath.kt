// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc

import kotlin.math.*
internal fun blockToChunk(block:Int):Int=Math.floorDiv(block,16)
internal fun blockInChunk(block:Int):Int=Math.floorMod(block,16)
internal data class JumpPoint(val x:Int,val z:Int)
internal fun jumpPoint(x:String,z:String):JumpPoint? {
    val a=x.trim().toIntOrNull()?.takeIf{it in -30_000_000..30_000_000}?:return null
    val b=z.trim().toIntOrNull()?.takeIf{it in -30_000_000..30_000_000}?:return null
    return JumpPoint(a,b)
}
internal fun zoomAnchor(center:Double,finger:Float,middle:Float,pan:Float,prior:Float,next:Float):Double =
    (center+(finger-middle)/prior-(finger-middle+pan)/next).coerceIn(-30_000_000.0,30_000_000.0)
