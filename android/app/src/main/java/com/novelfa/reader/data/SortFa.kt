package com.novelfa.reader.data

import java.text.CollationKey
import java.text.Collator
import java.util.Locale

/**
 * Persian natural ordering (numeric runs by value, text runs by the
 * fa-IR collator).
 *
 * Sorting used to call [compare] per comparison, and every call
 * re-split both titles into digit/text chunks and re-ran the
 * collator on each chunk: O(n log n) splits + collations for one
 * library sort, on the main thread. The sort entry points now build
 * one [Key] per title (chunks + a [CollationKey] per text chunk,
 * computed once) and compare keys; keys are also kept in a small
 * bounded cache, so re-sorting the same library on a tab/search
 * change reuses them instead of re-splitting every title.
 * Ordering is unchanged: a CollationKey comparison has the same
 * sign as Collator.compare for the same pair of strings.
 */
object SortFa {
    private val collator: Collator = Collator.getInstance(Locale("fa", "IR"))

    /** One title, pre-split for comparison. Immutable, thread-safe. */
    class Key internal constructor(
        internal val chunks: List<Chunk>,
        internal val whole: CollationKey
    ) {
        internal class Chunk(
            val text: String,
            val numeric: Boolean,
            // Null for numeric chunks (compared by value, below).
            val collation: CollationKey?
        )
    }

    // Bounded title -> key cache. Access-ordered; every access is
    // synchronized on the map (a sort may run on Default while a
    // collections sort runs elsewhere). 1024 titles is a few hundred
    // KB of collation keys at most and covers a large library.
    private const val KEY_CACHE_MAX = 1024
    private val keyCache = object : LinkedHashMap<String, Key>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Key>): Boolean =
            size > KEY_CACHE_MAX
    }

    fun key(s: String): Key {
        synchronized(keyCache) { keyCache[s]?.let { return it } }
        // Build outside the cache lock; the collator itself is not
        // thread-safe, so only its calls are synchronized.
        val built = buildKey(s)
        synchronized(keyCache) {
            // A racing thread may have built the same key first;
            // keep one canonical instance per title.
            return keyCache.getOrPut(s) { built }
        }
    }

    private fun buildKey(s: String): Key {
        val chunks = split(s).map { text ->
            val numeric = text.all { it.isDigit() }
            Key.Chunk(
                text = text,
                numeric = numeric,
                collation = if (numeric) null
                else synchronized(collator) { collator.getCollationKey(text) }
            )
        }
        val whole = synchronized(collator) { collator.getCollationKey(s) }
        return Key(chunks, whole)
    }

    fun compareKeys(a: Key, b: Key): Int {
        val n = minOf(a.chunks.size, b.chunks.size)
        for (i in 0 until n) {
            val ca = a.chunks[i]
            val cb = b.chunks[i]
            val r = when {
                ca.numeric && cb.numeric -> compareNumeric(ca.text, cb.text)
                ca.numeric -> -1
                cb.numeric -> 1
                else -> ca.collation!!.compareTo(cb.collation!!)
            }
            if (r != 0) return r
        }
        if (a.chunks.size != b.chunks.size) return a.chunks.size - b.chunks.size
        return a.whole.compareTo(b.whole)
    }

    fun compare(a: String, b: String): Int =
        if (a === b) 0 else compareKeys(key(a), key(b))

    /**
     * Stable sort by the Persian natural order of [selector],
     * building (or reusing) exactly one [Key] per element instead
     * of re-splitting both titles on every comparison.
     */
    fun <T> sorted(list: List<T>, selector: (T) -> String): List<T> {
        if (list.size < 2) return list
        return list
            .map { it to key(selector(it)) }
            .sortedWith { x, y -> compareKeys(x.second, y.second) }
            .map { it.first }
    }

    private fun compareNumeric(a: String, b: String): Int {
        // Latin '0', Persian '۰' (U+06F0) and Arabic-Indic '٠' (U+0660):
        // trimming only ASCII '0' used to rank zero-padded Persian
        // numbers ("۰۵") above their plain form ("۵").
        val ta = a.trimStart('0', '۰', '٠')
        val tb = b.trimStart('0', '۰', '٠')
        if (ta.length != tb.length) return ta.length - tb.length
        val r = ta.compareTo(tb)
        if (r != 0) return r
        return a.length - b.length
    }

    private fun split(s: String): List<String> {
        if (s.isEmpty()) return emptyList()
        val out = mutableListOf<String>()
        var start = 0
        var digitRun = s[0].isDigit()
        for (i in 1 until s.length) {
            val d = s[i].isDigit()
            if (d != digitRun) {
                out += s.substring(start, i)
                start = i
                digitRun = d
            }
        }
        out += s.substring(start)
        return out
    }
}
