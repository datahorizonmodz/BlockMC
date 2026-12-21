// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.nbt

/**
 * Slots are read from the actual player lists; no fabricated empty records are serialized.
 * Unknown add-on fields remain visible in the tree, never rewritten by a writer.
 */
class InventorySlot internal constructor(
    val group:String,val index:Int,val itemId:String,val count:Int?,val damage:Int?,
    val enchantments:List<String>,val node:NbtNode, internal val unique:Boolean
)
data class EnchantmentLevel(val index:Int,val id:Int,val level:Int)
object PlayerNbt {
    private val durableTools=Regex("minecraft:(wooden|stone|iron|golden|diamond|netherite)_(sword|pickaxe|axe|shovel|hoe)")
    private val durableArmor=Regex("minecraft:(leather|chainmail|iron|golden|diamond|netherite)_(helmet|chestplate|leggings|boots)")
    /** Lower an existing, uniquely encoded Unbreaking level only. Never add enchantments or alter their ids. */
    fun editableEnchantments(doc:NbtDocument,slot:InventorySlot):List<EnchantmentLevel> {
        if(!doc.writeSchemaSupported || !doc.exact || doc.ambiguous || doc.levelDatVersion!=null || !slot.unique || slot.count!=1 ||
           slot.group !in groupSizes || !(durableTools.matches(slot.itemId)||durableArmor.matches(slot.itemId)) ||
           doc.root.child(slot.group)?.children?.none{it===slot.node}!=false) return emptyList()
        val ench=slot.node.child("tag")?.child("ench") ?: return emptyList()
        if(ench.type!=9 || ench.listElementType!=10 || ench.children.size>64) return emptyList()
        // Unknown or duplicate numeric forms are inspectable, but do not authorize re-encoding.
        val ids=ench.children.map{n->(n.child("id")?.value as? Short)?.toInt() ?: return emptyList()}
        if(ids.distinct().size!=ids.size)return emptyList()
        return ench.children.mapIndexedNotNull { index,n->
            val level=(n.child("lvl")?.value as? Short)?.toInt()
            if(ids[index]==17 && level!=null && level in 2..3) EnchantmentLevel(index,17,level) else null
        }
    }
    fun enchantPreview(doc:NbtDocument,slot:InventorySlot,index:Int,newLevel:Int):NbtChange {
        val real=slots(doc).singleOrNull { it.group==slot.group && it.node===slot.node } ?: throw IllegalArgumentException("Slot tidak ditemukan")
        val enchant=editableEnchantments(doc,real).singleOrNull { it.index==index } ?: throw IllegalArgumentException("Enchant hanya dapat dibaca")
        require(newLevel in 1 until enchant.level) { "Level tidak valid" }
        val leaf=real.node.child("tag")!!.child("ench")!!.children[index].child("lvl")!!
        return NbtChange("${real.group}[${real.index}].ench[$index].lvl",enchant.level.toString(),newLevel.toString(),doc,leaf,byteArrayOf(newLevel.toByte(),0))
    }
    private val groupSizes=mapOf("Inventory" to 36,"Armor" to 4,"Offhand" to 1,"EnderChestInventory" to 27)
    // Explicit, conservatively small vanilla allowlist. Unknown stack limits are NOT assumed to be 64.
    private val stack64=setOf("minecraft:stone","minecraft:cobblestone","minecraft:dirt","minecraft:sand","minecraft:gravel")
    private val namespaced=Regex("[a-z0-9_.-]+:[a-z0-9_./-]+")
    internal fun isContainer(root:NbtNode):Boolean {
        val id=root.string("id") ?: return false
        return id.lowercase(java.util.Locale.ROOT).removePrefix("minecraft:") in
            setOf("chest","trapped_chest","trappedchest","shulkerbox","shulker_box","barrel") &&
            root.child("Items")?.type==9
    }
    fun slots(doc:NbtDocument):List<InventorySlot> {
        if(doc.root.type!=10) return emptyList()
        return buildList {
            val capacities=if(isContainer(doc.root)) mapOf("Items" to 27) else groupSizes
            for((group,cap) in capacities) {
                val list=doc.root.child(group) ?: continue
                if(list.type!=9 || list.listElementType!=10 || list.children.size>256) continue
                fun slotIndex(node:NbtNode,i:Int):Int? {
                    val slot=node.child("Slot")
                    return if(slot!=null && slot.type==1) (slot.value as Byte).toInt() and 255
                    else if(slot==null && (group=="Armor" || group=="Offhand")) i else null
                }
                val counts=HashMap<Int,Int>()
                list.children.forEachIndexed { i,node -> slotIndex(node,i)?.let { counts[it]=(counts[it]?:0)+1 } }
                list.children.forEachIndexed { i,node ->
                    val idx=slotIndex(node,i) ?: return@forEachIndexed
                    val id=node.string("Name") ?: node.number("id")?.let { "legacy:$it" } ?: return@forEachIndexed
                    val count=node.child("Count")?.takeIf { it.type==1 }?.let { (it.value as Byte).toInt() and 255 }
                    val ench=node.child("tag")?.child("ench")?.takeIf { it.type==9 && it.listElementType==10 }?.children.orEmpty()
                    add(InventorySlot(group,idx,id,count,node.number("Damage")?.toInt(),
                        ench.mapNotNull { e -> val eid=e.number("id") ?: return@mapNotNull null
                            val lv=e.number("lvl") ?: return@mapNotNull null; "#$eid · $lv" },node,
                        idx in 0 until cap && counts[idx]==1))
                }
            }
        }
    }
    fun countRule(doc:NbtDocument,slot:InventorySlot):String? {
        val count=slot.count ?: return null
        if(!doc.writeSchemaSupported || !doc.exact || doc.ambiguous || doc.levelDatVersion!=null || !slot.unique ||
            slot.group !in setOf("Inventory","EnderChestInventory") || count !in 1..64 ||
            !namespaced.matches(slot.itemId) || slot.itemId=="minecraft:air" ||
            doc.root.child(slot.group)?.children?.none { it===slot.node }!=false) return null
        val max=if(slot.itemId in stack64) 64 else count
        if(max==1) return null
        return "Jumlah 1–$max"
    }
    fun countPreview(doc:NbtDocument,slot:InventorySlot,newCount:Int):NbtChange {
        // Do not trust a reconstructed/copied UI row; derive all write constraints from the parsed object.
        val real=slots(doc).singleOrNull { it.group==slot.group && it.node===slot.node } ?: throw IllegalArgumentException("Slot tidak ditemukan")
        require(countRule(doc,real)!=null) { "Slot hanya dapat dibaca" }
        val old=requireNotNull(real.count)
        require(newCount!=old && newCount in 1..(if(real.itemId in stack64)64 else old)) { "Jumlah tidak valid" }
        return NbtChange("${real.group}[${real.index}].Count",old.toString(),newCount.toString(),doc,
            requireNotNull(real.node.child("Count")),byteArrayOf(newCount.toByte()))
    }
}
