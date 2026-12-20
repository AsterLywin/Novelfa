package com.novelfa.reader.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Document
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/**
 * One book's reading record: where the reader stopped, whether the book is
 * finished, favorite and shelved where. Records travel inside .novelfabak
 * backups (`records.json`, format v2) and live on-device in a small store,
 * so a book that is (re-)imported later — after a restore, an app
 * reinstall, or a plain delete + re-import — resumes where it left off.
 *
 * Identity is layered (strongest first):
 *  1. [sha256] of the EPUB file bytes — the exact same file.
 *  2. [epubId] — the OPF `dc:identifier` — the same publication from
 *     another source, where the bytes may differ.
 * The file name / title are display data only, never match keys (renames).
 *
 * PRIVATE books never get records: a backup file is not encrypted and a
 * locked shelf's titles must not leak into it.
 */
data class ReadingRecord(
    val sha256: String = "",
    val epubId: String = "",
    val title: String = "",
    val fileName: String = "",
    val chapterIndex: Int = 0,
    val totalChapters: Int = 0,
    val percent: Double = 0.0,
    val finished: Boolean = false,
    val favorite: Boolean = false,
    val collection: String? = null,
    /** Explicit five-state status key, "" = automatic. */
    val readingStatus: String = "",
    /** Epoch millis of the last reading activity (0 when unknown). */
    val updatedAt: Long = 0,
    /** Pin-to-top epoch millis; 0 = not pinned. */
    val pinnedAt: Long = 0,
    /**
     * Epoch millis when the pin state last changed — or, for an
     * unpinned live book, when that state was authoritatively
     * observed at capture/export (see [readingRecordFor]). This is
     * what lets an UNPIN win a merge: without it, [pinnedAt] = 0 is
     * indistinguishable from "never pinned" and the old sticky
     * merge resurrected every unpin from a stale orphan record.
     * 0 = unknown (records written before this field existed).
     */
    val pinnedUpdatedAt: Long = 0
) {
    fun toJson(): JSONObject = JSONObject()
        .put("sha256", sha256)
        .put("epubId", epubId)
        .put("title", title)
        .put("fileName", fileName)
        .put("chapter", chapterIndex)
        .put("chapters", totalChapters)
        .put("percent", percent)
        .put("finished", finished)
        .put("favorite", favorite)
        .put("collection", collection ?: JSONObject.NULL)
        .put("readingStatus", readingStatus)
        .put("updatedAt", updatedAt)
        .put("pinnedAt", pinnedAt)
        .put("pinnedUpdatedAt", pinnedUpdatedAt)

    /**
     * Same book as [other]. The content hash is the strong identity
     * and takes precedence: when BOTH records carry a hash, only the
     * hash decides — two different editions sharing one dc:identifier
     * (common with sloppy EPUBs) are different books and must not
     * inherit each other's position. The epubId only matches when at
     * least one side has no hash to contradict it.
     */
    fun sameBookAs(other: ReadingRecord): Boolean =
        if (sha256.isNotBlank() && other.sha256.isNotBlank()) {
            sha256 == other.sha256
        } else {
            epubId.isNotBlank() && epubId == other.epubId
        }

    companion object {
        private val SHA256_HEX = Regex("[0-9a-f]{64}")

        /** Lenient per-record parse; null when the record is unusable. */
        fun fromJson(o: JSONObject): ReadingRecord? {
            val sha = o.optString("sha256", "").lowercase()
                .takeIf { SHA256_HEX.matches(it) } ?: ""
            val epubId = o.optString("epubId", "").trim().take(256)
            if (sha.isBlank() && epubId.isBlank()) return null
            val chapters = o.optInt("chapters", 0).coerceIn(0, 100_000)
            val chapter = o.optInt("chapter", 0)
                .coerceIn(0, maxOf(0, chapters - 1).coerceAtLeast(0))
            val pinnedAt = o.optLong("pinnedAt", 0).coerceAtLeast(0)
            return ReadingRecord(
                sha256 = sha,
                epubId = epubId,
                title = o.optString("title", "").take(512),
                fileName = o.optString("fileName", "").take(256),
                chapterIndex = chapter,
                totalChapters = chapters,
                percent = o.optDouble("percent", 0.0).coerceIn(0.0, 100.0),
                finished = o.optBoolean("finished", false),
                favorite = o.optBoolean("favorite", false),
                collection = if (o.isNull("collection")) null
                else o.optString("collection", "").take(128).ifBlank { null },
                readingStatus = o.optString("readingStatus", "")
                    .takeIf { it in setOf("unread", "reading", "completed", "plan", "dropped") } ?: "",
                updatedAt = o.optLong("updatedAt", 0).coerceAtLeast(0),
                pinnedAt = pinnedAt,
                // Legacy records have no pin-change stamp: a pinned
                // one's stamp is its pin time; an unpinned one's is
                // unknown (0), so it can never clear a pin it may
                // simply predate.
                pinnedUpdatedAt = if (o.has("pinnedUpdatedAt")) {
                    o.optLong("pinnedUpdatedAt", 0).coerceAtLeast(0)
                } else {
                    pinnedAt
                }
            )
        }

        /**
         * Merge two records of the same book: the further-along reading
         * state wins (finished beats unfinished, then higher percent);
         * favorite and finished are sticky; identity keys are unioned so
         * the merged record matches by either key later.
         *
         * Pin state is NOT sticky: the record whose pin state changed
         * most recently ([pinnedUpdatedAt]; a pinned record's stamp is
         * at least its pin time) decides, so a deliberate unpin beats a
         * stale pinned orphan instead of being resurrected by it. Only
         * when neither side carries a usable stamp (legacy records)
         * does the old sticky rule apply. When both sides are pinned,
         * the earliest pin time is kept so merges never reshuffle
         * pinned order.
         *
         * [authoritativePin] marks [b] as the live library's current
         * state for a book that is present (backup export, capture on
         * remove): its pin state replaces [a]'s outright, whatever the
         * stamps say — a present book's pin/unpin is the truth, and an
         * orphan record must never override it.
         */
        fun merge(
            a: ReadingRecord,
            b: ReadingRecord,
            authoritativePin: Boolean = false
        ): ReadingRecord {
            val winner = when {
                a.finished != b.finished -> if (a.finished) a else b
                a.percent != b.percent -> if (a.percent > b.percent) a else b
                else -> if (a.updatedAt >= b.updatedAt) a else b
            }
            val loser = if (winner === a) b else a
            val aPinStamp = maxOf(a.pinnedUpdatedAt, a.pinnedAt)
            val bPinStamp = maxOf(b.pinnedUpdatedAt, b.pinnedAt)
            val mergedPinnedAt = when {
                authoritativePin -> b.pinnedAt
                aPinStamp != bPinStamp -> {
                    val pinWinner = if (aPinStamp > bPinStamp) a else b
                    if (pinWinner.pinnedAt > 0 && a.pinnedAt > 0 && b.pinnedAt > 0) {
                        minOf(a.pinnedAt, b.pinnedAt)
                    } else {
                        pinWinner.pinnedAt
                    }
                }
                // Equal/unknown stamps: legacy sticky rule.
                a.pinnedAt > 0 && b.pinnedAt > 0 -> minOf(a.pinnedAt, b.pinnedAt)
                else -> maxOf(a.pinnedAt, b.pinnedAt)
            }
            return winner.copy(
                sha256 = winner.sha256.ifBlank { loser.sha256 },
                epubId = winner.epubId.ifBlank { loser.epubId },
                title = winner.title.ifBlank { loser.title },
                fileName = winner.fileName.ifBlank { loser.fileName },
                finished = a.finished || b.finished,
                favorite = a.favorite || b.favorite,
                collection = winner.collection ?: loser.collection,
                readingStatus = winner.readingStatus.ifBlank { loser.readingStatus },
                updatedAt = maxOf(a.updatedAt, b.updatedAt),
                pinnedAt = mergedPinnedAt,
                // Keep the newest stamp either side knew, even when
                // the authoritative side's own stamp is older, so a
                // later merge against the same stale record cannot
                // flip the pin state back. An authoritative state
                // that disagrees with a same-or-newer-stamped stale
                // record is stamped one tick past it: at equal stamps
                // the legacy sticky rule would resurrect the pin.
                pinnedUpdatedAt = maxOf(aPinStamp, bPinStamp) +
                    if (authoritativePin && aPinStamp >= bPinStamp &&
                        (a.pinnedAt > 0) != (b.pinnedAt > 0)
                    ) {
                        1
                    } else {
                        0
                    }
            )
        }

        /** Serialize a record set (envelope versioned independently). */
        fun listToJson(records: List<ReadingRecord>): ByteArray {
            val root = JSONObject()
                .put("v", 1)
                .put("books", JSONArray().apply { records.forEach { put(it.toJson()) } })
            return root.toString().toByteArray(Charsets.UTF_8)
        }

        /** Lenient parse of the envelope; broken records are skipped. */
        fun listFromJson(bytes: ByteArray, maxRecords: Int = 10_000): List<ReadingRecord> {
            val root = try {
                JSONObject(String(bytes, Charsets.UTF_8))
            } catch (e: Exception) {
                return emptyList()
            }
            val arr = root.optJSONArray("books") ?: return emptyList()
            val out = mutableListOf<ReadingRecord>()
            val n = minOf(arr.length(), maxRecords)
            for (i in 0 until n) {
                val o = arr.optJSONObject(i) ?: continue
                fromJson(o)?.let { out += it }
            }
            return out
        }

        /**
         * Fold [incoming] into [base] by book identity (see [merge]).
         * [authoritativePin] is for incoming records built from books
         * present in the live library (backup export): their pin
         * state replaces any orphan's.
         */
        fun mergeAll(
            base: List<ReadingRecord>,
            incoming: List<ReadingRecord>,
            authoritativePin: Boolean = false
        ): List<ReadingRecord> {
            val out = base.toMutableList()
            for (rec in incoming) {
                val idx = out.indexOfFirst { it.sameBookAs(rec) }
                if (idx >= 0) {
                    out[idx] = merge(out[idx], rec, authoritativePin)
                } else {
                    out += rec
                }
            }
            return out
        }
    }
}

/** Build the record for a library book (never called for private books). */
internal fun readingRecordFor(book: BookEntity, sha256: String, epubId: String?): ReadingRecord =
    ReadingRecord(
        sha256 = sha256,
        epubId = epubId?.trim() ?: "",
        title = book.title,
        fileName = book.originalFileName ?: File(book.filePath).name,
        chapterIndex = book.lastChapterIndex,
        totalChapters = book.totalChapters,
        percent = progressPercent(book),
        finished = isCompleted(book),
        favorite = book.isFavorite,
        collection = book.collectionName,
        readingStatus = book.readingStatus,
        pinnedAt = book.pinnedAt ?: 0L,
        // A pinned book's pin-change stamp is its pin time. An
        // unpinned live book has no stored unpin time, so stamp the
        // observation itself: this record is built from the present
        // library (export / capture-on-remove), and "unpinned as of
        // now" is exactly the fact a stale pinned orphan must lose
        // to. The stamp is frozen into the record, so restoring an
        // old backup later still cannot clear a pin made after it.
        pinnedUpdatedAt = book.pinnedAt ?: System.currentTimeMillis(),
        updatedAt = parseInstantMillis(book.lastOpenedDate)
            ?: parseInstantMillis(book.dateAdded)
            ?: 0L
    )

private fun parseInstantMillis(text: String?): Long? {
    if (text.isNullOrBlank()) return null
    return try {
        Instant.parse(text).toEpochMilli()
    } catch (e: Exception) {
        null
    }
}

/**
 * The updated book when [record] adds anything (progress never regresses,
 * favorite/collection are only filled in, never cleared), else null.
 * A restored position also restores `lastOpenedDate` from the record when
 * the book has none — completion and percent both gate on it.
 */
internal fun applyRecordTo(book: BookEntity, record: ReadingRecord): BookEntity? {
    var b = book
    val total = if (book.totalChapters > 0) book.totalChapters else record.totalChapters
    if (total > 0) {
        if (b.totalChapters <= 0) {
            b = b.copy(totalChapters = total)
        }
        val target = when {
            record.finished -> total - 1
            record.totalChapters == total -> record.chapterIndex
            record.totalChapters > 0 ->
                Math.round(record.percent / 100.0 * total).toInt() - 1
            else -> record.chapterIndex
        }.coerceIn(0, total - 1)
        if (target > b.lastChapterIndex) {
            // A restored chapter has no text anchor (records store
            // chapter + percent, not li:tok): clear any stale anchor
            // from the previous chapter instead of landing in it.
            b = b.copy(lastChapterIndex = target, lastAnchor = null)
        }
        val needsOpened = record.finished || b.lastChapterIndex > book.lastChapterIndex
        if (needsOpened && b.lastOpenedDate.isNullOrEmpty()) {
            val ts = if (record.updatedAt > 0) {
                Instant.ofEpochMilli(record.updatedAt).toString()
            } else {
                // No timestamp in the record: fall back to the
                // book's own dateAdded, not now — a restored
                // book must not jump to the top of RECENT as
                // if it were just opened.
                b.dateAdded.takeIf { it.isNotBlank() }
                    ?: Instant.now().toString()
            }
            b = b.copy(lastOpenedDate = ts)
        }
    }
    if (record.favorite && !b.isFavorite) b = b.copy(isFavorite = true)
    if (record.pinnedAt > 0 && b.pinnedAt == null) {
        b = b.copy(pinnedAt = record.pinnedAt)
    } else if (record.pinnedAt == 0L && b.pinnedAt != null &&
        record.pinnedUpdatedAt > b.pinnedAt!!
    ) {
        // A deliberate unpin recorded after this book was pinned
        // (e.g. unpinned on the device the backup came from) clears
        // the pin. A legacy unpinned record has no stamp (0) and
        // never clears anything; a pin made after the record was
        // stamped is newer and survives.
        b = b.copy(pinnedAt = null)
    }
    if (b.collectionName.isNullOrBlank() && !record.collection.isNullOrBlank()) {
        b = b.copy(collectionName = record.collection)
    }
    if (b.readingStatus.isBlank() && record.readingStatus.isNotBlank()) {
        b = b.copy(readingStatus = record.readingStatus)
    }
    return if (b != book) b else null
}

/** Streaming SHA-256 of a file, lowercase hex (same as the backup format). */
fun sha256OfFile(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buf = ByteArray(64 * 1024)
        var zeroReads = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (n == 0) {
                // A stream returning 0 forever must not spin.
                if (++zeroReads > 10_000) {
                    throw java.io.IOException("stalled input stream: ${file.name}")
                }
                continue
            }
            zeroReads = 0
            digest.update(buf, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/**
 * The OPF `dc:identifier` of an EPUB file, read straight from the zip
 * (container.xml → rootfile → first identifier) with the same XXE
 * hardening as [com.novelfa.reader.parser.EpubParser]. Null on any
 * failure — the identifier is a fallback key, never load-bearing.
 */
internal fun readEpubIdentifier(epubFile: File): String? = try {
    ZipFile(epubFile).use { zip ->
        fun entryBytes(name: String, cap: Long): ByteArray? {
            val entry = zip.getEntry(name)
                ?: zip.entries().asSequence()
                    .firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?: return null
            if (entry.size > cap) return null
            return zip.getInputStream(entry).use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(32 * 1024)
                var total = 0L
                var zeroReads = 0
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n == 0) {
                        if (++zeroReads > 10_000) return null
                        continue
                    }
                    zeroReads = 0
                    total += n
                    if (total > cap) return null
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        }

        fun parseXml(bytes: ByteArray): Document? {
            val dbf = DocumentBuilderFactory.newInstance().apply {
                runCatching { isNamespaceAware = true }
                runCatching {
                    setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                }
                runCatching {
                    setFeature("http://xml.org/sax/features/external-general-entities", false)
                }
                runCatching {
                    setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                }
                runCatching { isXIncludeAware = false }
                runCatching { isExpandEntityReferences = false }
            }
            return try {
                dbf.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
            } catch (e: Exception) {
                null
            }
        }

        val container = entryBytes("META-INF/container.xml", 1024 * 1024)
            ?.let { parseXml(it) } ?: return null
        val rootfiles = container.getElementsByTagName("rootfile")
        var opfPath: String? = null
        for (i in 0 until rootfiles.length) {
            val p = rootfiles.item(i).attributes
                ?.getNamedItem("full-path")?.nodeValue?.trim()
            if (!p.isNullOrEmpty()) {
                opfPath = p
                break
            }
        }
        val opf = entryBytes(opfPath ?: return null, 10L * 1024 * 1024)
            ?.let { parseXml(it) } ?: return null
        val ids = opf.getElementsByTagNameNS("http://purl.org/dc/elements/1.1/", "identifier")
        var fallback: String? = null
        for (i in 0 until ids.length) {
            val text = ids.item(i).textContent?.trim()
            if (!text.isNullOrEmpty()) {
                // Prefer a URN/UUID-looking identifier over a bare number
                // (some books list an ISBN first and the UUID second).
                if (text.contains(':') || text.contains('-') && text.length >= 32) {
                    return text.take(256)
                }
                if (fallback == null) fallback = text
            }
        }
        fallback?.take(256)
    }
} catch (e: Exception) {
    null
}

/**
 * Phase 2 (ADR-4 / DB-01): drop every record that identifies a
 * private book — by content hash or by EPUB identifier — from a
 * record set about to be exported or merged from a backup. The
 * caller supplies the private hashes (current private books'
 * content hashes + the confidential deleted-private hash list)
 * and the private EPUB identifiers; matching is by either key,
 * mirroring [ReadingRecord.sameBookAs]. Pure, unit-testable.
 */
internal fun filterPrivateRecords(
    records: List<ReadingRecord>,
    privateHashes: Set<String>,
    privateEpubIds: Set<String>
): List<ReadingRecord> {
    if (privateHashes.isEmpty() && privateEpubIds.isEmpty()) return records
    return records.filter { rec ->
        (rec.sha256.isBlank() || rec.sha256 !in privateHashes) &&
            (rec.epubId.isBlank() || rec.epubId !in privateEpubIds)
    }
}

/**
 * On-device store of reading records for books NOT currently in the
 * library (orphans from restores and deletions). Library books' records
 * are always rebuilt from the DB at export time; the store only carries
 * records across the gaps. Backed by one small JSON file in filesDir.
 *
 * Phase 2 (DB-02): this store is a process-wide singleton — every
 * caller MUST use [getInstance]. Two instances used to mean two
 * in-memory caches over one file, so a write through one instance
 * was invisible to (and then overwritten by) the other. Writes are
 * atomic (temp file + rename in the same directory), and a file
 * that is not even valid JSON is quarantined to
 * `reading_records.json.corrupt` instead of silently discarding
 * every record it held.
 */
class ReadingRecordStore(context: Context) {
    companion object {
        private const val TAG = "ReadingRecords"
        @Volatile
        private var instance: ReadingRecordStore? = null

        /**
         * The single process-wide store. The application context is
         * held (never an Activity) so the singleton cannot leak one.
         */
        fun getInstance(context: Context): ReadingRecordStore {
            return instance ?: synchronized(this) {
                instance ?: ReadingRecordStore(context.applicationContext)
                    .also { instance = it }
            }
        }

        /**
         * Test-only: drop the singleton so the next [getInstance]
         * re-reads from disk. Instrumented tests call this in
         * cleanup because the singleton's cache would otherwise
         * survive file deletion between tests. Never called in
         * production code.
         */
        fun resetInstanceForTests() {
            synchronized(this) { instance = null }
        }
    }

    private val file = File(context.filesDir, "reading_records.json")
    private val tmpFile = File(context.filesDir, "reading_records.json.tmp")
    private val corruptFile = File(context.filesDir, "reading_records.json.corrupt")
    private val lock = Any()
    private var cache: MutableList<ReadingRecord>? = null

    /**
     * The loaded records, or null when the file exists but could
     * not be read (transient IO error, or corruption whose
     * quarantine rename failed). Null is NOT an empty store:
     * callers must not mutate or persist on top of it, because
     * persisting the empty stand-in would overwrite a good file
     * with nothing. The failure is not cached, so the next call
     * retries the read.
     */
    private fun loadedOrNull(): MutableList<ReadingRecord>? {
        cache?.let { return it }
        if (!file.isFile) {
            val empty = mutableListOf<ReadingRecord>()
            cache = empty
            return empty
        }
        val bytes = try {
            file.readBytes()
        } catch (e: Exception) {
            DiagLog.w(TAG, "Failed to read reading_records.json; not overwriting it", e)
            return null
        }
        // A file that is not even valid JSON is corruption,
        // not an empty store: quarantine it (keeping the
        // evidence) instead of silently dropping every
        // record it held. A valid envelope with no books
        // is still just an empty store.
        val validJson = try {
            JSONObject(String(bytes, Charsets.UTF_8))
            true
        } catch (e: Exception) {
            false
        }
        if (!validJson && bytes.isNotEmpty()) {
            DiagLog.w(
                TAG,
                "reading_records.json is not valid JSON; " +
                    "quarantining to ${corruptFile.name} and starting empty"
            )
            val quarantined = runCatching {
                if (corruptFile.exists()) corruptFile.delete()
                file.renameTo(corruptFile)
            }.getOrDefault(false)
            if (!quarantined) return null // keep the evidence untouched
            val empty = mutableListOf<ReadingRecord>()
            cache = empty
            return empty
        }
        val list = ReadingRecord.listFromJson(bytes).toMutableList()
        cache = list
        return list
    }

    private fun persist() {
        // Never publish over a file we failed to read.
        val current = cache ?: return
        try {
            // Atomic publish: a crash mid-write leaves either the
            // old file or the new one, never a torn half-file.
            // fsync before the rename so the renamed file is durable,
            // not just buffered.
            java.io.FileOutputStream(tmpFile).use { out ->
                out.write(ReadingRecord.listToJson(current))
                out.fd.sync()
            }
            if (!tmpFile.renameTo(file)) {
                // Same-directory rename should not fail; fall
                // back to a direct write rather than losing the
                // update, and drop the temp file.
                runCatching { tmpFile.delete() }
                file.writeBytes(ReadingRecord.listToJson(current))
            }
        } catch (e: Exception) {
            // A failed store write only loses orphan records — never fatal.
            DiagLog.w(TAG, "Failed to persist reading records", e)
        }
    }

    fun all(): List<ReadingRecord> = synchronized(lock) { loadedOrNull()?.toList() ?: emptyList() }

    fun isEmpty(): Boolean = synchronized(lock) { loadedOrNull()?.isEmpty() ?: true }

    /** Exact-key lookup: sha256 first, then epubId. */
    fun find(sha256: String, epubId: String?): ReadingRecord? = synchronized(lock) {
        val list = loadedOrNull() ?: return@synchronized null
        if (sha256.isNotBlank()) {
            list.firstOrNull { it.sha256.isNotBlank() && it.sha256 == sha256 }
                ?.let { return@synchronized it }
        }
        if (!epubId.isNullOrBlank()) {
            // Hash precedence (see sameBookAs): the epubId fallback
            // must not hand back a record whose hash contradicts
            // the file being looked up — that is a different
            // edition sharing the identifier. Records with no
            // hash, or the same hash, may still match by epubId.
            list.firstOrNull {
                it.epubId.isNotBlank() && it.epubId == epubId &&
                    (sha256.isBlank() || it.sha256.isBlank() || it.sha256 == sha256)
            }?.let { return@synchronized it }
        }
        null
    }

    /**
     * Insert or merge one record. [authoritativePin] is for a record
     * captured from a book still present in the library (capture on
     * remove): its pin state replaces any stale orphan's, so an
     * unpinned book stays unpinned when it is re-imported.
     */
    fun upsert(record: ReadingRecord, authoritativePin: Boolean = false) {
        synchronized(lock) {
            val list = loadedOrNull() ?: return // unreadable file: keep it, drop this write
            val idx = list.indexOfFirst { it.sameBookAs(record) }
            if (idx >= 0) {
                list[idx] = ReadingRecord.merge(list[idx], record, authoritativePin)
            } else {
                list += record
            }
            persist()
        }
    }

    /** Merge a whole set (e.g. from a restored backup). */
    fun mergeAll(incoming: List<ReadingRecord>, authoritativePin: Boolean = false) {
        if (incoming.isEmpty()) return
        synchronized(lock) {
            val base = loadedOrNull() ?: return // unreadable file: keep it, drop this merge
            cache = ReadingRecord.mergeAll(base, incoming, authoritativePin).toMutableList()
            persist()
        }
    }

    /**
     * Phase 2 (ADR-4 / DB-01): remove every record identifying a
     * book by any of [hashes] or [epubIds] — the purge that runs
     * when a book is privatized or a private book is deleted, so
     * no orphan of it can leak into a later backup. Returns true
     * when at least one record was removed. Idempotent: removing
     * nothing is a silent no-op.
     */
    fun removeMatching(hashes: Set<String>, epubIds: Set<String>): Boolean {
        if (hashes.isEmpty() && epubIds.isEmpty()) return false
        synchronized(lock) {
            val list = loadedOrNull() ?: return false
            val before = list.size
            list.removeAll { rec ->
                (rec.sha256.isNotBlank() && rec.sha256 in hashes) ||
                    (rec.epubId.isNotBlank() && rec.epubId in epubIds)
            }
            if (list.size == before) return false
            persist()
            return true
        }
    }
}
