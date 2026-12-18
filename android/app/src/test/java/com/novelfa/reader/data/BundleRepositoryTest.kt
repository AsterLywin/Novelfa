package com.novelfa.reader.data

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.novelfa.reader.NovelfaApplication
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Bundle end-to-end on the JVM: a real ZIP of documents
 * through the real importer becomes ONE bundle row; its inner
 * files open as virtual child books through the repository,
 * save progress independently, maintain the bundle aggregate,
 * extract on demand, and die with the bundle on delete.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = NovelfaApplication::class)
class BundleRepositoryTest {

    @Test
    fun bundleImport_childProgress_aggregateAndDelete() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as NovelfaApplication
        val stamp = System.nanoTime()
        val zip = File(context.filesDir, "bundle-$stamp.zip")
        ZipOutputStream(zip.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("vol1.txt"))
            zos.write("# One\nalpha\n".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("vol2.md"))
            zos.write("# Two\nbeta\n".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("tool.exe"))
            zos.write(byteArrayOf(1, 2, 3))
            zos.closeEntry()
        }
        val importer = Importer(context, app.db, null)
        val bundleId = importer.importBook(Uri.fromFile(zip))
        val repo = RoomBookRepository(app.db.bookDao(), context)

        // One library item, marked as a bundle of two files.
        val bundle = repo.book(bundleId)
        assertNotNull(bundle)
        assertEquals(2, bundle!!.bundleCount)
        assertEquals(2, bundle.totalChapters)
        assertTrue(repo.books().first().any { it.id == bundleId })

        // Manifest lists both documents, never the executable.
        val store = BundleStore(context)
        val children = store.state(bundleId)
        assertEquals(
            listOf("vol1.txt", "vol2.md"),
            children.map { it.entry.entryName }
        )

        // Child book synthesises, extracts on demand, and its
        // progress is its own.
        val childId = bundleChildId(bundleId, children[0].entry)
        val child = repo.book(childId)
        assertNotNull(child)
        assertEquals("vol1", child!!.title)
        val extracted = repo.resolveBookFile(context, child)
        assertTrue(extracted.isFile)
        assertTrue(extracted.readText().contains("alpha"))

        repo.update(
            child.copy(
                totalChapters = 4,
                lastChapterIndex = 3,
                lastOpenedDate = "2026-12-18T10:00:00Z"
            )
        )
        val childAfter = repo.book(childId)
        assertEquals(3, childAfter!!.lastChapterIndex)
        // Sibling untouched; bundle aggregate = mean(100, 0).
        val sibling = repo.book(bundleChildId(bundleId, children[1].entry))
        assertEquals(0, sibling!!.lastChapterIndex)
        val bundleAfter = repo.book(bundleId)
        assertEquals(50, bundleAfter!!.bundleProgress)
        assertEquals(1, bundleAfter.lastChapterIndex)
        assertEquals("2026-12-18T10:00:00Z", bundleAfter.lastOpenedDate)

        // Delete sweep: manifest and extracted copies die too.
        importer.clearBookExtras(bundleId)
        assertTrue(store.state(bundleId).isEmpty())
        assertTrue(!BundleStore.extractedDir(context, bundleId).exists())
        repo.delete(bundleAfter)
    }
}
