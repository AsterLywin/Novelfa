package com.novelfa.reader.domain

/**
 * Alphabetical ordering of theme categories by localized label
 * (Aster, 2026-12-18), written to be portable: pure logic, no
 * Android/Compose/JDK-collator dependency, fully deterministic on
 * every platform. Ali can port this 1:1 to the Windows (WPF) app —
 * see docs/theme-category-order.md for the algorithm, the letter
 * tables and a C# sketch.
 *
 * Rules (both languages):
 *  - Compare letter by letter using the explicit order tables
 *    below; the UI language's script sorts first, the other script
 *    after it, then digits, then anything else by code point.
 *  - Spaces, punctuation, ZWNJ and vowel marks are ignored, so
 *    «برده‌ی سایه» and "Re:Zero" compare by their letters only.
 *  - Letter variants fold to their base letter before comparing
 *    (آ/أ/إ -> ا, ي/ئ -> ی, ك -> ک, ة -> ه, ؤ -> و).
 *  - English letters compare case-insensitively.
 *  - Exact ties fall back to code-point order of the original
 *    labels, so the result never depends on input order.
 */
internal object CategoryOrder {

    /** Persian alphabet in collation order (32 letters). */
    const val FA_ORDER = "ابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهی"

    /** English alphabet in collation order. */
    const val EN_ORDER = "abcdefghijklmnopqrstuvwxyz"

    /** Variant -> base letter, applied before ranking. */
    private val FOLD: Map<Char, Char> = mapOf(
        'آ' to 'ا', 'أ' to 'ا', 'إ' to 'ا', 'ٱ' to 'ا',
        'ؤ' to 'و',
        'ئ' to 'ی', 'ي' to 'ی', 'ى' to 'ی',
        'ك' to 'ک',
        'ة' to 'ه', 'ۀ' to 'ه'
    )

    /**
     * Rank of one character. Lower sorts first. The primary script
     * (Persian in fa UI, Latin in en UI) occupies 0..31 / 0..25,
     * the secondary script follows, then digits by value, then any
     * other character by code point. Ignored characters (space,
     * punctuation, ZWNJ, combining marks) return -1.
     */
    private fun rank(c: Char, english: Boolean): Int {
        val folded = FOLD[c] ?: c
        val fa = FA_ORDER.indexOf(folded)
        if (fa >= 0) return if (english) EN_ORDER.length + fa else fa
        val en = EN_ORDER.indexOf(folded.lowercaseChar())
        if (en >= 0) return if (english) en else FA_ORDER.length + en
        if (folded.isDigit()) {
            // Latin, Persian and Arabic-Indic digits by value.
            val value = when (folded) {
                in '0'..'9' -> folded - '0'
                in '۰'..'۹' -> folded - '۰'
                in '٠'..'٩' -> folded - '٠'
                else -> 0
            }
            return FA_ORDER.length + EN_ORDER.length + value
        }
        if (folded.isLetter()) {
            return FA_ORDER.length + EN_ORDER.length + 10 + folded.code
        }
        return -1
    }

    /**
     * Rank sequence of a label, ignored characters dropped. This is
     * the precomputable sort key: building it folds variants and
     * ranks every letter, so a sort must build it ONCE per label
     * (see [sortedByLabel]), not once per comparison.
     */
    fun sortKey(label: String, english: Boolean): List<Int> =
        label.mapNotNull { c -> rank(c, english).takeIf { it >= 0 } }

    /** Compare two precomputed [sortKey]s, labels breaking exact ties. */
    fun compareKeys(
        aLabel: String,
        aKey: List<Int>,
        bLabel: String,
        bKey: List<Int>
    ): Int {
        if (aLabel == bLabel) return 0
        val n = minOf(aKey.size, bKey.size)
        for (i in 0 until n) {
            if (aKey[i] != bKey[i]) return aKey[i] - bKey[i]
        }
        if (aKey.size != bKey.size) return aKey.size - bKey.size
        // Deterministic tie-break: original labels by code point.
        return aLabel.compareTo(bLabel)
    }

    /**
     * Compare two category labels alphabetically in the UI
     * language ([english] = English UI, otherwise Persian).
     */
    fun compare(a: String, b: String, english: Boolean): Int =
        compareKeys(a, sortKey(a, english), b, sortKey(b, english))

    /**
     * Sort [items] by their label ([labelOf]) in the UI language,
     * decorate-sort-undecorate: each label and its [sortKey] are
     * computed exactly once, however many comparisons the sort
     * makes. Ordering is identical to sorting with [compare].
     */
    fun <T> sortedByLabel(
        items: List<T>,
        english: Boolean,
        labelOf: (T) -> String
    ): List<T> {
        if (items.size < 2) return items
        return items
            .map { item ->
                val label = labelOf(item)
                Triple(item, label, sortKey(label, english))
            }
            .sortedWith { a, b -> compareKeys(a.second, a.third, b.second, b.third) }
            .map { it.first }
    }
}
