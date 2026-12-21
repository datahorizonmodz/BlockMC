// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.nbt.interop

import io.github.datahorizonmodz.blockmc.nbt.*
import io.github.datahorizonmodz.blockmc.storage.*
import java.io.File

/** Host-only fixture entry point. Only accepts fresh output directories and independent authored fixtures. */
fun main(args:Array<String>) {
    require(args.size==2)
    val fixture=File(args[0]); val output=File(args[1]); require(output.mkdir())
    val original=File(fixture,"world"); val files=WorldFiles(); val job=JobCheck()
    val baseline=files.inventory(original,job); val store=WorldStore(File(output,"library"))
    store.clean()
    val entry=store.importWorld("synthetic",job){stage->check(original.copyRecursively(stage))}
    val work=store.work(entry.id);val player=PlayerRecords.listIn(work).single()
    val doc=PlayerRecords.readIn(work,player); val slot=PlayerNbt.slots(doc).single {it.index==0 && it.group=="Inventory"}
    check(slot.itemId=="minecraft:stone" && slot.count==7)
    val entities=SavedRecords.listIn(work);check(!entities.limited && entities.skipped==0)
    check(entities.records.any {SavedRecords.readIn(work,it).root.string("identifier")=="minecraft:pig"})
    check(entities.records.any {SavedRecords.readIn(work,it).root.string("id")!=null})
    val preview=PlayerNbt.countPreview(doc,slot,8);val expected=File(fixture,"player-count-eight.nbt").readBytes()
    check(preview.applyTo(doc.bytes).contentEquals(expected))
    store.edit(entry.id,job){stage->PlayerRecords.applyInStage(stage,player,preview)}
    val updated=PlayerRecords.readIn(store.work(entry.id),player)
    check(updated.bytes.contentEquals(expected))
    val export=File(output,"edited.mcworld");store.prepareExport(entry.id,export,job)
    val extracted=File(output,"exported-world");files.unpack(export,extracted,job)
    check(PlayerRecords.readIn(extracted,player).bytes.contentEquals(expected))
    store.undo(entry.id,job); check(files.inventory(store.work(entry.id),job)==baseline)
    check(files.inventory(original,job)==baseline)
    println("PASS: imported stable copy; inspected ${entities.records.size} stored entity records; changed count 7 to 8; exact expected bytes; exported/reopened; undo and untouched original file hashes.")
}
