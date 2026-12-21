// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.nbt.interop

import io.github.datahorizonmodz.blockmc.nbt.*
import io.github.datahorizonmodz.blockmc.storage.*
import java.io.File

/** Optional genuine, licensed test-template path. Do NOT print fixture tag values or include the world in the repository. */
fun main(args:Array<String>){
    require(args.size==2)
    val original=File(args[0]);val temp=File(args[1]);require(temp.mkdir())
    val files=WorldFiles();val job=JobCheck();val initial=files.inventory(original,job)
    val store=WorldStore(File(temp,"library"));store.clean()
    val w=store.importWorld("authorized-template",job){stage->check(original.copyRecursively(stage))}
    val before=File(store.work(w.id),"level.dat").readBytes()
    val d=BedrockNbt.readLevel(before);val name=checkNotNull(d.root.child("LevelName"))
    val preview=NbtEdit.levelPreview(d,name,"BlockMC QA test copy")
    store.edit(w.id,job){stage->NbtEdit.applyLevelInStage(stage,preview)}
    val zip=File(temp,"copy.mcworld");store.prepareExport(w.id,zip,job)
    val fresh=File(temp,"export");val after=files.unpack(zip,fresh,job)
    check(initial.keys==after.keys)
    val expected=setOf("level.dat") + if(initial.containsKey("levelname.txt")) setOf("levelname.txt") else emptySet()
    check(initial.keys.filterTo(mutableSetOf()){initial[it]!=after[it]}==expected)
    val changed=File(fresh,"level.dat").readBytes();check(changed.contentEquals(preview.applyTo(before)))
    val edited=BedrockNbt.readLevel(changed)
    check(edited.root.string("LevelName")=="BlockMC QA test copy")
    val reversed=NbtEdit.levelPreview(edited,edited.root.child("LevelName")!!,name.value as String).applyTo(changed)
    check(reversed.contentEquals(before))
    store.undo(w.id,job);check(files.inventory(store.work(w.id),job)==initial)
    check(files.inventory(original,job)==initial)
    println("PASS real-template metadata: version=${d.levelDatVersion} tags=${d.root.children.size}; private rename, expected changed files only, reimport, reverse byte identity, undo, hash-unchanged original.")
}
