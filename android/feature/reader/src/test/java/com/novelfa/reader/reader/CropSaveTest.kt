package com.novelfa.reader.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CropSaveTest {

    private val bounds = SaveCropRect(0f, 0f, 1000f, 2000f)

    @Test
    fun initialSquareIsOneToOneAndInside() {
        val r = initialSquareCrop(bounds)
        assertEquals(r.width, r.height, 0.01f)
        assertTrue(r.left >= bounds.left && r.right <= bounds.right)
        assertTrue(r.top >= bounds.top && r.bottom <= bounds.bottom)
    }

    @Test
    fun moveClampsInsideImageBounds() {
        val r = SaveCropRect(100f, 100f, 500f, 500f)
        val moved = moveCropRect(r, -500f, 5000f, bounds, 56f)
        assertEquals(0f, moved.left, 0.01f)
        assertEquals(bounds.bottom, moved.bottom, 0.01f)
        assertEquals(400f, moved.width, 0.01f)
    }

    @Test
    fun resizeIndependentWidthHeightAnchored() {
        val r = SaveCropRect(100f, 100f, 500f, 500f)
        val wide = resizeCropRect(r, CropHandle.E, 200f, 999f, bounds, 56f)
        assertEquals(700f, wide.right, 0.01f)
        assertEquals(500f, wide.bottom, 0.01f) // height untouched
        val tall = resizeCropRect(r, CropHandle.S, 999f, 300f, bounds, 56f)
        assertEquals(800f, tall.bottom, 0.01f)
        assertEquals(500f, tall.right, 0.01f) // width untouched
        val corner = resizeCropRect(r, CropHandle.NW, -50f, -50f, bounds, 56f)
        assertEquals(50f, corner.left, 0.01f)
        assertEquals(500f, corner.right, 0.01f) // opposite anchored
    }

    @Test
    fun resizeNeverCrossesOppositeEdgeOrBounds() {
        val r = SaveCropRect(100f, 100f, 500f, 500f)
        val shrunk = resizeCropRect(r, CropHandle.E, -1000f, 0f, bounds, 56f)
        assertEquals(56f, shrunk.width, 0.01f)
        val grown = resizeCropRect(r, CropHandle.SE, 5000f, 5000f, bounds, 56f)
        assertEquals(bounds.right, grown.right, 0.01f)
        assertEquals(bounds.bottom, grown.bottom, 0.01f)
    }

    @Test
    fun handleHitTestCornersEdgesInteriorOutside() {
        val r = SaveCropRect(100f, 100f, 500f, 500f)
        assertEquals(CropHandle.NW, cropHandleAt(r, 105f, 95f, 28f))
        assertEquals(CropHandle.E, cropHandleAt(r, 500f, 300f, 28f))
        assertEquals(CropHandle.MOVE, cropHandleAt(r, 300f, 300f, 28f))
        assertEquals(CropHandle.NONE, cropHandleAt(r, 900f, 900f, 28f))
    }

    @Test
    fun segmentsSpanThreeStackedPagesWithGap() {
        // Three 1000x600 pages, 20px gaps: tops 0, 620, 1240.
        val pages = listOf(
            PagePlacement(0, 0f, 0f, 1000f, 600f),
            PagePlacement(1, 0f, 620f, 1000f, 600f),
            PagePlacement(2, 0f, 1240f, 1000f, 600f)
        )
        val frame = SaveCropRect(100f, 500f, 900f, 1400f)
        val segs = cropSegments(frame, pages)
        assertEquals(3, segs.size)
        // Page 0: bottom 100px of it.
        assertEquals(500f / 600f, segs[0].srcTop, 0.001f)
        assertEquals(1f, segs[0].srcBottom, 0.001f)
        assertEquals(0f, segs[0].dstTop, 0.001f)
        assertEquals(100f / 900f, segs[0].dstBottom, 0.001f)
        // Page 1 fully inside vertically; gap 600..620 uncovered.
        assertEquals(0f, segs[1].srcTop, 0.001f)
        assertEquals(120f / 900f, segs[1].dstTop, 0.001f)
        assertEquals(720f / 900f, segs[1].dstBottom, 0.001f)
        // Page 2: top 160px.
        assertEquals(160f / 600f, segs[2].srcBottom, 0.001f)
        assertEquals(1f, segs[2].dstBottom, 0.001f)
        // Horizontal fractions.
        assertEquals(0.1f, segs[0].srcLeft, 0.001f)
        assertEquals(0f, segs[0].dstLeft, 0.001f)
        assertEquals(1f, segs[0].dstRight, 0.001f)
    }

    @Test
    fun segmentsDualSpreadSideBySide() {
        val pages = listOf(
            PagePlacement(5, 0f, 100f, 500f, 700f),
            PagePlacement(4, 500f, 100f, 500f, 700f)
        )
        val frame = SaveCropRect(250f, 200f, 750f, 600f)
        val segs = cropSegments(frame, pages)
        assertEquals(2, segs.size)
        assertEquals(0.5f, segs[0].srcLeft, 0.001f)
        assertEquals(0.5f, segs[0].dstRight, 0.001f)
        assertEquals(0.5f, segs[1].dstLeft, 0.001f)
        assertEquals(0.5f, segs[1].srcRight, 0.001f)
    }

    @Test
    fun outputSizeSourceResolutionAndCaps() {
        // Display 1000 wide, native 2000: frame 500x500 -> 1000x1000.
        val s = cropOutputSize(SaveCropRect(0f, 0f, 500f, 500f), 1000f, 2000)
        assertEquals(1000, s.width)
        assertEquals(1000, s.height)
        // Huge stitch capped.
        val big = cropOutputSize(
            SaveCropRect(0f, 0f, 1000f, 9000f), 1000f, 4000
        )
        assertTrue(big.width <= 2400)
        assertTrue(big.height <= 16000)
        assertTrue(big.width.toLong() * big.height <= 28_100_000L)
    }
}
