package com.novelfa.reader.library

import com.novelfa.reader.domain.Book
import com.novelfa.reader.domain.ReadingStatus
import com.novelfa.reader.domain.effectiveReadingStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/** Five-state reading status (Koma parity): derivation + filter. */
class ReadingStatusTest {

    private fun book(
        id: String = "1",
        total: Int = 10,
        chapter: Int = 0,
        opened: String? = null,
        status: String = ""
    ) = Book(
        id = id, title = "Book $id", filePath = "/tmp/$id.epub",
        totalChapters = total, lastChapterIndex = chapter,
        dateAdded = "2026-01-01T00:00:00Z", lastOpenedDate = opened,
        readingStatus = status
    )

    @Test
    fun automatic_derivesFromProgress() {
        assertEquals(ReadingStatus.UNREAD, effectiveReadingStatus(book()))
        assertEquals(
            ReadingStatus.READING,
            effectiveReadingStatus(book(opened = "2026-01-02T00:00:00Z", chapter = 3))
        )
        assertEquals(
            ReadingStatus.COMPLETED,
            effectiveReadingStatus(book(opened = "2026-01-02T00:00:00Z", chapter = 9))
        )
    }

    @Test
    fun explicit_winsOverDerivation() {
        val dropped = book(opened = "2026-01-02T00:00:00Z", chapter = 3, status = "dropped")
        assertEquals(ReadingStatus.DROPPED, effectiveReadingStatus(dropped))
        val plan = book(status = "plan")
        assertEquals(ReadingStatus.PLAN, effectiveReadingStatus(plan))
        // Unknown keys fall back to automatic, never crash.
        assertEquals(
            ReadingStatus.UNREAD,
            effectiveReadingStatus(book(status = "bogus"))
        )
    }

    @Test
    fun statusFilter_matchesEffectiveStatus() {
        val books = listOf(
            book(id = "a"),
            book(id = "b", status = "plan"),
            book(id = "c", opened = "2026-01-02T00:00:00Z", chapter = 2),
            book(id = "d", status = "dropped")
        )
        val plan = applyFilter(books, Tab.ALL, "", status = StatusFilter.PLAN)
        assertEquals(listOf("b"), plan.map { it.id })
        val reading = applyFilter(books, Tab.ALL, "", status = StatusFilter.READING)
        assertEquals(listOf("c"), reading.map { it.id })
        val all = applyFilter(books, Tab.ALL, "", status = StatusFilter.ALL)
        assertEquals(4, all.size)
    }
}
