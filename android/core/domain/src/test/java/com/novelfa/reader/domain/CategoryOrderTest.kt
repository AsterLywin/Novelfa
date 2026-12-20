package com.novelfa.reader.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Portable alphabetical category order (Aster, 2026-12-18): the
 * letter tables are the spec Ali ports to Windows, so they are
 * pinned here letter by letter.
 */
class CategoryOrderTest {

    @Test
    fun faOrder_isThe32LetterPersianAlphabet() {
        assertEquals(32, CategoryOrder.FA_ORDER.length)
        assertEquals(32, CategoryOrder.FA_ORDER.toSet().size)
        // The four Persian-only letters sit after their base letter.
        val order = CategoryOrder.FA_ORDER
        assertTrue(order.indexOf('پ') == order.indexOf('ب') + 1)
        assertTrue(order.indexOf('چ') == order.indexOf('ج') + 1)
        assertTrue(order.indexOf('ژ') == order.indexOf('ز') + 1)
        assertTrue(order.indexOf('گ') == order.indexOf('ک') + 1)
    }

    @Test
    fun fa_currentCategories() {
        val labels = listOf("ری:زیرو", "برده‌ی سایه", "مونوگاتاری", "سایر")
        val sorted = labels.sortedWith { a, b ->
            CategoryOrder.compare(a, b, english = false)
        }
        assertEquals(
            listOf("برده‌ی سایه", "ری:زیرو", "سایر", "مونوگاتاری"),
            sorted
        )
    }

    @Test
    fun en_currentCategories() {
        val labels = listOf("Re:Zero", "Shadow Slave", "Monogatari", "Other")
        val sorted = labels.sortedWith { a, b ->
            CategoryOrder.compare(a, b, english = true)
        }
        assertEquals(
            listOf("Monogatari", "Other", "Re:Zero", "Shadow Slave"),
            sorted
        )
    }

    @Test
    fun variantsFoldAndPunctuationIgnored() {
        // آ folds to ا: «آراراگی» sorts as if it started with ا.
        assertTrue(CategoryOrder.compare("آراراگی", "برده", false) < 0)
        // Arabic ي/ك fold to ی/ک.
        assertEquals(
            CategoryOrder.compare("یاد", "کاد", false),
            CategoryOrder.compare("ياد", "كاد", false)
        )
        // ZWNJ, spaces and ':' do not affect the letter comparison.
        assertTrue(CategoryOrder.compare("برده‌ی سایه", "بردهیسایه", false) != 0)
        assertTrue(CategoryOrder.compare("Re:Zero", "ReZero", true) != 0)
        assertTrue(
            CategoryOrder.compare("Re:Zero", "ReZero", true) ==
                -CategoryOrder.compare("ReZero", "Re:Zero", true)
        )
    }

    @Test
    fun sortedByLabel_precomputesEachLabelOnce_sameOrderAsCompare() {
        val labels = listOf(
            "Shadow Slave", "Re:Zero", "ReZero", "Monogatari",
            "Other", "برده‌ی سایه", "سایر", "ری:زیرو"
        )
        for (english in listOf(true, false)) {
            var labelCalls = 0
            val sorted = CategoryOrder.sortedByLabel(labels, english) {
                labelCalls++
                it
            }
            // Decorate-sort-undecorate: one label/key build per item,
            // however many comparisons the sort makes.
            assertEquals(labels.size, labelCalls)
            assertEquals(
                labels.sortedWith { a, b -> CategoryOrder.compare(a, b, english) },
                sorted
            )
        }
        // Trivial inputs pass through untouched.
        assertEquals(
            emptyList<String>(),
            CategoryOrder.sortedByLabel(emptyList<String>(), true) { it }
        )
        assertEquals(listOf("Other"), CategoryOrder.sortedByLabel(listOf("Other"), true) { it })
    }

    @Test
    fun primaryScriptFirst_andCaseInsensitive() {
        // Persian UI: Persian labels before Latin ones.
        assertTrue(CategoryOrder.compare("سایر", "Other", false) < 0)
        // English UI: Latin labels before Persian ones.
        assertTrue(CategoryOrder.compare("Other", "سایر", true) < 0)
        // Case does not change English order.
        assertTrue(CategoryOrder.compare("monogatari", "Other", true) < 0)
        assertTrue(CategoryOrder.compare("MONOGATARI", "other", true) < 0)
    }
}
