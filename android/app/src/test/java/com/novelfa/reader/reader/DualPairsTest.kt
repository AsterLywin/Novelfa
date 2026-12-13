package com.novelfa.reader.reader

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Dual-page pairing (solo cover 2026-12-13): with solo
 * cover the first page sits alone and spreads land as
 * (2,3), (4,5)…; without it pairing starts at the cover;
 * a landscape page still splits across the pair either way.
 */
@RunWith(RobolectricTestRunner::class)
class DualPairsTest {

    private class FakeSource(
        private val sizes: List<Pair<Int, Int>?>
    ) : NativePageSource {
        override val pageCount: Int = sizes.size
        override fun renderPage(index: Int, targetWidthPx: Int): Bitmap =
            throw UnsupportedOperationException("pairing never renders")
        override fun nativePageSize(index: Int): Pair<Int, Int>? =
            sizes.getOrNull(index)
        override fun close() = Unit
    }

    private val portrait = 800 to 1200
    private val landscape = 1600 to 1000

    @Test
    fun `solo cover pairs from page two`() {
        val pairs = buildDualPairs(
            FakeSource(List(5) { portrait }), pageCount = 5, soloCover = true
        )
        assertEquals(
            listOf(
                DualPair.Single(0),
                DualPair.Pair(1, 2),
                DualPair.Pair(3, 4)
            ),
            pairs
        )
    }

    @Test
    fun `without solo cover pairing starts at the cover`() {
        val pairs = buildDualPairs(
            FakeSource(List(5) { portrait }), pageCount = 5, soloCover = false
        )
        assertEquals(
            listOf(
                DualPair.Pair(0, 1),
                DualPair.Pair(2, 3),
                DualPair.Single(4)
            ),
            pairs
        )
    }

    @Test
    fun `landscape cover still splits instead of solo`() {
        val pairs = buildDualPairs(
            FakeSource(listOf(landscape, portrait, portrait)),
            pageCount = 3,
            soloCover = true
        )
        assertEquals(
            listOf(DualPair.Split(0), DualPair.Pair(1, 2)),
            pairs
        )
    }

    @Test
    fun `single page book stays single`() {
        val pairs = buildDualPairs(
            FakeSource(listOf(portrait)), pageCount = 1, soloCover = true
        )
        assertEquals(listOf(DualPair.Single(0)), pairs)
    }
}
