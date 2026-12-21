// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.datahorizonmodz.blockmc.storage

import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Optional: supply a legally held, local archive. It is opened read-only and never bundled. */
class WorldArchiveRoundtripFixtureTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun unchangedArchivePreservesEveryOriginalDocument() {
        val selection = System.getenv("BLOCKMC_FIXTURE_MCWORLD")
        assumeTrue("Optional on-disk .mcworld not supplied", !selection.isNullOrBlank())
        val source = File(requireNotNull(selection))
        assertTrue("Fixture path is not a regular file", source.isFile)
        fun digest(archive:File) = archive.inputStream().use { input ->
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(65536)
            while(true) {
                val n = input.read(buf)
                if(n == -1) break
                md.update(buf,0,n)
            }
            md.digest()
        }
        val originalDigest = digest(source)
        val io = WorldFiles()
        val job = JobCheck()
        val store = WorldStore(temp.newFolder())
        store.clean()
        val world = store.importWorld("fixture-original",job) { io.unpack(source,it,job) }
        val baseline = io.inventory(store.work(world.id),job)
        store.backup(world.id,job)
        store.restore(world.id,job)
        val output = File(temp.root,"new.mcworld")
        store.prepareExport(world.id,output,job)
        val second = store.importWorld("fixture-export",job) { io.unpack(output,it,job) }
        assertNotEquals(world.id,second.id)
        assertEquals(baseline,io.inventory(store.work(second.id),job))
        assertArrayEquals(originalDigest,digest(source))
        ZipFile(output).use { zip ->
            assertNotNull(zip.getEntry("level.dat"))
            assertNotNull(zip.getEntry("db/CURRENT"))
        }
    }
}
