package com.novelfa.reader.domain

import kotlin.math.max

/**
 * XP rank system (replaces the finished-books-only rank for progression).
 *
 * Rules (see ~/workspace/your_files/Novelfa-XP-Rank-System.md for the full
 * spec, in Persian):
 * - Unit = one EPUB spine item (a novel chapter, or a section/chapter of a
 *   light novel / digital book). XP is by TEXT VOLUME, not by raw unit:
 *   xp = max(1, (words + 1000) / 2000), so a ~2000-word chapter = 1 XP.
 * - 15 titles x 5 stars (75 steps, 2026-12-18 rebalance). Entering a
 *   title = 1 star, each further 20% of the way to the next title
 *   = +1 star (so a title shows 1..5 stars).
 * - After the cap (50,000 XP, prestige) every further 10,000 XP = 1 eternity
 *   mark. Marks never end; only their count grows. The first 10 marks have
 *   distinct names/designs, the 10th being the most beautiful.
 * - Book-completion bonus: max(10, bookXp / 10), only when the book is
 *   finished AND >= 90% of its units have earned XP. Units under
 *   [XpRank.BONUS_MIN_WORDS] words (cover, table of contents, copyright,
 *   one-line pages) are exempt from BOTH sides of that 90% — they still
 *   earn their own unit XP when visited, but they can no longer block
 *   the bonus by being skipped. The exemption needs the book's
 *   qualifying-unit count, which only the text reader knows at open
 *   time, so it applies through [XpStore.creditUnit]'s qualifying
 *   parameters; callers that do not supply them keep the old rule
 *   (native page books: a page's word count is not a chapter, and an
 *   image page would count as "small").
 * - Anti-cheat lives in [XpSessionTracker] (visited-only, >= 5 s dwell,
 *   once per unit per book) and [XpLedger] (no double credit, private
 *   books excluded by the caller).
 *
 * This file is pure JVM (no Android imports) so the engine stays unit-
 * testable; persistence goes through the existing [RankPrefs] string store.
 */

data class XpTitle(val index: Int, val nameFa: String, val nameEn: String, val minXp: Int) {
    fun displayName(isEnglish: Boolean): String = if (isEnglish) nameEn else nameFa

    /** Rank icon (upstream XpRank.TitleIcons, emoji, Segoe UI Emoji on Windows). */
    val icon: String get() = XpRank.iconFor(index)
}

data class EternityMark(val index: Int, val nameFa: String, val nameEn: String) {
    fun displayName(isEnglish: Boolean): String = if (isEnglish) nameEn else nameFa
}

/** One readable level: title + stars, or (past the cap) eternity marks. */
data class XpLevel(
    val xp: Int,
    val titleIndex: Int,
    val title: XpTitle,
    /** 1..5 inside a title; always 5 once past the cap. */
    val stars: Int,
    /** 0 before the first mark (50,000..59,999 XP), then 1, 2, … unbounded. */
    val eternityMarks: Int,
    /** XP still needed for the next title (or next mark past the cap). */
    val xpToNext: Int,
    /** 0.0..1.0 progress inside the current title (or towards the next mark). */
    val progress: Double,
    /** XP already collected inside the current step: inside the title
     * below the cap, or inside the current mark past the cap. Shown
     * as "X of Y XP to …" so the total is never left unstated. */
    val xpIntoStep: Int,
    /** XP the current step needs in total: the span to the next title,
     * or MARK_STEP_XP (10,000) per mark past the cap. */
    val xpStepTotal: Int
) {
    val mark: EternityMark? get() = if (eternityMarks >= 1) {
        XpRank.eternityMarkFor(eternityMarks)
    } else {
        null
    }

    /**
     * Rank icon (upstream XpLevel.Icon): the title's emoji below the
     * cap, the current eternity mark's emoji past it.
     */
    val icon: String get() = if (eternityMarks >= 1) {
        XpRank.eternityIcon(eternityMarks)
    } else {
        title.icon
    }

    /**
     * Continuous star fill for the drawn StarRow (0..5 across the row):
     * progress inside the current title, so 12% in fills ~0.6 of a star
     * instead of one whole glyph star. Past the cap the title is
     * complete, so 5. [displayName] keeps the whole-glyph text form
     * (used in sentences and unit tests); the drawn UI uses this.
     */
    val starFill: Float
        get() = if (eternityMarks >= 1) 5f else (progress * 5.0).toFloat().coerceIn(0f, 5f)

    /** Display like «کتابدار ★★★☆☆» / «بلعنده‌ی جهان‌ها ✦۳». */
    fun displayName(isEnglish: Boolean): String {
        val base = title.displayName(isEnglish)
        return if (eternityMarks >= 1) {
            "$base ✦$eternityMarks"
        } else {
            val filled = "★".repeat(stars)
            val empty = "☆".repeat(max(0, 5 - stars))
            "$base $filled$empty"
        }
    }

    /** Same title, stars and marks => same celebration level. */
    fun celebrationKey(): Triple<Int, Int, Int> = Triple(titleIndex, stars, eternityMarks)
}

enum class CelebrationTier { STAR, TITLE, ETERNITY, ETERNITY_FINAL }

object XpRank {
    const val CAP_XP = 50_000
    const val MARK_STEP_XP = 10_000

    /** Units below this word count are exempt from the bonus 90% rule. */
    const val BONUS_MIN_WORDS = 50

    val Titles: List<XpTitle> = listOf(
        XpTitle(0, "تازه‌وارد", "Newcomer", 0),
        XpTitle(1, "رهگذر کتابخانه", "Library Passerby", 50),
        XpTitle(2, "کتاب‌باز", "Book Lover", 150),
        XpTitle(3, "کتاب‌خور", "Bookworm", 400),
        XpTitle(4, "شکارچی داستان", "Story Hunter", 1000),
        XpTitle(5, "کتابدار", "Librarian", 2000),
        XpTitle(6, "غرق‌شده در دنیاها", "Lost in Worlds", 3500),
        XpTitle(7, "نگهبان کتابخانه‌ی ممنوعه", "Keeper of the Forbidden Library", 5750),
        XpTitle(8, "افسانه‌ی کتابخانه", "Library Legend", 9000),
        XpTitle(9, "دانای پلایادس", "Sage of Pleiades", 13000),
        XpTitle(10, "هیولای پلایادس", "Monster of Pleiades", 17500),
        XpTitle(11, "بلعنده‌ی جهان‌ها", "Devourer of Worlds", 23000),
        XpTitle(12, "خدای کتابخانه", "God of the Library", 29000),
        XpTitle(13, "نگهبان ابدیت", "Keeper of Eternity", 35000),
        XpTitle(14, "فراتر از داستان", "Beyond the Story", 40000)
    )

    /**
     * Implicit span of the last title: its 5 stars spread over
     * 12,500 XP so star 5 lands exactly on the 50,000 cap
     * (40,000 / 42,500 / 45,000 / 47,500 / 50,000).
     */
    const val LAST_TITLE_SPAN_XP = 12_500

    /** The 10 designed eternity marks; mark 10 is the most beautiful. */
    val EternityMarks: List<EternityMark> = listOf(
        EternityMark(1, "اخگر ابدیت", "Ember of Eternity"),
        EternityMark(2, "شبنم ستاره‌ای", "Stardew"),
        EternityMark(3, "برگ زرین", "Golden Leaf"),
        EternityMark(4, "هلال نقره‌ای", "Silver Crescent"),
        EternityMark(5, "خورشید کاغذی", "Paper Sun"),
        EternityMark(6, "تاج کهکشانی", "Galactic Crown"),
        EternityMark(7, "بالِ نگهبان کتاب", "Keeper’s Wing"),
        EternityMark(8, "قلب پلایادس", "Heart of Pleiades"),
        EternityMark(9, "تخت ابدیت", "Throne of Eternity"),
        EternityMark(10, "خورشید ابدیتِ جهان‌ها", "Eternal Sun of Worlds")
    )

    /**
     * Rank icons, verbatim from upstream XpRank.TitleIcons (one per
     * XP title, index = title index; clamped at the last one) and
     * EternityMarkIcons (one per mark, count 1-based; clamped).
     */
    private val TitleIcons: List<String> = listOf(
        "\uD83C\uDF31", "\uD83D\uDEB6", "\uD83D\uDCD6", "\uD83D\uDC1B", "\uD83C\uDFF9", "\uD83D\uDCDA",
        "\uD83C\uDF0A", "\uD83D\uDDDD", "\uD83C\uDFDB", "\uD83D\uDD2E", "\uD83D\uDC41", "\uD83C\uDF0C",
        "\u2728", "\u267E", "\uD83D\uDE80"
    )
    private val EternityMarkIcons: List<String> = listOf(
        "\uD83D\uDD25", "\uD83D\uDCA7", "\uD83C\uDF42", "\uD83C\uDF19", "\u2600",
        "\uD83D\uDC51", "\uD83E\uDEB6", "\u2764", "\uD83E\uDE90", "\uD83C\uDF1F"
    )

    fun iconFor(titleIndex: Int): String =
        TitleIcons[titleIndex.coerceIn(0, TitleIcons.size - 1)]

    fun eternityIcon(count: Int): String =
        if (count < 1) "" else EternityMarkIcons[minOf(count, EternityMarkIcons.size) - 1]

    /** Mark design for a count: 1..10 by index, 11+ reuse the 10th design. */
    fun eternityMarkFor(count: Int): EternityMark =
        EternityMarks[minOf(max(1, count), EternityMarks.size) - 1]

    fun levelFor(rawXp: Int): XpLevel {
        val xp = max(0, rawXp)
        if (xp < CAP_XP) {
            var title = Titles[0]
            var nextMin = CAP_XP
            for (i in Titles.indices) {
                if (xp >= Titles[i].minXp) {
                    title = Titles[i]
                    nextMin = if (i + 1 < Titles.size) Titles[i + 1].minXp else CAP_XP
                } else {
                    break
                }
            }
            // Last title: stars spread over its implicit span so
            // star thresholds match xpForStep exactly, while
            // xpToNext still counts to the 50,000 cap.
            val span = if (title.index == Titles.size - 1) {
                LAST_TITLE_SPAN_XP
            } else {
                max(1, nextMin - title.minXp)
            }
            val fraction = (xp - title.minXp).toDouble() / span.toDouble()
            val stars = minOf(5, 1 + (fraction * 5.0).toInt())
            return XpLevel(
                xp = xp,
                titleIndex = title.index,
                title = title,
                stars = stars,
                eternityMarks = 0,
                xpToNext = nextMin - xp,
                progress = fraction.coerceIn(0.0, 1.0),
                xpIntoStep = xp - title.minXp,
                xpStepTotal = span
            )
        }
        val over = xp - CAP_XP
        val marks = over / MARK_STEP_XP
        val intoMark = over % MARK_STEP_XP
        return XpLevel(
            xp = xp,
            titleIndex = Titles.size - 1,
            title = Titles[Titles.size - 1],
            stars = 5,
            eternityMarks = marks,
            xpToNext = MARK_STEP_XP - intoMark,
            progress = intoMark.toDouble() / MARK_STEP_XP.toDouble(),
            xpIntoStep = intoMark,
            xpStepTotal = MARK_STEP_XP
        )
    }

    /**
     * Total XP at which star step (title, star) is reached
     * (star-gate theme distribution, 2026-12-17). Entering a title
     * is star 1; each further 20% of the span to the next title is
     * +1 star — the same rule [levelFor] uses, so the threshold is
     * exact. The last title's implicit span is 12,500 XP, so its
     * star 5 lands exactly on the 50,000 cap.
     */
    fun xpForStep(titleIndex: Int, star: Int): Int {
        val title = Titles[titleIndex.coerceIn(0, Titles.size - 1)]
        val span = if (title.index < Titles.size - 1) {
            Titles[title.index + 1].minXp - title.minXp
        } else {
            LAST_TITLE_SPAN_XP
        }
        return title.minXp + (star.coerceIn(1, 5) - 1) * span / 5
    }

    /** XP for one unit from its word count. */
    fun xpForUnit(words: Int): Int = max(1, (max(0, words) + 1000) / 2000)

    /** Book-completion bonus from the book's own credited XP total. */
    fun bookBonus(bookXp: Int): Int = max(10, bookXp / 10)

    /** Fair old-rank -> minimum new XP (name-for-name; see spec §9). */
    fun oldRankToMinXp(oldRank: Int): Int = when (oldRank) {
        0 -> 0
        1 -> 100
        2 -> 300
        3 -> 1500
        4 -> 8000
        5 -> 12000
        6 -> 18000
        else -> 0
    }

    fun celebrationTier(from: XpLevel, to: XpLevel): CelebrationTier = when {
        to.eternityMarks > from.eternityMarks ->
            if (to.eternityMarks >= 10) CelebrationTier.ETERNITY_FINAL
            else CelebrationTier.ETERNITY
        to.titleIndex > from.titleIndex -> CelebrationTier.TITLE
        else -> CelebrationTier.STAR
    }

    private fun isCjk(c: Char): Boolean =
        c in '\u3400'..'\u4DBF' || c in '\u4E00'..'\u9FFF' ||
            c in '\u3040'..'\u30FF' || c in '\uAC00'..'\uD7AF'

    /** Word count of plain text (CJK chars count one each, see spec §2). */
    fun countWords(plainText: String): Int {
        var count = 0
        var inWord = false
        for (c in plainText) {
            when {
                isCjk(c) -> {
                    count++
                    inWord = false
                }
                c.isWhitespace() -> inWord = false
                !inWord -> {
                    count++
                    inWord = true
                }
            }
        }
        return count
    }

    /** Strip tags/scripts/styles and decode the common entities. */
    fun plainTextFromHtml(html: String): String {
        var out = html
        out = Regex("<script[\\s\\S]*?</script\\s*>", RegexOption.IGNORE_CASE).replace(out, " ")
        out = Regex("<style[\\s\\S]*?</style\\s*>", RegexOption.IGNORE_CASE).replace(out, " ")
        out = Regex("<[^>]+>").replace(out, " ")
        out = out.replace("&nbsp;", " ").replace("&amp;", "&")
            .replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&#39;", "'")
        return out
    }

    fun wordsFromHtml(html: String): Int = countWords(plainTextFromHtml(html))
}

/**
 * Per-book ledger of XP-credited units. Sequential reading collapses to a
 * single [upTo] int (units 0..upTo credited); jumped-to units live in
 * [extras]. [bookXp] is the sum of XP credited for that book (bonus base).
 * [smallCredited] holds the credited units that were under
 * [XpRank.BONUS_MIN_WORDS] words, so the bonus 90% can count qualifying
 * units only; it is empty for books credited without the exemption.
 * Format (device-local, book ids are UUIDs, so no separator collisions):
 * `id:upTo:extraCsv:bookXp;id:…|bonusId,bonusId` — lenient parse, bad
 * entries are skipped rather than failing the whole ledger. Entries with
 * a small-unit set append a 5th field (`:smallCsv`); entries without one
 * keep the old 4-field shape, so old backups still parse.
 */
class XpLedger {
    private data class BookLedger(
        var upTo: Int = -1,
        val extras: MutableSet<Int> = mutableSetOf(),
        var bookXp: Int = 0,
        val smallCredited: MutableSet<Int> = mutableSetOf()
    )

    private val books = mutableMapOf<String, BookLedger>()
    private val bonusAwarded = mutableSetOf<String>()

    fun isCredited(bookId: String, unit: Int): Boolean {
        val b = books[bookId] ?: return false
        return unit <= b.upTo || unit in b.extras
    }

    fun creditedCount(bookId: String): Int {
        val b = books[bookId] ?: return 0
        val base = if (b.upTo >= 0) b.upTo + 1 else 0
        return base + b.extras.count { it > b.upTo }
    }

    fun bookXp(bookId: String): Int = books[bookId]?.bookXp ?: 0

    /**
     * Total XP derivable from this ledger alone (anti-cheat): the sum of
     * every book's credited XP plus the finish bonus of every book that
     * earned one. The bonus is recomputed from the book's CURRENT bookXp
     * (the ledger stores the flag, not the amount): if units were credited
     * after the bonus was awarded, the recomputed bonus is slightly larger
     * than the awarded one — bounded (~10% of that book's XP), rare, and
     * only ever upward for a legitimate reader. See
     * backup-anti-cheat-design.md.
     */
    fun derivedTotal(): Int {
        var total = 0
        for ((id, b) in books) {
            total += b.bookXp
            if (id in bonusAwarded) total += XpRank.bookBonus(b.bookXp)
        }
        return total
    }

    /** Credited units that count toward the bonus 90% (small ones out). */
    fun creditedQualifyingCount(bookId: String): Int {
        val b = books[bookId] ?: return 0
        return creditedCount(bookId) -
            b.smallCredited.count { it <= b.upTo || it in b.extras }
    }

    fun isBonusAwarded(bookId: String): Boolean = bookId in bonusAwarded

    fun markBonusAwarded(bookId: String) {
        bonusAwarded += bookId
    }

    /** Returns false when the unit was already credited. */
    fun markCredited(bookId: String, unit: Int, xp: Int, isSmall: Boolean = false): Boolean {
        if (isCredited(bookId, unit)) return false
        val b = books.getOrPut(bookId) { BookLedger() }
        if (isSmall) b.smallCredited += unit
        if (unit == b.upTo + 1) {
            b.upTo = unit
            while (b.upTo + 1 in b.extras) {
                b.extras.remove(b.upTo + 1)
                b.upTo++
            }
        } else {
            b.extras += unit
        }
        b.bookXp += xp
        return true
    }

    /** Credited-unit count of one entry (range + extras above it). */
    private fun unitCount(b: BookLedger): Int =
        (if (b.upTo >= 0) b.upTo + 1 else 0) + b.extras.count { it > b.upTo }

    /** Units credited in BOTH entries (the merge overlap). */
    private fun overlapCount(a: BookLedger, b: BookLedger): Int {
        var overlap = if (a.upTo >= 0 && b.upTo >= 0) minOf(a.upTo, b.upTo) + 1 else 0
        overlap += a.extras.count { it > a.upTo && (it <= b.upTo || it in b.extras) }
        overlap += b.extras.count { it > b.upTo && it <= a.upTo && it !in a.extras }
        return overlap
    }

    /**
     * Merge one entry into another (used by [transfer] and by backup
     * restore): units union, bonus flag union. bookXp is the UNION
     * estimate, not max and not sum: per-unit XP is not stored, so
     * a sum would double-count units present in both entries, while
     * max silently dropped the XP of units read only on the other
     * device (different chapters on two devices, then a restore —
     * those units stayed marked credited but their XP vanished).
     * The distinct units of each side are valued at that side's own
     * average XP per credited unit; the result is clamped to
     * [max, sum], so it never over-awards beyond what both entries
     * together claim, and with no overlap it is exactly the sum.
     */
    private fun mergeEntryInto(target: BookLedger, source: BookLedger) {
        // Overlap/distinct must be measured BEFORE the union below
        // mutates target.
        val targetUnits = unitCount(target)
        val sourceUnits = unitCount(source)
        val overlap = overlapCount(target, source)
        val mergedXp = run {
            val lo = maxOf(target.bookXp, source.bookXp)
            val hi = target.bookXp + source.bookXp
            if (overlap == 0 || targetUnits == 0 || sourceUnits == 0) {
                hi.coerceAtLeast(lo)
            } else {
                val fromTarget = target.bookXp +
                    (sourceUnits - overlap).toDouble() * source.bookXp / sourceUnits
                val fromSource = source.bookXp +
                    (targetUnits - overlap).toDouble() * target.bookXp / targetUnits
                maxOf(fromTarget, fromSource).toInt().coerceIn(lo, hi)
            }
        }
        if (source.upTo > target.upTo) target.upTo = source.upTo
        target.smallCredited += source.smallCredited
        target.extras += source.extras
        target.extras.removeAll { it <= target.upTo }
        while (target.upTo + 1 in target.extras) {
            target.extras.remove(target.upTo + 1)
            target.upTo++
        }
        target.bookXp = mergedXp
    }

    /**
     * Re-key one book's ledger entry from [oldKey] to [newKey]
     * (UUID -> content key, see [XpStore]). Returns false when there
     * was nothing to move (no old entry, or keys already equal).
     * Idempotent: after a successful transfer the old key is gone,
     * so a second call finds nothing and does nothing.
     */
    fun transfer(oldKey: String, newKey: String): Boolean {
        if (oldKey == newKey) return false
        val old = books.remove(oldKey) ?: return false
        val wasBonus = oldKey in bonusAwarded
        if (wasBonus) bonusAwarded.remove(oldKey)
        val target = books.getOrPut(newKey) { BookLedger() }
        mergeEntryInto(target, old)
        if (wasBonus) bonusAwarded += newKey
        return true
    }

    /**
     * Merge another ledger's CONTENT-keyed entries into this one
     * (backup restore across devices): UUID-keyed entries are
     * device-local and are ignored, because a UUID from another
     * device never matches a book on this device. Content keys
     * (file SHA-256) are the same on every device for the same file.
     *
     * Phase 2 (ADR-4 / DB-01): entries whose content hash is in
     * [excludedContentHashes] are skipped entirely, including
     * their bonus flag — a restored backup must never resurrect
     * a private book's ledger, not even through the apply path.
     *
     * Anti-cheat anchor: when [allowedContentHashes] is supplied, only
     * entries whose content hash is in it are merged — a backup's
     * ledger entry for a book that is not on this device is refused
     * instead of merged. Returns how many entries the anchor refused.
     */
    fun mergeContentFrom(
        other: XpLedger,
        excludedContentHashes: Set<String> = emptySet(),
        allowedContentHashes: Set<String>? = null
    ): Int {
        var dropped = 0
        for ((key, entry) in other.books) {
            if (!isContentKey(key)) continue
            if (excludedContentHashes.isNotEmpty() &&
                key.drop(1) in excludedContentHashes
            ) continue
            if (allowedContentHashes != null &&
                key.drop(1) !in allowedContentHashes
            ) {
                dropped++
                continue
            }
            val target = books.getOrPut(key) { BookLedger() }
            mergeEntryInto(target, entry)
            if (key in other.bonusAwarded) bonusAwarded += key
        }
        return dropped
    }

    /**
     * Merge another ledger wholesale (used by [XpStore.selfHeal] to
     * restore the ledger from the guard's backup): units union, bonus
     * flag union, bookXp = union estimate — the same rule as
     * [mergeEntryInto], never a sum.
     */
    fun mergeAll(other: XpLedger) {
        for ((key, entry) in other.books) {
            val target = books.getOrPut(key) { BookLedger() }
            mergeEntryInto(target, entry)
            if (key in other.bonusAwarded) bonusAwarded += key
        }
    }

    fun isEmpty(): Boolean = books.isEmpty()

    /**
     * Anti-cheat cap, ported from XpLedger.ClampBookXp (Ali 2026-11-23):
     * at most 200 XP per credited unit (~400,000 words) — a backup
     * entry claiming more is cut down to the cap. Only the merge path
     * clamps; live credits are computed from real words and never pass
     * through here.
     *
     * The per-unit cap alone scaled with the CLAIMED upTo: a crafted
     * entry with upTo = 1,000,000 minted a 200M cap for one book.
     * Units counted toward the cap are now bounded and there is an
     * absolute per-book ceiling — 50,000 XP is far beyond any real
     * book (a 10M-word novel earns ~5,000; 10,000 comic pages ~10,000).
     */
    private fun clampBookXp(entry: BookLedger): Int {
        val units = unitCount(entry).coerceAtMost(MAX_CAPPED_UNITS)
        val cap = minOf(maxOf(1, units) * 200, MAX_BOOK_XP)
        return minOf(entry.bookXp, cap)
    }

    /**
     * Anchored merge with a pending side, ported from
     * XpLedger.MergeContentAnchored (Ali 2026-11-23): only content-keyed
     * entries merge, and only for books actually on this device
     * ([allowedContentHashes]); the rest are NOT dropped — they go to
     * [pendingOut] so they apply when their book is imported
     * ([XpStore.claimPending]). Excluded (private-book) hashes are
     * skipped entirely, never even pended. Returns how many entries
     * went pending.
     */
    fun mergeContentAnchored(
        other: XpLedger,
        allowedContentHashes: Set<String>?,
        pendingOut: XpLedger?,
        excludedContentHashes: Set<String> = emptySet()
    ): Int {
        var pending = 0
        for ((key, entry) in other.books) {
            if (!isContentKey(key)) continue
            if (excludedContentHashes.isNotEmpty() &&
                key.drop(1) in excludedContentHashes
            ) continue
            val clamped = BookLedger(
                entry.upTo,
                entry.extras.toMutableSet(),
                clampBookXp(entry),
                entry.smallCredited.toMutableSet()
            )
            val bonus = key in other.bonusAwarded
            val dest = if (allowedContentHashes != null &&
                key.drop(1) in allowedContentHashes
            ) this else pendingOut
            if (dest == null) continue
            if (dest !== this) pending++
            val target = dest.books.getOrPut(key) { BookLedger() }
            dest.mergeEntryInto(target, clamped)
            if (bonus) dest.bonusAwarded += key
        }
        return pending
    }

    /**
     * Serialize only the portable (content-keyed) entries, for backup.
     * Phase 2 (ADR-4 / DB-01): entries whose content hash is in
     * [excludedContentHashes] are left out, including their bonus
     * flag — the export of a private book's ledger is banned even
     * after the book itself was deleted (the caller supplies the
     * confidential deleted-private hash list for that case).
     */
    fun serializeContentOnly(
        excludedContentHashes: Set<String> = emptySet(),
        allowedContentHashes: Set<String>? = null
    ): String {
        val filtered = XpLedger()
        for ((key, entry) in books) {
            if (!isContentKey(key)) continue
            if (excludedContentHashes.isNotEmpty() &&
                key.drop(1) in excludedContentHashes
            ) continue
            // Fail-closed export: when the caller could not identify
            // every private book, only entries anchored to a known
            // non-private book may travel.
            if (allowedContentHashes != null &&
                key.drop(1) !in allowedContentHashes
            ) continue
            filtered.books[key] = BookLedger(
                entry.upTo, entry.extras.toMutableSet(), entry.bookXp,
                entry.smallCredited.toMutableSet()
            )
            if (key in bonusAwarded) filtered.bonusAwarded += key
        }
        return filtered.serialize()
    }

    /** Legacy migration: units 0..unitsRead-1 credited, 1 XP each. */
    fun setLegacy(bookId: String, unitsRead: Int, bookXpValue: Int, bonus: Boolean) {
        if (unitsRead <= 0) return
        val b = books.getOrPut(bookId) { BookLedger() }
        if (unitsRead - 1 > b.upTo) b.upTo = unitsRead - 1
        b.extras.removeAll { it <= b.upTo }
        if (bookXpValue > b.bookXp) b.bookXp = bookXpValue
        if (bonus) bonusAwarded += bookId
    }

    fun serialize(): String {
        val booksPart = books.entries.sortedBy { it.key }.joinToString(";") { (id, b) ->
            val extras = b.extras.sorted().joinToString(",")
            val base = "$id:${b.upTo}:$extras:${b.bookXp}"
            if (b.smallCredited.isEmpty()) base
            else base + ":" + b.smallCredited.sorted().joinToString(",")
        }
        return if (bonusAwarded.isEmpty()) booksPart
        else booksPart + "|" + bonusAwarded.sorted().joinToString(",")
    }

    companion object {
        /** Anti-cheat: units counted toward the per-unit XP cap. */
        const val MAX_CAPPED_UNITS = 10_000

        /** Anti-cheat: absolute XP ceiling for one book in a backup. */
        const val MAX_BOOK_XP = 50_000

        /**
         * Content key for a book: "h" + lowercase SHA-256 hex of the
         * stored file bytes. No separator characters (the ledger
         * format splits on `:`, `;`, `|`), so it can never collide
         * with a UUID key (which contains dashes) and parses cleanly.
         * The same file always yields the same key, on any device
         * and after any re-import — unlike the UUID assigned at
         * import, which is new every time.
         */
        fun contentKeyFor(hash: String): String = "h$hash"

        /** True for keys produced by [contentKeyFor] (65 chars: h + 64 hex). */
        fun isContentKey(key: String): Boolean =
            key.length == 65 && key[0] == 'h' &&
                key.drop(1).all { it in '0'..'9' || it in 'a'..'f' }

        fun parse(raw: String): XpLedger {
            val out = XpLedger()
            if (raw.isBlank()) return out
            val parts = raw.split("|", limit = 2)
            val booksPart = parts[0]
            if (booksPart.isNotBlank()) {
                for (entry in booksPart.split(";")) {
                    if (entry.isBlank()) continue
                    val fields = entry.split(":")
                    if (fields.size != 4 && fields.size != 5) continue
                    val id = fields[0]
                    if (id.isBlank()) continue
                    val upTo = fields[1].toIntOrNull() ?: continue
                    // Bounded sets: a crafted ledger must not turn
                    // one entry into an unbounded in-memory set.
                    val extras = fields[2].takeIf { it.isNotBlank() }
                        ?.split(",")?.take(MAX_CAPPED_UNITS * 10)
                        ?.mapNotNull { it.toIntOrNull() }
                        ?.filter { it >= 0 }?.toMutableSet() ?: mutableSetOf()
                    val bookXp = fields[3].toIntOrNull() ?: continue
                    val small = if (fields.size == 5) {
                        fields[4].takeIf { it.isNotBlank() }
                            ?.split(",")?.take(MAX_CAPPED_UNITS * 10)
                            ?.mapNotNull { it.toIntOrNull() }
                            ?.filter { it >= 0 }?.toMutableSet() ?: mutableSetOf()
                    } else mutableSetOf()
                    if (upTo < -1 || upTo > 1_000_000 || bookXp < 0) continue
                    val b = BookLedger(upTo.coerceIn(-1, 1_000_000), extras, bookXp, small)
                    b.extras.removeAll { it <= b.upTo }
                    b.smallCredited.removeAll { it !in b.extras && it > b.upTo }
                    out.books[id] = b
                }
            }
            if (parts.size > 1) {
                for (id in parts[1].split(",")) {
                    if (id.isNotBlank()) out.bonusAwarded += id
                }
            }
            return out
        }
    }
}

/**
 * In-session anti-cheat tracker: a unit only becomes creditable when the
 * reader LEAVES it (to another unit, or on reader close) after at least
 * [MIN_DWELL_MS] inside it. Fast flings and drawer jumps therefore earn
 * nothing for the units they skip through; [enter] returns the previous
 * unit only when its dwell qualified, otherwise it is silently dropped.
 */
class XpSessionTracker(private val clock: () -> Long = { System.currentTimeMillis() }) {
    companion object {
        const val MIN_DWELL_MS = 5_000L
    }

    private var current: Int? = null
    private var enteredMs: Long = 0L

    /** Returns the previous unit to credit (or null) when moving to [unit]. */
    fun enter(unit: Int): Int? {
        val now = clock()
        if (unit == current) return null
        val prev = current
        val prevEntered = enteredMs
        current = unit
        enteredMs = now
        if (prev == null) return null
        return if (now - prevEntered >= MIN_DWELL_MS) prev else null
    }

    /** Credit the current unit on reader close, if its dwell qualified. */
    fun flush(): Int? {
        val now = clock()
        val cur = current ?: return null
        current = null
        return if (now - enteredMs >= MIN_DWELL_MS) cur else null
    }
}

/** Result of crediting one unit (null = no XP: private, duplicate, invalid). */
data class XpCreditResult(
    val unitXp: Int,
    val bonusXp: Int,
    val totalXp: Int,
    val creditedUnits: Int
)

/**
 * Persistence for total XP + ledger + celebration state, on the existing
 * sync [RankPrefs] store (same cache pattern as MaxRank/SecretThemes).
 */
class XpStore(private val prefs: RankPrefs) {
    companion object {
        const val TOTAL_XP_KEY = "TotalXp"
        const val LEDGER_KEY = "XpLedger"
        const val MIGRATED_KEY = "XpMigrated"
        const val CELEBRATED_XP_KEY = "XpCelebratedXp"
        const val REKEYED_KEY = "XpRekeyed"
        const val RECOMPUTED_KEY = "XpRecomputedV1"
        const val PENDING_KEY = "XpPendingLedger"

        /**
         * One lock for every ledger read-modify-write in the process
         * (credits, transfers, backup merges, mass rekeying): without
         * it, two concurrent writers could each read the old ledger
         * and overwrite the other's credit or transfer. The lock is
         * held only for the in-memory read-modify-cache-write; the
         * DataStore persistence itself already runs in the background.
         */
        private val ledgerLock = Any()
    }

    /**
     * Total XP, guarded (Ali 2026-11-23): reading returns the max of the
     * stored number and the guard's peak, so a corrupt or rolled-back
     * prefs file can never lower the total; writing never stores below
     * the peak and notifies the guard. A drop (write below stored, or
     * stored below peak) is logged to the guard log.
     */
    var totalXp: Int
        get() = maxOf(storedTotalXp, XpGuard.peakValue)
        set(value) {
            val v = maxOf(0, value)
            val stored = storedTotalXp
            if (v < stored || stored < XpGuard.peakValue) {
                XpGuard.log("TotalXp write=$v stored=$stored peak=${XpGuard.peakValue}")
            }
            prefs.setString(TOTAL_XP_KEY, maxOf(v, XpGuard.peakValue).toString())
            XpGuard.noteTotal(v)
        }

    /** Stored total as written, without the guard peak (for heal logging). */
    private val storedTotalXp: Int
        get() = prefs.getString(TOTAL_XP_KEY, "0").toIntOrNull()?.coerceAtLeast(0) ?: 0

    var ledger: XpLedger
        get() = XpLedger.parse(prefs.getString(LEDGER_KEY, ""))
        set(value) {
            val s = value.serialize()
            prefs.setString(LEDGER_KEY, s)
            XpGuard.noteLedger(s)
        }

    var migrated: Boolean
        get() = prefs.getString(MIGRATED_KEY, "0") == "1"
        set(value) {
            prefs.setString(MIGRATED_KEY, if (value) "1" else "0")
        }

    /** One-time mass rekeying (see RankHook) has run. */
    var rekeyed: Boolean
        get() = prefs.getString(REKEYED_KEY, "0") == "1"
        set(value) {
            prefs.setString(REKEYED_KEY, if (value) "1" else "0")
        }

    /** One-time anti-cheat recompute (see RankHook) has run. */
    var recomputed: Boolean
        get() = prefs.getString(RECOMPUTED_KEY, "0") == "1"
        set(value) {
            prefs.setString(RECOMPUTED_KEY, if (value) "1" else "0")
        }

    /**
     * Re-key one book's ledger entry (UUID -> content key). Total XP
     * is untouched: only the per-unit record moves, so a book can
     * never gain or lose XP by being re-keyed.
     */
    fun transferLedger(oldKey: String, newKey: String): Boolean =
        synchronized(ledgerLock) {
            val led = ledger
            if (!led.transfer(oldKey, newKey)) return false
            ledger = led
            true
        }

    /** Merge a backup's content-keyed ledger into this device's ledger. */
    fun mergeContentLedger(serialized: String, excludedContentHashes: Set<String> = emptySet()) {
        if (serialized.isBlank()) return
        synchronized(ledgerLock) {
            val led = ledger
            led.mergeContentFrom(XpLedger.parse(serialized), excludedContentHashes)
            ledger = led
        }
    }

    /**
     * Merge a backup's content-keyed ledger, anchored to the library's
     * content hashes (anti-cheat): entries for books that are not on
     * this device are refused. Returns how many entries were refused.
     */
    fun mergeContentLedgerAnchored(
        serialized: String,
        allowedContentHashes: Set<String>,
        excludedContentHashes: Set<String> = emptySet()
    ): Int {
        if (serialized.isBlank()) return 0
        synchronized(ledgerLock) {
            val led = ledger
            val dropped = led.mergeContentFrom(
                XpLedger.parse(serialized), excludedContentHashes, allowedContentHashes
            )
            ledger = led
            return dropped
        }
    }

    /**
     * Backup restore, ported from XpStore.MergeBackupLedger (Ali
     * 2026-11-23): entries for books actually on this device merge
     * into the ledger; entries for absent books are NOT dropped — they
     * wait in the pending ledger ([PENDING_KEY]) until their book is
     * imported, when [claimPending] applies them. Per-entry XP is
     * capped at 200 per unit ([XpLedger.mergeContentAnchored]). A
     * backup's total is never accepted directly: only
     * [raiseTotalToLedger] raises the total, and only to what the
     * merged ledger derives. Returns how many entries went pending.
     */
    fun mergeBackupLedger(
        serialized: String,
        allowedContentHashes: Set<String>,
        excludedContentHashes: Set<String> = emptySet()
    ): Int {
        if (serialized.isBlank()) return 0
        synchronized(ledgerLock) {
            val led = ledger
            val pend = XpLedger.parse(prefs.getString(PENDING_KEY, ""))
            val pending = led.mergeContentAnchored(
                XpLedger.parse(serialized), allowedContentHashes, pend,
                excludedContentHashes
            )
            ledger = led
            prefs.setString(PENDING_KEY, pend.serialize())
            return pending
        }
    }

    /** True when a backup left XP entries waiting for their books. */
    val hasPending: Boolean
        get() = prefs.getString(PENDING_KEY, "").isNotEmpty()

    /**
     * A book that was added after a restore: its pending entries apply
     * now. Total XP only ever goes up ([raiseTotalToLedger]). Returns
     * the XP gained (0 when nothing was pending for the books on this
     * device).
     */
    fun claimPending(
        allowedContentHashes: Set<String>,
        excludedContentHashes: Set<String> = emptySet()
    ): Int {
        synchronized(ledgerLock) {
            val raw = prefs.getString(PENDING_KEY, "")
            if (raw.isEmpty()) return 0
            val pend = XpLedger.parse(raw)
            val led = ledger
            val before = led.derivedTotal()
            val stillPending = XpLedger()
            led.mergeContentAnchored(
                pend, allowedContentHashes, stillPending, excludedContentHashes
            )
            ledger = led
            prefs.setString(
                PENDING_KEY,
                if (stillPending.isEmpty()) "" else stillPending.serialize()
            )
            raiseTotalToLedger()
            return maxOf(0, led.derivedTotal() - before)
        }
    }

    /**
     * Total XP = max(current, derivable from the ledger). The backup
     * number is never accepted directly.
     */
    fun raiseTotalToLedger(): Int =
        synchronized(ledgerLock) {
            val derived = ledger.derivedTotal()
            if (derived > totalXp) totalXp = derived
            totalXp
        }

    /**
     * Award bonus XP that no book ledger derives — achievement tiers
     * and quest claims (see RankProgression.kt). The caller records
     * the unlock/claim first (ProgressionStore pays each id once) and
     * awards exactly the newly-paid amount, so this stays a plain
     * totalXp += amount under the ledger lock. Non-positive amounts
     * are a no-op. Returns the new total. Keeping the bonus inside
     * the anti-cheat floor (so a ledger recompute cannot erase it) is
     * the integrator's sync, via [ensureTotalAtLeast].
     */
    fun awardBonusXp(amount: Int): Int =
        synchronized(ledgerLock) {
            if (amount > 0) totalXp += amount
            totalXp
        }

    /**
     * Raise the total to at least [floor] (never lowers it) and
     * return the resulting total — the bonus-floor sync hook: after
     * any path that re-derives the total from the ledger, the caller
     * re-applies the recorded bonus floor through here.
     */
    fun ensureTotalAtLeast(floor: Int): Int =
        synchronized(ledgerLock) {
            if (floor > totalXp) totalXp = floor
            totalXp
        }

    /**
     * Startup self-heal, ported from XpStore.SelfHeal (Ali 2026-11-23):
     * when the main prefs lost anything, the guard's ledger backup heals
     * the ledger and the total is raised to max(stored, derived). Runs
     * under the ledger lock; never throws — callers run it in a
     * background coroutine at app start, after [RankPrefs.awaitLoaded].
     */
    fun selfHeal() {
        try {
            synchronized(ledgerLock) {
                val stored = storedTotalXp
                val backup = XpGuard.ledgerBackupValue
                val led = ledger
                if (backup.isNotEmpty()) {
                    val b = XpLedger.parse(backup)
                    val before = led.derivedTotal()
                    led.mergeAll(b)
                    if (led.derivedTotal() > before) {
                        XpGuard.log("ledger healed from backup: $before -> ${led.derivedTotal()}")
                        ledger = led
                    }
                }
                var total = totalXp
                val derived = ledger.derivedTotal()
                if (derived > total) total = derived
                if (total != stored) {
                    XpGuard.log("TotalXp healed: stored=$stored -> $total")
                    totalXp = total
                } else {
                    XpGuard.noteTotal(total)
                }
            }
        } catch (e: Exception) {
            XpGuard.log("SelfHeal failed: ${e.message}")
        }
    }

    /**
     * Anti-cheat recompute (see backup-anti-cheat-design.md): total XP is
     * derived from the ledger instead of trusting a stored number. When
     * this device went through the XP migration, the old-rank floor
     * (name-for-name, from the DERIVED rank only) is kept so a legitimate
     * migrated reader is never demoted; it can never preserve a forgery,
     * because the rank it derives from comes from real finished books.
     * celebratedXp is clamped so a lowered total never shows a phantom
     * celebration. Runs under the ledger lock so a concurrent credit
     * cannot land between the read and the write. Returns the new total.
     */
    fun recomputeTotalFromLedger(migrated: Boolean, rankForFloor: Int): Int =
        synchronized(ledgerLock) {
            val derived = ledger.derivedTotal()
            // The old-rank floor applies whether or not the XP
            // migration flag landed: rankForFloor is derived by the
            // caller from real finished-book evidence (and the
            // monotonic stored maxRank), never from a backup
            // manifest, so flooring on it cannot preserve a forgery
            // — while skipping it when `migrated` was lost demoted
            // a legitimate reader whose books were since deleted.
            val total = maxOf(derived, XpRank.oldRankToMinXp(rankForFloor))
            totalXp = total
            if (celebratedXp > total) celebratedXp = total
            total
        }

    /** Portable (content-keyed) ledger only, for backup export. */
    fun contentLedgerSerialized(excludedContentHashes: Set<String> = emptySet()): String =
        ledger.serializeContentOnly(excludedContentHashes)

    /**
     * Everything portable for backup export: the main ledger PLUS
     * the pending ledger. Pending entries (restored XP waiting for
     * a book not yet on this device) used to be left out, so
     * restoring on a fresh device and exporting again before
     * re-importing the books lost that XP for good. The two are
     * merged with the usual max rule, so a book present in both
     * (should not happen) is never double-counted. On restore the
     * combined ledger goes through the same anchored merge, which
     * re-pends whatever still has no book here.
     */
    fun exportableLedgerSerialized(
        excludedContentHashes: Set<String> = emptySet(),
        allowedContentHashes: Set<String>? = null
    ): String = synchronized(ledgerLock) {
        val combined = XpLedger.parse(
            ledger.serializeContentOnly(excludedContentHashes, allowedContentHashes)
        )
        val pendingRaw = prefs.getString(PENDING_KEY, "")
        if (pendingRaw.isNotEmpty()) {
            combined.mergeContentFrom(
                XpLedger.parse(
                    XpLedger.parse(pendingRaw)
                        .serializeContentOnly(excludedContentHashes, allowedContentHashes)
                )
            )
        }
        combined.serialize()
    }

    /** XP at the last celebration shown on the home screen (see spec §6). */
    var celebratedXp: Int
        get() = prefs.getString(CELEBRATED_XP_KEY, "0").toIntOrNull()?.coerceAtLeast(0) ?: 0
        set(value) {
            prefs.setString(CELEBRATED_XP_KEY, max(0, value).toString())
        }

    /**
     * Credit one unit. The book bonus is awarded the first time the book
     * counts as finished — last unit credited AND >= 90% of units
     * credited — whichever credit reaches that state (so a last unit read
     * early, before 90%, does not lose the bonus forever: the credit that
     * later pushes the book past 90% awards it).
     *
     * [qualifyingTotalUnits] / [lastQualifyingUnit] switch on the
     * small-unit exemption: when both are given (and the qualifying
     * total is positive), the 90% and the "finished" check count
     * qualifying units only, and units under [XpRank.BONUS_MIN_WORDS]
     * words are tracked as small instead of counting toward either
     * side. When they are absent, the old rule runs unchanged.
     */
    fun creditUnit(
        bookId: String,
        unit: Int,
        words: Int,
        totalUnits: Int,
        isPrivate: Boolean,
        qualifyingTotalUnits: Int? = null,
        lastQualifyingUnit: Int? = null
    ): XpCreditResult? {
        if (isPrivate || unit < 0 || totalUnits <= 0) return null
        val useExemption = qualifyingTotalUnits != null &&
            qualifyingTotalUnits > 0 && lastQualifyingUnit != null
        return synchronized(ledgerLock) {
            val led = ledger
            if (led.isCredited(bookId, unit)) return@synchronized null
            val unitXp = XpRank.xpForUnit(words)
            val isSmall = useExemption && words < XpRank.BONUS_MIN_WORDS
            if (!led.markCredited(bookId, unit, unitXp, isSmall)) return@synchronized null
            var bonus = 0
            val credited = led.creditedCount(bookId)
            val finished: Boolean
            val qualifies: Boolean
            if (useExemption) {
                finished = led.isCredited(bookId, lastQualifyingUnit!!)
                val creditedQualifying = led.creditedQualifyingCount(bookId)
                qualifies = creditedQualifying * 10 >= qualifyingTotalUnits!! * 9
            } else {
                finished = led.isCredited(bookId, totalUnits - 1)
                qualifies = credited * 10 >= totalUnits * 9
            }
            if (finished && !led.isBonusAwarded(bookId) && qualifies) {
                bonus = XpRank.bookBonus(led.bookXp(bookId))
                led.markBonusAwarded(bookId)
            }
            val newTotal = totalXp + unitXp + bonus
            // Pair write through the RankPrefs interface: the default
            // setXpState does the two plain writes (the old else
            // branch, fine for in-memory implementations), while
            // PrefsStoreRankPrefs overrides it with a single
            // DataStore transaction — so a process death between
            // the two writes can never leave the ledger saying
            // "credited" while the total missed the XP. XpStore
            // never checks which implementation it holds.
            // setXpState bypasses the totalXp/ledger setters, so the
            // guard is notified explicitly: the peak, the title and
            // the ledger backup all track live credits too.
            val serialized = led.serialize()
            prefs.setXpState(serialized, newTotal.toString())
            XpGuard.noteTotal(newTotal)
            XpGuard.noteLedger(serialized)
            // Daily/weekly sections quest counter: bumped here, on
            // the credit success path only, so it inherits every
            // credit rule for free — private books return above,
            // an already-credited unit returns null above, and
            // both readers (text + native) share this one site.
            // Same prefs store, so no new plumbing at call sites.
            ProgressionStore(prefs).bumpCounter(
                ProgressionStore.COUNTER_SECTIONS,
                ReadingStats.dateKey(java.util.Calendar.getInstance())
            )
            XpCreditResult(unitXp, bonus, newTotal, credited)
        }
    }
}

/**
 * Per-reader-session resolver from a book's import UUID to its
 * content key. The caller computes the file hash once (on the first
 * credit, on IO — never per unit, never on the main thread) and hands
 * it here; this class transfers the old UUID entry to the content
 * key BEFORE the first credit lands, then returns the same key for
 * every later credit in the session. If the hash cannot be computed,
 * the book keeps its UUID key (old behaviour, never a failure).
 * One instance per reader session: its cached key must never leak
 * across books.
 *
 * Phase 2 (ADR-3 / F2): the transfer is allowed ONLY when the
 * caller proves the UUID entry belongs to the same content as the
 * fresh hash — i.e. [storedHash] is null (no content was ever
 * recorded for this row) or equals [hash]. When the row carries a
 * DIFFERENT stored hash, the content really changed: the UUID
 * entry stays where it is (it belongs to the old content) and
 * the new content starts from zero under its own key. Callers
 * that do not know the stored hash pass null and keep the old
 * behaviour; both readers pass the row's stored hash.
 */
class XpContentKeyResolver(private val store: XpStore) {
    var key: String? = null
        private set
    var resolved: Boolean = false
        private set

    /**
     * Returns the credit key for [bookId]; [hash] is used only on
     * first call. [storedHash] is the row's recorded content hash
     * (null when unknown); the UUID→content transfer runs only
     * when it is null or equals [hash] (same-content proof).
     */
    fun resolve(bookId: String, hash: String?, storedHash: String? = null): String {
        if (!resolved) {
            val contentKey = hash?.let { XpLedger.contentKeyFor(it) }
            if (contentKey != null && contentKey != bookId &&
                (storedHash.isNullOrBlank() || storedHash == hash)
            ) {
                store.transferLedger(bookId, contentKey)
            }
            key = contentKey ?: bookId
            resolved = true
        }
        return key!!
    }
}
