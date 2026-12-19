package com.novelfa.reader.data

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import com.novelfa.reader.domain.ProgressionStore
import com.novelfa.reader.domain.Quests
import com.novelfa.reader.domain.RankService
import com.novelfa.reader.domain.ReadingStats
import com.novelfa.reader.domain.XpRank
import com.novelfa.reader.domain.XpStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Why a backup file was rejected (mapped to localized strings in the UI). */
enum class BackupError {
    NOT_A_BACKUP, TOO_NEW, CORRUPT, FONT_INVALID, IMAGE_INVALID, TOO_LARGE, UNREADABLE
}

sealed interface InspectResult {
    data class Ok(val preview: BackupPreview) : InspectResult
    data class Failed(val error: BackupError) : InspectResult
}

/** One validated font payload inside a backup (bytes live in [file]). */
data class BackupFont(
    val zipPath: String,
    val displayName: String,
    val familyName: String,
    val originalFileName: String,
    val sha256: String,
    val file: File
)

/**
 * A fully validated backup, ready to show in the confirm dialog and apply.
 * Nothing has been applied yet. Payload bytes live in [payloadDir] (app
 * cache); call [BackupService.discard] when the preview is abandoned.
 */
data class BackupPreview(
    val createdAt: String,
    val platform: String,
    val appVersion: String,
    val profileName: String,
    val maxRank: Int,
    val finishedBooks: Int,
    /** XP total carried by the backup (-1 = old backup without XP). */
    val totalXp: Int = -1,
    /** Portable (content-keyed) XP ledger ("" = old backup without it). */
    val xpLedger: String = "",
    /** Per-day reading seconds ("date:sec,...", "" = old backup). */
    val readingHistory: String = "",
    val secretThemes: List<String>,
    /** Grandfathered pre-star-gate theme ids (empty = old backup). */
    val grandfatheredThemes: List<String> = emptyList(),
    /** Unlocked achievement tier ids "def:tier" (empty = old backup). */
    val achievements: List<String> = emptyList(),
    /** Claimed quest ids "quest@period" (empty = old backup). */
    val claimedQuests: List<String> = emptyList(),
    /** Lifetime reading minutes (0 = old backup); monotonic merge. */
    val lifetimeReadingMinutes: Int = 0,
    val avatar: File?,
    val fonts: List<BackupFont>,
    /** Reading records carried by a format-v2 backup (empty for v1). */
    val records: List<ReadingRecord> = emptyList(),
    val payloadDir: File
)

data class BackupApplyResult(
    val fontsAdded: Int,
    val fontsSkipped: Int,
    val fontsFailed: Int,
    val avatarApplied: Boolean,
    /** Effective rank index before the merge (for the result dialog). */
    val rankBefore: Int,
    /** Effective rank index after the merge. */
    val rankAfter: Int,
    /** Effective finished-books count before the merge. */
    val finishedBefore: Int,
    /** Finished-books count carried by the backup itself. */
    val finishedAdded: Int,
    /** Merged total: [finishedBefore] + [finishedAdded]. */
    val finishedTotal: Int,
    /** Library books whose reading state was updated from a record. */
    val recordsApplied: Int = 0,
    /** Records kept in the store for books not (yet) in the library. */
    val recordsKept: Int = 0,
    /** Ledger entries kept pending for books not (yet) in the library. */
    val ledgerPending: Int = 0
)

/**
 * Backup export / inspect / restore for the portable `.novelfabak` format
 * (spec: Novelfa-Backup-Plan.md — the format is shared byte-for-byte with
 * the Windows app; do not change field names, the integrity algorithm or
 * the validation rules without bumping formatVersion on both platforms).
 *
 * Contents: user-added fonts only (never the bundled ones), the profile
 * avatar, profile name, MaxRank, secret-unlocked themes and the lifetime
 * finished-books count (as the FinishedBooksRestored floor). Since format
 * v2 the backup also carries per-book READING RECORDS (records.json) for
 * non-private books — identity + reading position only, so a re-imported
 * book resumes where it stopped. The books themselves, covers, the
 * library DB and the PIN hash are NEVER included.
 *
 * Validation proves "an intact, untampered Novelfa backup" (schema + magic
 * + per-file SHA-256 + a whole-payload integrity checksum). There is no
 * shared secret between the apps, so this detects corruption/tampering,
 * not a determined forger — same note as the plan.
 */
class BackupService(
    private val context: Context,
    private val prefs: PrefsStore,
    private val dao: BookDao,
    private val rankPrefs: PrefsStoreRankPrefs
) {
    private val fontStore = FontStore(context)

    companion object {
        const val FORMAT_ID = "novelfa-backup"
        const val FORMAT_VERSION = 2

        // Validation caps (plan §5).
        const val MAX_TOTAL_BYTES = 120L * 1024 * 1024
        const val MAX_FONT_BYTES = 25L * 1024 * 1024
        const val MAX_AVATAR_BYTES = 15L * 1024 * 1024
        // The XP ledger rides inside the manifest (~75 bytes per
        // book), so the old 64KB cap made a backup unrestorable
        // past roughly 900 books — the app rejected its own file.
        // 4MB covers ~50k ledger entries plus 200 font metas, and
        // export enforces the same caps it validates (below), so
        // an exported backup always restores.
        const val MAX_MANIFEST_BYTES = 4L * 1024 * 1024
        const val MAX_XP_LEDGER_CHARS = 3_500_000
        const val MAX_FONTS = 200
        const val MAX_FINISHED_BOOKS = 100000
        const val MAX_RECORDS_BYTES = 16L * 1024 * 1024
        const val MAX_RECORDS = 10_000

        private val AVATAR_NAME = Regex("avatar\\.(jpg|jpeg|png|gif|bmp|webp)", RegexOption.IGNORE_CASE)
        private val FONT_NAME = Regex("fonts/[A-Za-z0-9_\\-]+\\.(ttf|otf)", RegexOption.IGNORE_CASE)
        private val SHA256_HEX = Regex("[0-9a-fA-F]{64}")
        private val SECRET_ID = Regex("[A-Za-z0-9_\\-]{1,64}")
        // Progression ids: "def:tier" and "quest@yyyy-MM-dd".
        private val ACHIEVEMENT_ID = Regex("[a-z_]{1,32}:[0-9]{1,2}")
        private val CLAIM_ID = Regex("[a-z0-9_]{1,48}@[0-9]{4}-[0-9]{2}-[0-9]{2}")
        // ~27 years of daily+weekly claims; a longer list is forged.
        const val MAX_CLAIMED_QUESTS = 20_000

        fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }

        /**
         * Whole-backup integrity (plan §3.3 — must match the Windows app
         * byte-for-byte): one `<path>:<sha256>` line per payload file using
         * the COMPUTED lowercase hashes, sorted by path, plus a final
         * `profile:` line; joined with "\n", no trailing newline.
         */
        fun computeIntegrity(
            pathHashes: Map<String, String>,
            profileName: String,
            maxRank: Int,
            finishedBooks: Int,
            secretThemes: List<String>
        ): String {
            val lines = pathHashes.entries
                .sortedBy { it.key }
                .map { "${it.key}:${it.value}" }
                .toMutableList()
            val secrets = secretThemes.sorted().joinToString(",")
            lines += "profile:$profileName|$maxRank|$finishedBooks|$secrets"
            return sha256Hex(lines.joinToString("\n").toByteArray(Charsets.UTF_8))
        }

        /**
         * Font magic bytes (plan §5.8): TTF 00 01 00 00 / 'true' / 'typ1',
         * TTC 'ttcf', OTF 'OTTO'.
         */
        fun isFontMagic(header: ByteArray): Boolean {
            if (header.size < 4) return false
            if (header[0] == 0.toByte() && header[1] == 1.toByte() &&
                header[2] == 0.toByte() && header[3] == 0.toByte()
            ) return true
            val s = String(header, 0, 4, Charsets.US_ASCII)
            return s == "true" || s == "typ1" || s == "ttcf" || s == "OTTO"
        }

        /**
         * A stored-file base name for a restored font, Android importFont
         * rules (no separators/traversal/markup). Falls back through
         * displayName → familyName → original name → "font".
         */
        fun fontBaseName(displayName: String, familyName: String, originalFileName: String): String {
            val candidates = listOf(
                displayName,
                familyName,
                originalFileName.substringBeforeLast('.')
            )
            for (c in candidates) {
                val clean = c.trim()
                if (clean.isNotEmpty() && clean.length <= 60 && !clean.startsWith(".") &&
                    !clean.contains('/') && !clean.contains('\\') && !clean.contains("..") &&
                    !clean.contains('<') && !clean.contains('>')
                ) {
                    return clean
                }
            }
            return "font"
        }
    }

    // ------------------------------------------------------------------
    // Export
    // ------------------------------------------------------------------

    /** Names of the fonts bundled in assets/fonts (never backed up). */
    private fun bundledFontNames(): Set<String> =
        try {
            context.assets.list("fonts")?.toSet()
        } catch (e: Exception) {
            null
        } ?: setOf("Vazirmatn-Regular.ttf", "Vazirmatn-Bold.ttf", "B Koodak Bold_0.ttf")

    private fun appVersion(): String = try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            var zeroReads = 0
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (n == 0) {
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
     * Phase 2 (ADR-4 / DB-01): everything identifying private
     * content for backup filtering. Hashes: current private books'
     * recorded content hashes AND live file hashes when the file
     * is directly readable (a book whose row hash is still null
     * can still carry content-keyed ledger entries from reader
     * credits), plus the confidential deleted-private hash list.
     * EPUB identifiers: for records of a file whose bytes changed
     * since the record was captured (the hash no longer matches,
     * but the publication is the same). Best-effort: an
     * unreadable file simply contributes nothing, and a failure
     * here must never fail the backup itself.
     */
    private suspend fun privateContentKeys(): PrivateContentKeys {
        val hashes = mutableSetOf<String>()
        val epubIds = mutableSetOf<String>()
        // Fail closed: if the library cannot even be read, we
        // cannot know what is private — abort instead of exporting
        // or merging unfiltered (the old code returned an empty
        // filter and leaked).
        val books = dao.allBooks().first()
        var complete = true
        for (book in books) {
            if (!book.isPrivate) continue
            var identified = false
            book.contentHash?.takeIf { it.isNotBlank() }?.let {
                hashes += it
                identified = true
            }
            val direct = File(book.filePath)
            val f = when {
                direct.isFile -> direct
                book.isInPlace() -> try {
                    InPlaceSource.resolve(context, book)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }?.takeIf { it.isFile }
                else -> null
            }
            if (f != null) {
                try {
                    sha256Of(f)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }?.let {
                    hashes += it
                    identified = true
                }
                runCatching { readEpubIdentifier(f) }.getOrNull()?.let { epubIds += it }
            }
            // A private book we cannot identify by hash might still
            // own orphan records / ledger entries we cannot filter.
            if (!identified) complete = false
        }
        val deletedPrivate = try {
            prefs.privateContentHashesNow()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (deletedPrivate == null) complete = false else hashes += deletedPrivate
        return PrivateContentKeys(hashes, epubIds, complete)
    }

    /**
     * Content hashes of the non-private books actually on this device
     * (anti-cheat anchor for the restored ledger): the stored
     * contentHash when present, else the SHA-256 of the resolved file
     * (same resolve as the records merge: direct file, else the
     * in-place source). A book whose file cannot be resolved contributes
     * nothing — its ledger entries are refused until the book is
     * re-imported and the backup is restored again.
     */
    private suspend fun libraryContentHashes(): Set<String> {
        val hashes = mutableSetOf<String>()
        val books = dao.allBooks().first()
        for (book in books) {
            if (book.isPrivate) continue
            val stored = book.contentHash?.takeIf { it.isNotBlank() }
            if (stored != null) {
                hashes += stored
                continue
            }
            val direct = File(book.filePath)
            val f = if (direct.isFile) direct
                else if (book.isInPlace()) try {
                    InPlaceSource.resolve(context, book)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }?.takeIf { it.isFile }
                else null
            if (f != null) {
                try {
                    sha256Of(f)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }?.let { hashes += it }
            }
        }
        return hashes
    }

    /**
     * Private-content keys for backup filtering (see
     * [privateContentKeys]). [complete] is false when some private
     * book (or the deleted-private list) could not be identified:
     * callers then fail closed — orphan records are dropped and
     * only ledger entries anchored to known non-private books move.
     */
    private data class PrivateContentKeys(
        val hashes: Set<String>,
        val epubIds: Set<String>,
        val complete: Boolean = true
    )

    /**
     * Writes the backup; returns how many library books were
     * skipped because their file could not be read (their records
     * are missing from this backup — reported, never silent).
     * Throws instead of writing a file restore would reject.
     */
    suspend fun exportBackup(out: OutputStream): Int = withContext(Dispatchers.IO) {
        // --- collect payload ---
        val bundled = bundledFontNames()
        val seenHashes = mutableSetOf<String>()
        val fontFiles = mutableListOf<File>()
        for (f in fontStore.list()) {
            val ext = f.extension.lowercase()
            if (ext != "ttf" && ext != "otf") continue
            if (bundled.contains(f.name)) continue
            fontFiles += f
        }
        val avatarPath = prefs.avatarPath.first()
        val avatarFile = avatarPath.takeIf { it.isNotBlank() }
            ?.let { File(it) }
            ?.takeIf { it.isFile }

        // --- hash everything first (manifest needs the hashes) ---
        data class Payload(val zipPath: String, val src: File, val sha: String)
        val payloads = mutableListOf<Payload>()
        val pathHashes = mutableMapOf<String, String>()
        var avatarIncluded = false
        var payloadBytes = 0L
        if (avatarFile != null && avatarFile.length() <= MAX_AVATAR_BYTES) {
            val ext = avatarFile.extension.lowercase().ifBlank { "jpg" }
            val zp = "avatar.$ext"
            if (AVATAR_NAME.matches(zp)) {
                payloadBytes += avatarFile.length()
                val sha = sha256Of(avatarFile)
                payloads += Payload(zp, avatarFile, sha)
                pathHashes[zp] = sha
                avatarIncluded = true
            }
        }
        var fontIndex = 0
        val fontMeta = mutableListOf<JSONObject>()
        for (f in fontFiles.sortedBy { it.name.lowercase() }) {
            // Enforce the same caps inspectBackup validates, so an
            // exported backup always restores: per-font size, font
            // count and total payload. Oversize/overflow fonts are
            // skipped (logged), never written unrestorably.
            if (fontMeta.size >= MAX_FONTS || f.length() > MAX_FONT_BYTES ||
                payloadBytes + f.length() > MAX_TOTAL_BYTES
            ) {
                DiagLog.w("NovelfaBackup", "export skipped font ${f.name} (restore cap)")
                continue
            }
            val sha = try {
                sha256Of(f)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: continue
            if (!seenHashes.add(sha)) continue // same font twice on disk -> once in backup
            payloadBytes += f.length()
            fontIndex++
            val zp = "fonts/%03d.%s".format(Locale.US, fontIndex, f.extension.lowercase())
            payloads += Payload(zp, f, sha)
            pathHashes[zp] = sha
            fontMeta += JSONObject()
                .put("file", zp)
                .put("displayName", fontDisplayName(f.name))
                // Android has no public API for a font file's internal
                // family name; the file base name is the best available
                // value (Windows re-reads the real family from the file
                // on restore and prefers it, per plan §6).
                .put("familyName", f.nameWithoutExtension)
                .put("originalFileName", f.name)
                .put("sha256", sha)
                .put("bytes", f.length())
        }

        // --- reading records (format v2) ---
        // The live library's non-private books (identity + position),
        // merged with orphan records kept on-device for books that are
        // not currently in the library. Private books are excluded on
        // purpose: the backup file is not encrypted.
        val recordStore = ReadingRecordStore.getInstance(context)
        // Per-book isolation: one unreadable file used to kill
        // EVERY record in the export while it still reported
        // success. Now only that book is skipped and counted.
        // A library-query failure still aborts the export.
        var recordsSkipped = 0
        val libraryRecords = dao.allBooks().first()
            .filter { !it.isPrivate }
            .mapNotNull { book ->
                try {
                    val direct = File(book.filePath)
                    val f = when {
                        direct.isFile -> direct
                        book.isInPlace() -> try {
                            InPlaceSource.resolve(context, book)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }?.takeIf { it.isFile }
                        else -> null
                    }
                    when {
                        f != null -> readingRecordFor(book, sha256Of(f), readEpubIdentifier(f))
                        !book.contentHash.isNullOrBlank() ->
                            readingRecordFor(book, book.contentHash, null)
                        else -> null
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    recordsSkipped++
                    DiagLog.w(
                        "NovelfaBackup",
                        "export skipped record for book ${book.id}: ${e.message}"
                    )
                    null
                }
            }
        // Phase 2 (ADR-4 / DB-01): orphan records are filtered
        // against private content BEFORE merging — the old code
        // merged the store unfiltered, so a record restored from
        // an old backup (or captured while the book was public
        // and privatized later) leaked its title into every
        // later backup. Library records are already non-private
        // by the filter above.
        val privateKeys = privateContentKeys()
        // Fail closed: when a private book could not be identified,
        // orphan records (which we cannot prove are public) stay
        // out entirely.
        val safeOrphans = if (privateKeys.complete) {
            filterPrivateRecords(recordStore.all(), privateKeys.hashes, privateKeys.epubIds)
        } else {
            DiagLog.w("NovelfaBackup", "export dropped orphan records (private filter incomplete)")
            emptyList()
        }
        // Library records are authoritative for pin state: a book
        // present in the library that the user unpinned must export
        // unpinned, even if a stale orphan record still says pinned
        // (the old sticky merge resurrected the pin in the backup).
        val mergedRecords = ReadingRecord.mergeAll(
            safeOrphans, libraryRecords, authoritativePin = true
        )
        // Restore caps, enforced at export: keep the most recently
        // read records when over the count cap.
        val cappedRecords = if (mergedRecords.size > MAX_RECORDS) {
            DiagLog.w(
                "NovelfaBackup",
                "export capped records ${mergedRecords.size} -> $MAX_RECORDS"
            )
            mergedRecords.sortedByDescending { it.updatedAt }.take(MAX_RECORDS)
        } else {
            mergedRecords
        }
        val allRecords = cappedRecords
            .sortedWith(compareBy({ it.title.lowercase() }, { it.sha256 }))
        var recordsPayload: Payload? = null
        var recordsBytes = 0L
        if (allRecords.isNotEmpty()) {
            var bytes = ReadingRecord.listToJson(allRecords)
            // Byte/total caps: drop least-recently-read records
            // until the payload fits what restore accepts.
            var kept = allRecords
            while (kept.isNotEmpty() &&
                (bytes.size > MAX_RECORDS_BYTES ||
                    payloadBytes + bytes.size > MAX_TOTAL_BYTES)
            ) {
                kept = kept.sortedByDescending { it.updatedAt }
                    .dropLast(maxOf(1, kept.size / 10))
                bytes = ReadingRecord.listToJson(kept)
            }
            if (kept.size != allRecords.size) {
                DiagLog.w(
                    "NovelfaBackup",
                    "export capped records bytes: kept ${kept.size}/${allRecords.size}"
                )
            }
            val tmp = File(context.cacheDir, "novelfa_records_out.json")
            tmp.writeBytes(bytes)
            val sha = sha256Hex(bytes)
            recordsPayload = Payload("records.json", tmp, sha)
            payloads += recordsPayload
            pathHashes["records.json"] = sha
            recordsBytes = bytes.size.toLong()
        }

        // --- profile ---
        rankPrefs.awaitLoaded()
        val rankService = RankService(rankPrefs)
        val maxRank = rankService.maxRank
        val secrets = rankPrefs.getString(RankService.SECRET_KEY, "")
            .split(',').map { it.trim() }.filter { it.isNotEmpty() }
        // Star gate: grandfathered unlocks travel with the backup
        // (additive field, not integrity-covered — same pattern as
        // totalXp/xpLedger; old readers ignore it). Migrate first
        // so a not-yet-migrated user exports their full old set.
        rankService.ensureGrandfathered()
        val grandfathered = rankService.grandfatheredIds().sorted()
        val libraryFinished = dao.allBooks().first().count { !it.isPrivate && isCompleted(it) }
        val finishedBooks = maxOf(libraryFinished, prefs.getFinishedBooksRestored())
        // XP travels with the backup (max-merge on restore, never summed:
        // summing would double-count the same books across devices). The
        // field is additive: old readers ignore it, and the integrity hash
        // deliberately does NOT cover it (it covers profile/rank/books/
        // secrets + payload hashes, unchanged, so Windows imports still
        // verify byte-for-byte).
        val totalXp = XpStore(rankPrefs).totalXp
        // Portable XP ledger: only content-keyed entries travel, so
        // a restored backup can never re-earn units on a new device
        // (UUID entries are device-local by definition and are left
        // out). Additive like totalXp: old readers ignore the field,
        // and computeIntegrity does not cover it.
        // Phase 2 (ADR-4 / DB-01): private books' ledger entries
        // are excluded — including entries of private books that
        // were deleted since (via the confidential hash list).
        // Main + pending ledger (pending XP must survive a
        // restore-then-export cycle). Fail closed when the private
        // filter is incomplete: only entries anchored to a known
        // non-private book travel.
        val xpLedger = XpStore(rankPrefs).exportableLedgerSerialized(
            excludedContentHashes = privateKeys.hashes,
            allowedContentHashes = if (privateKeys.complete) null
            else libraryContentHashes()
        )
        if (xpLedger.length > MAX_XP_LEDGER_CHARS) {
            throw IllegalStateException(
                "XP ledger too large for a restorable backup (${xpLedger.length} chars)"
            )
        }
        // Rank progression travels additively like grandfathered
        // themes (not integrity-covered; old readers ignore the
        // fields): unlocked achievement tiers and claimed quests
        // union-merge on restore, lifetime minutes max-merge.
        // Lifetime is the max of the progression store and the
        // accumulated lifetime seconds, so an export taken before
        // the next home refresh still carries the full total.
        val progressionStore = ProgressionStore(rankPrefs)
        val achievements = progressionStore.unlockedAchievements.sorted()
        val claimedQuests = progressionStore.claimedQuests.sorted()
        val lifetimeReadingMinutes = maxOf(
            progressionStore.lifetimeReadingMinutes,
            (prefs.lifetimeReadingSeconds() / 60L).toInt()
        )
        val profileName = prefs.profileName.first()

        val avatarPayload = if (avatarIncluded) payloads.firstOrNull() else null
        val manifest = JSONObject()
            .put("format", FORMAT_ID)
            .put("formatVersion", FORMAT_VERSION)
            .put("app", "Novelfa")
            .put("platform", "android")
            .put("appVersion", appVersion())
            .put(
                "createdAt",
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.format(System.currentTimeMillis())
            )
            .put(
                "profile", JSONObject()
                    .put("name", profileName)
                    .put("maxRank", maxRank)
                    .put("finishedBooks", finishedBooks)
                    .put("totalXp", totalXp)
                    .put("xpLedger", xpLedger)
                    .put("secretThemes", JSONArray(secrets))
                    .put("grandfatheredThemes", JSONArray(grandfathered))
                    .put("achievements", JSONArray(achievements))
                    .put("claimedQuests", JSONArray(claimedQuests))
                    .put("lifetimeReadingMinutes", lifetimeReadingMinutes)
                    .put("readingHistory", com.novelfa.reader.domain.ReadingStats.serialize(prefs.readingHistory.first()))
            )
            .put(
                "avatar",
                if (avatarFile != null && avatarPayload != null) {
                    JSONObject()
                        .put("file", avatarPayload.zipPath)
                        .put("sha256", avatarPayload.sha)
                        .put("bytes", avatarFile.length())
                } else {
                    JSONObject.NULL
                }
            )
            .put("fonts", JSONArray().apply { fontMeta.forEach { put(it) } })
            .put(
                "records",
                if (recordsPayload != null) {
                    JSONObject()
                        .put("file", "records.json")
                        .put("sha256", recordsPayload.sha)
                        .put("bytes", recordsBytes)
                } else {
                    JSONObject.NULL
                }
            )
            .put(
                "integrity",
                computeIntegrity(pathHashes, profileName, maxRank, finishedBooks, secrets)
            )

        // --- write the zip ---
        val manifestBytes = manifest.toString(2).toByteArray(Charsets.UTF_8)
        if (manifestBytes.size > MAX_MANIFEST_BYTES) {
            recordsPayload?.src?.delete()
            throw IllegalStateException(
                "Backup manifest too large to restore (${manifestBytes.size} bytes)"
            )
        }
        // Build the zip in a temp file first and verify every
        // payload's digest WHILE copying it in: a font/avatar that
        // changed between the hashing pass and now used to produce
        // a backup whose manifest hash did not match its bytes
        // (restore then rejected it as corrupt), and writing
        // straight to [out] meant a mid-export failure destroyed
        // the previous backup at the destination. Nothing reaches
        // [out] until the whole archive is built and verified.
        val tmpZip = File.createTempFile("novelfa_backup_out", ".zip", context.cacheDir)
        try {
            ZipOutputStream(tmpZip.outputStream().buffered()).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(manifestBytes)
                zip.closeEntry()
                for (p in payloads) {
                    zip.putNextEntry(ZipEntry(p.zipPath))
                    val digest = MessageDigest.getInstance("SHA-256")
                    var copied = 0L
                    var zeroReads = 0
                    p.src.inputStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            if (n == 0) {
                                if (++zeroReads > 10_000) {
                                    throw java.io.IOException(
                                        "stalled input stream: ${p.zipPath}"
                                    )
                                }
                                continue
                            }
                            zeroReads = 0
                            copied += n
                            digest.update(buf, 0, n)
                            zip.write(buf, 0, n)
                        }
                    }
                    zip.closeEntry()
                    val actualSha = digest.digest()
                        .joinToString("") { "%02x".format(it) }
                    if (actualSha != p.sha) {
                        throw IllegalStateException(
                            "Backup payload changed during export: ${p.zipPath} " +
                                "($copied bytes) — export aborted, " +
                                "destination untouched"
                        )
                    }
                }
            }
            tmpZip.inputStream().use { it.copyTo(out) }
            out.flush()
        } finally {
            tmpZip.delete()
            recordsPayload?.src?.delete()
        }
        recordsSkipped
    }

    // ------------------------------------------------------------------
    // Inspect (full validation — nothing is applied here)
    // ------------------------------------------------------------------

    private fun payloadDir(): File =
        File(context.cacheDir, "novelfa_backup_payload").apply { mkdirs() }

    private fun clearPayloadDir() {
        payloadDir().listFiles()?.forEach { it.deleteRecursively() }
    }

    /** Abandon a preview without applying it (dialog cancelled). */
    fun discard(preview: BackupPreview) {
        preview.payloadDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun fail(error: BackupError): InspectResult {
        clearPayloadDir()
        return InspectResult.Failed(error)
    }

    suspend fun inspectBackup(input: InputStream): InspectResult = withContext(Dispatchers.IO) {
        clearPayloadDir()
        // Copy the incoming stream to a temp file first (capped), so the
        // zip can be read with random access: manifest first, payload next.
        val tmpZip = File(context.cacheDir, "novelfa_backup_incoming.zip")
        try {
            try {
                var copied = 0L
                var zeroReads = 0
                tmpZip.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (n == 0) {
                            if (++zeroReads > 10_000) {
                                return@withContext fail(BackupError.UNREADABLE)
                            }
                            continue
                        }
                        zeroReads = 0
                        copied += n
                        if (copied > MAX_TOTAL_BYTES + MAX_MANIFEST_BYTES) {
                            return@withContext fail(BackupError.TOO_LARGE)
                        }
                        o.write(buf, 0, n)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext fail(BackupError.UNREADABLE)
            }

            val zip = try {
                ZipFile(tmpZip)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext fail(BackupError.NOT_A_BACKUP)
            }

            zip.use {
            // --- manifest ---
            val manifestEntry = zip.getEntry("manifest.json")
                ?: return@withContext fail(BackupError.NOT_A_BACKUP)
            val manifestBytes = try {
                readEntryCapped(zip, manifestEntry, MAX_MANIFEST_BYTES)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext fail(BackupError.CORRUPT)
            } ?: return@withContext fail(BackupError.TOO_LARGE)
            val manifest = try {
                JSONObject(String(manifestBytes, Charsets.UTF_8))
            } catch (e: Exception) {
                return@withContext fail(BackupError.NOT_A_BACKUP)
            }
            if (manifest.optString("format") != FORMAT_ID) {
                return@withContext fail(BackupError.NOT_A_BACKUP)
            }
            if (!manifest.has("formatVersion")) {
                return@withContext fail(BackupError.CORRUPT)
            }
            val version = manifest.optInt("formatVersion", -1)
            if (version > FORMAT_VERSION) {
                return@withContext fail(BackupError.TOO_NEW)
            }
            if (version !in 1..FORMAT_VERSION) {
                return@withContext fail(BackupError.CORRUPT)
            }

            // --- profile values, range-checked ---
            val profile = manifest.optJSONObject("profile")
                ?: return@withContext fail(BackupError.CORRUPT)
            val profileName = profile.optString("name", "")
            val maxRank = profile.optInt("maxRank", Int.MIN_VALUE)
            val finishedBooks = profile.optInt("finishedBooks", -1)
            val totalXp = profile.optInt("totalXp", -1)
            // Auxiliary like records: a malformed ledger drops the
            // ledger, never the whole backup (XpLedger.parse is
            // lenient and skips bad entries anyway). Length-capped
            // so a hostile backup cannot smuggle a huge string in.
            val xpLedger = profile.optString("xpLedger", "")
                .takeIf { it.length <= MAX_XP_LEDGER_CHARS } ?: ""
            val readingHistory = profile.optString("readingHistory", "")
                .takeIf { it.length <= 4096 } ?: ""
            if (maxRank !in -1..RankService.Ranks.lastIndex) {
                return@withContext fail(BackupError.CORRUPT)
            }
            if (finishedBooks !in 0..MAX_FINISHED_BOOKS) {
                return@withContext fail(BackupError.CORRUPT)
            }
            if (totalXp !in -1..10_000_000) {
                return@withContext fail(BackupError.CORRUPT)
            }
            val secrets = mutableListOf<String>()
            val secretsArr = profile.optJSONArray("secretThemes")
                ?: return@withContext fail(BackupError.CORRUPT)
            for (i in 0 until secretsArr.length()) {
                val id = secretsArr.optString(i, "")
                if (!SECRET_ID.matches(id)) {
                    return@withContext fail(BackupError.CORRUPT)
                }
                secrets += id
            }
            // Additive star-gate field: absent/malformed in an old
            // or foreign backup just means no grandfathered set —
            // never a corrupt-backup failure.
            val grandfathered = mutableListOf<String>()
            val grandfatheredArr = profile.optJSONArray("grandfatheredThemes")
            if (grandfatheredArr != null) {
                for (i in 0 until grandfatheredArr.length()) {
                    val id = grandfatheredArr.optString(i, "")
                    if (SECRET_ID.matches(id)) grandfathered += id
                }
            }
            // Additive progression fields: absent/malformed in an
            // old or foreign backup means no progression state —
            // never a corrupt-backup failure. Ids are shape-checked
            // and count-capped here; ProgressionStore re-validates
            // them against the known defs/quests on apply, so a
            // forged id naming nothing is dropped there.
            val achievements = mutableListOf<String>()
            val achievementsArr = profile.optJSONArray("achievements")
            if (achievementsArr != null && achievementsArr.length() <= 64) {
                for (i in 0 until achievementsArr.length()) {
                    val id = achievementsArr.optString(i, "")
                    if (ACHIEVEMENT_ID.matches(id)) achievements += id
                }
            }
            val claimedQuests = mutableListOf<String>()
            val claimedArr = profile.optJSONArray("claimedQuests")
            if (claimedArr != null && claimedArr.length() <= MAX_CLAIMED_QUESTS) {
                for (i in 0 until claimedArr.length()) {
                    val id = claimedArr.optString(i, "")
                    if (CLAIM_ID.matches(id)) claimedQuests += id
                }
            }
            // 50 years of minutes is beyond any real reader; an
            // out-of-range value drops the field, not the backup.
            val lifetimeReadingMinutes = profile.optInt("lifetimeReadingMinutes", 0)
                .takeIf { it in 0..26_280_000 } ?: 0

            // --- declared payload set ---
            data class Declared(val zipPath: String, val sha: String, val bytes: Long, val isFont: Boolean, val cap: Long)
            val declared = mutableListOf<Declared>()
            var avatarDeclared: Declared? = null
            if (!manifest.isNull("avatar")) {
                val a = manifest.optJSONObject("avatar")
                    ?: return@withContext fail(BackupError.CORRUPT)
                val p = a.optString("file", "")
                val sha = a.optString("sha256", "")
                val bytes = a.optLong("bytes", -1)
                if (!AVATAR_NAME.matches(p) || !SHA256_HEX.matches(sha) || bytes < 0) {
                    return@withContext fail(BackupError.CORRUPT)
                }
                avatarDeclared = Declared(p, sha.lowercase(), bytes, isFont = false, cap = MAX_AVATAR_BYTES)
                declared += avatarDeclared
            }
            val fontsArr = manifest.optJSONArray("fonts")
                ?: return@withContext fail(BackupError.CORRUPT)
            if (fontsArr.length() > MAX_FONTS) {
                return@withContext fail(BackupError.TOO_LARGE)
            }
            val fontMetas = mutableListOf<JSONObject>()
            for (i in 0 until fontsArr.length()) {
                val f = fontsArr.optJSONObject(i)
                    ?: return@withContext fail(BackupError.CORRUPT)
                val p = f.optString("file", "")
                val sha = f.optString("sha256", "")
                val bytes = f.optLong("bytes", -1)
                if (!FONT_NAME.matches(p) || !SHA256_HEX.matches(sha) || bytes < 0) {
                    return@withContext fail(BackupError.CORRUPT)
                }
                declared += Declared(p, sha.lowercase(), bytes, isFont = true, cap = MAX_FONT_BYTES)
                fontMetas += f
            }
            var recordsDeclared: Declared? = null
            if (version == FORMAT_VERSION && !manifest.isNull("records")) {
                val r = manifest.optJSONObject("records")
                    ?: return@withContext fail(BackupError.CORRUPT)
                val p = r.optString("file", "")
                val sha = r.optString("sha256", "")
                val bytes = r.optLong("bytes", -1)
                if (p != "records.json" || !SHA256_HEX.matches(sha) || bytes < 0) {
                    return@withContext fail(BackupError.CORRUPT)
                }
                recordsDeclared = Declared(
                    p, sha.lowercase(), bytes, isFont = false, cap = MAX_RECORDS_BYTES
                )
                declared += recordsDeclared
            }
            if (declared.distinctBy { it.zipPath }.size != declared.size) {
                return@withContext fail(BackupError.CORRUPT)
            }

            // --- zip contents must be exactly manifest.json + declared ---
            val entryNames = zip.entries().asSequence().map { it.name }.toList()
            if (entryNames.size != entryNames.distinct().size) {
                return@withContext fail(BackupError.CORRUPT)
            }
            val expected = declared.map { it.zipPath }.toSet() + "manifest.json"
            if (entryNames.toSet() != expected) {
                return@withContext fail(BackupError.CORRUPT)
            }

            // --- extract + verify every payload (size, hash, kind) ---
            val dir = payloadDir()
            val computedHashes = mutableMapOf<String, String>()
            val extracted = mutableMapOf<String, File>()
            var totalBytes = 0L
            for (d in declared) {
                val cap = d.cap
                if (d.bytes > cap) {
                    return@withContext fail(BackupError.TOO_LARGE)
                }
                val entry = zip.getEntry(d.zipPath)
                    ?: return@withContext fail(BackupError.CORRUPT)
                val dest = File(dir, d.zipPath.substringAfterLast('/'))
                val actual = try {
                    extractCapped(zip, entry, dest, cap)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return@withContext fail(BackupError.CORRUPT)
                } ?: return@withContext fail(BackupError.TOO_LARGE)
                totalBytes += actual
                if (totalBytes > MAX_TOTAL_BYTES) {
                    return@withContext fail(BackupError.TOO_LARGE)
                }
                if (actual != d.bytes) {
                    return@withContext fail(BackupError.CORRUPT)
                }
                val sha = sha256Of(dest)
                if (sha != d.sha) {
                    return@withContext fail(BackupError.CORRUPT)
                }
                computedHashes[d.zipPath] = sha
                extracted[d.zipPath] = dest
                if (d.isFont) {
                    val header = ByteArray(4)
                    dest.inputStream().use { stream ->
                        var read = 0
                        while (read < 4) {
                            val n = stream.read(header, read, 4 - read)
                            if (n < 0) break
                            read += n
                        }
                    }
                    if (!isFontMagic(header)) {
                        return@withContext fail(BackupError.FONT_INVALID)
                    }
                }
            }

            // --- avatar must be a real image ---
            var avatarFile: File? = null
            if (avatarDeclared != null) {
                avatarFile = extracted[avatarDeclared.zipPath]
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(avatarFile!!.absolutePath, opts)
                if (opts.outWidth <= 0 || opts.outHeight <= 0) {
                    return@withContext fail(BackupError.IMAGE_INVALID)
                }
            }

            // --- whole-backup integrity ---
            val expectedIntegrity = manifest.optString("integrity", "")
            val actualIntegrity = computeIntegrity(
                computedHashes, profileName, maxRank, finishedBooks, secrets
            )
            if (!SHA256_HEX.matches(expectedIntegrity) ||
                !expectedIntegrity.equals(actualIntegrity, ignoreCase = true)
            ) {
                return@withContext fail(BackupError.CORRUPT)
            }

            val fonts = declared.filter { it.isFont }.map { d ->
                val meta = fontMetas.first {
                    it.optString("file", "") == d.zipPath
                }
                BackupFont(
                    zipPath = d.zipPath,
                    displayName = meta.optString("displayName", ""),
                    familyName = meta.optString("familyName", ""),
                    originalFileName = meta.optString("originalFileName", ""),
                    sha256 = d.sha,
                    file = extracted.getValue(d.zipPath)
                )
            }
            // Records are auxiliary: integrity above already proves the
            // bytes are the writer's; a parse hiccup drops the records,
            // never the whole backup.
            val records = if (recordsDeclared != null) {
                val f = extracted[recordsDeclared.zipPath]
                if (f != null) {
                    try {
                        ReadingRecord.listFromJson(f.readBytes(), MAX_RECORDS)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        emptyList()
                    }
                } else {
                    emptyList()
                }
            } else {
                emptyList()
            }
                InspectResult.Ok(
                    BackupPreview(
                        createdAt = manifest.optString("createdAt", ""),
                        platform = manifest.optString("platform", ""),
                        appVersion = manifest.optString("appVersion", ""),
                        profileName = profileName,
                        maxRank = maxRank,
                        finishedBooks = finishedBooks,
                        totalXp = totalXp,
                        xpLedger = xpLedger,
                        readingHistory = readingHistory,
                        secretThemes = secrets,
                        grandfatheredThemes = grandfathered,
                        achievements = achievements,
                        claimedQuests = claimedQuests,
                        lifetimeReadingMinutes = lifetimeReadingMinutes,
                        avatar = avatarFile,
                        fonts = fonts,
                        records = records,
                        payloadDir = dir
                    )
                )
            }
        } finally {
            tmpZip.delete()
        }
    }

    /** Read a whole zip entry with a hard cap; null when the cap is hit. */
    private fun readEntryCapped(zip: ZipFile, entry: ZipEntry, cap: Long): ByteArray? {
        zip.getInputStream(entry).use { input ->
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
            return out.toByteArray()
        }
    }

    /** Extract one entry to [dest] with a hard cap; null when the cap is hit. */
    private fun extractCapped(zip: ZipFile, entry: ZipEntry, dest: File, cap: Long): Long? {
        zip.getInputStream(entry).use { input ->
            dest.outputStream().use { output ->
                val buf = ByteArray(64 * 1024)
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
                    output.write(buf, 0, n)
                }
                return total
            }
        }
    }

    // ------------------------------------------------------------------
    // Apply (only ever called with a fully validated preview)
    // ------------------------------------------------------------------

    suspend fun applyBackup(preview: BackupPreview): BackupApplyResult =
        withContext(Dispatchers.IO) {
            // Compute the private filter and library anchors BEFORE
            // mutating anything: a failure here aborts the restore
            // cleanly instead of half-applying it, and the merge
            // below can fail closed on an incomplete filter.
            val privateKeys = privateContentKeys()
            val libraryHashes = libraryContentHashes()
            var added = 0
            var skipped = 0
            var failed = 0

            // --- fonts (dedupe by content hash against everything on disk) ---
            val existingHashes = mutableMapOf<String, String>() // sha -> file name
            for (f in fontStore.list()) {
                existingHashes.putIfAbsent(sha256Of(f), f.name)
            }
            val existingNames = fontStore.list()
                .map { it.name.lowercase() }
                .toMutableSet()
            for (font in preview.fonts) {
                if (existingHashes.containsKey(font.sha256)) {
                    skipped++
                    continue
                }
                val ext = font.zipPath.substringAfterLast('.').lowercase()
                val base = fontBaseName(font.displayName, font.familyName, font.originalFileName)
                var destName = "$base.$ext"
                var n = 2
                while (existingNames.contains(destName.lowercase())) {
                    destName = "$base${n++}.$ext"
                }
                val dest = fontStore.addFont(destName, font.file)
                // Registration check (plan §11): a file that passed the
                // magic check but cannot produce a Typeface is rolled back;
                // the rest of the restore still proceeds.
                val ok = try {
                    Typeface.createFromFile(dest) != null
                } catch (e: Exception) {
                    false
                }
                if (ok) {
                    added++
                    existingNames += destName.lowercase()
                    existingHashes[font.sha256] = destName
                } else {
                    fontStore.deleteFont(destName)
                    failed++
                }
            }

            // --- avatar (replace) ---
            // Best effort, never fatal: an avatar copy failure used to
            // abort the whole restore AFTER fonts were already applied,
            // while the UI reported a generic "unreadable" error.
            var avatarApplied = false
            if (preview.avatar != null) {
                avatarApplied = try {
                    val dir = File(context.filesDir, "avatars").apply { mkdirs() }
                    val dest = File(dir, "avatar.jpg")
                    // An old backup must not clobber a newer
                    // avatar: if the current avatar file was
                    // modified after this backup was created, the
                    // user changed it since — keep theirs.
                    val backupCreatedMs = runCatching {
                        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                            .apply { timeZone = TimeZone.getTimeZone("UTC") }
                            .parse(preview.createdAt)?.time
                    }.getOrNull()
                    val currentAvatar = prefs.avatarPath.first()
                        .takeIf { it.isNotBlank() }?.let { File(it) }
                        ?.takeIf { it.isFile }
                    if (backupCreatedMs != null && currentAvatar != null &&
                        currentAvatar.lastModified() > backupCreatedMs
                    ) {
                        DiagLog.w(
                            "NovelfaBackup",
                            "restore kept newer avatar over backup avatar"
                        )
                        false
                    } else {
                        // Atomic publish: temp + rename, so a crash
                        // mid-copy never leaves a torn avatar.jpg
                        // as the live profile picture.
                        val tmp = File(dir, "avatar.jpg.tmp")
                        preview.avatar.copyTo(tmp, overwrite = true)
                        if (!tmp.renameTo(dest)) {
                            tmp.copyTo(dest, overwrite = true)
                            tmp.delete()
                        }
                        prefs.setAvatarPath(dest.absolutePath)
                        true
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    false
                }
            }

            // --- profile + rank/XP recompute (anti-cheat) ---
            // The manifest's numbers are NEVER trusted: maxRank,
            // finishedBooks and totalXp in the backup are ignored (a
            // hand-made backup with maxRank 6 and 37000 XP restored
            // cleanly before this change). Rank comes from finished
            // books actually on this device — counted AFTER the records
            // merge below, so a restored finished record counts — and
            // total XP is re-derived from the merged ledger (see the
            // recompute block after the records merge). Secret themes
            // union (in RankService via secretUnlock).
            // See backup-anti-cheat-design.md.
            if (preview.profileName.isNotBlank()) {
                prefs.setProfileName(preview.profileName)
            }
            // Reading-time history: merge per day, keeping the larger
            // value so a restore never shrinks local stats.
            if (preview.readingHistory.isNotBlank()) {
                prefs.mergeReadingHistory(preview.readingHistory)
            }
            rankPrefs.awaitLoaded()
            val service = RankService(rankPrefs)
            val rankBefore = service.maxRank
            val finishedBefore = dao.allBooks().first()
                .count { !it.isPrivate && isCompleted(it) }
            preview.secretThemes.forEach { service.secretUnlock(it) }
            service.addGrandfathered(preview.grandfatheredThemes)
            // Progression union merge (additive fields; old backups
            // carry none): achievements/claims union into the
            // recorded sets — record* drops ids naming no known
            // def/tier/quest — and lifetime minutes only ever rise.
            // Restored claims are validated and capped
            // (Quests.capRestoredClaims): plausible periods only
            // (known quest, on/after the quest epoch, weekly claims
            // on their Saturday), never future-dated past the
            // effective (max-seen-clamped) today, and trimmed so
            // their total reward cannot exceed what the elapsed
            // time since the epoch could have paid. A legitimate
            // backup is always within that ceiling and restores
            // whole; a forged claim list is cut to the plausible
            // maximum instead of minting unbounded bonus XP. The XP
            // itself is NOT awarded here as a lump: the bonus floor
            // in the recompute below raises the total to cover
            // ledger-derived + recorded bonuses, exactly like the
            // home refresh, so restoring twice never double-pays.
            val progressionStore = ProgressionStore(rankPrefs)
            progressionStore.recordUnlocks(preview.achievements)
            val todayKey = progressionStore.effectiveToday(
                ReadingStats.dateKey(java.util.Calendar.getInstance())
            )
            progressionStore.recordClaims(
                Quests.capRestoredClaims(preview.claimedQuests, todayKey)
            )
            progressionStore.ensureLifetimeReadingMinutesAtLeast(
                preview.lifetimeReadingMinutes
            )
            // Phase 2 (ADR-4 / DB-01): privateKeys were computed
            // before any mutation (top of this function) and are
            // reused by the records/ledger merges below, so both
            // are refused for a private book on the same restore.

            // --- reading records (format v2) ---
            // Merge into the on-device store first (orphans included),
            // then apply whatever matches a book already in the library.
            // Private books are never touched.
            // Phase 2 (ADR-4 / DB-01): a restored backup must never
            // plant a private book's record into the store — the old
            // code merged unfiltered, and the next export then
            // re-exported it (the DB-01 leak in reverse). Filtered
            // against current private books AND the confidential
            // deleted-private hash list.
            val recordStore = ReadingRecordStore.getInstance(context)
            // The filtered list is the one the store actually receives
            // — count "kept" over it too, so private records (never
            // stored) are not reported as kept.
            // Fail closed: an incomplete private filter means we
            // cannot prove a restored record is public, so none of
            // them enter the store.
            val keptRecords = if (privateKeys.complete) {
                filterPrivateRecords(
                    preview.records, privateKeys.hashes, privateKeys.epubIds
                )
            } else {
                DiagLog.w(
                    "NovelfaBackup",
                    "restore dropped ${preview.records.size} records " +
                        "(private filter incomplete)"
                )
                emptyList()
            }
            recordStore.mergeAll(keptRecords)
            var recordsApplied = 0
            val matchedKeys = mutableSetOf<String>()
            if (preview.records.isNotEmpty()) {
                for (book in dao.allBooks().first()) {
                    if (book.isPrivate) continue
                    // In-place content:// books store the transient
                    // working-copy path as filePath, and the cache
                    // copy may be gone (evicted, or never opened on
                    // this device) — a bare File check then drops
                    // their record even though the record itself was
                    // merged into the store above. Resolve those
                    // through InPlaceSource (materializes the working
                    // copy from the still-held source permission);
                    // copy books and file:// in-place books keep the
                    // cheap direct path. A failed resolve (e.g. the
                    // permission did not survive to a new device)
                    // leaves the record orphaned for the import path,
                    // which applies it when the book is re-imported.
                    val direct = File(book.filePath)
                    val f = if (direct.isFile) direct
                        else if (book.isInPlace()) try {
                            InPlaceSource.resolve(context, book)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }?.takeIf { it.isFile }
                        else null
                    if (f == null) continue
                    val rec = recordStore.find(sha256Of(f), readEpubIdentifier(f))
                        ?: continue
                    if (rec.sha256.isNotBlank()) matchedKeys += rec.sha256
                    if (rec.epubId.isNotBlank()) matchedKeys += rec.epubId
                    val updated = applyRecordTo(book, rec)
                    if (updated != null) {
                        dao.update(updated)
                        recordsApplied++
                    }
                }
            }
            val recordsKept = keptRecords.count { rec ->
                (rec.sha256.isBlank() || rec.sha256 !in matchedKeys) &&
                    (rec.epubId.isBlank() || rec.epubId !in matchedKeys)
            }

            // --- rank + XP recompute (anti-cheat) ---
            // Pending-ledger restore (Ali 2026-11-23): the ledger
            // merges ANCHORED to the books actually on this device,
            // and entries for books that are not here are KEPT, not
            // refused — they apply when their book is imported
            // (XpStore.claimPending), so a restore never loses XP
            // for books the user adds later. A hand-made ledger for
            // a book the user never had still cannot mint XP: the
            // entries only ever apply to a real book on this device.
            val xpStore = XpStore(rankPrefs)
            // Dedupe: fold each on-device book's UUID-keyed entry
            // into its content key before the backup's content
            // entry lands there, so the book is never counted
            // twice (once per key) in derivedTotal.
            for (book in dao.allBooks().first()) {
                if (book.isPrivate) continue
                val hash = book.contentHash?.takeIf { it.isNotBlank() } ?: continue
                val contentKey = com.novelfa.reader.domain.XpLedger.contentKeyFor(hash)
                if (contentKey != book.id) xpStore.transferLedger(book.id, contentKey)
            }
            // Fail closed: with an incomplete private filter the
            // pending side could park a private book's entry, so
            // the ledger merge is skipped entirely.
            val pendingLedger = if (preview.xpLedger.isNotBlank() && privateKeys.complete) {
                xpStore.mergeBackupLedger(
                    preview.xpLedger, libraryHashes, privateKeys.hashes
                )
            } else {
                if (preview.xpLedger.isNotBlank()) {
                    DiagLog.w(
                        "NovelfaBackup",
                        "restore skipped XP ledger merge (private filter incomplete)"
                    )
                }
                0
            }
            if (pendingLedger > 0) {
                DiagLog.w(
                    "NovelfaBackup",
                    "restore kept $pendingLedger ledger entries pending " +
                        "for books not on this device"
                )
            }
            val finishedTotal = dao.allBooks().first()
                .count { !it.isPrivate && isCompleted(it) }
            // A restore must never DEMOTE: on a fresh install the
            // books are not back yet, so finishedTotal is 0 and the
            // ledger entries are all pending — counting only the
            // device wiped the rank and XP until every book was
            // re-imported (user report 2026-12-14). Finished
            // records inside the backup are evidence too, and the
            // previously restored floor never goes down.
            // Dedupe by identity: the same finished book listed
            // N times in a crafted records.json must count once,
            // not mint rank evidence per copy. (Records with a
            // hash key on it; hashless ones on their epubId.)
            val finishedRecordEvidence = keptRecords
                .filter { it.finished }
                .distinctBy { rec ->
                    if (rec.sha256.isNotBlank()) "h:${rec.sha256}"
                    else "e:${rec.epubId}"
                }
                .size
            val finishedEvidence = maxOf(
                finishedTotal,
                finishedRecordEvidence,
                prefs.getFinishedBooksRestored()
            )
            val targetRank = RankService.rankIndexForStatic(finishedEvidence)
            service.maxRank = targetRank
            prefs.setFinishedBooksRestored(finishedEvidence)
            val totalBefore = xpStore.totalXp
            val recomputed = xpStore.recomputeTotalFromLedger(
                xpStore.migrated, targetRank
            )
            // Same rule for XP: the recompute derives from books
            // present now; pending entries claim later and only
            // raise. Never lower this device's own total. The
            // progression bonus floor rides along: recorded
            // achievement/quest bonuses are earned XP the ledger
            // cannot derive, so the restored total covers
            // ledger-derived + recorded bonuses (future-dated
            // claims excluded, as in RankHook.recordedBonusXp).
            // recordedBonusXp: plausible claims only, future
            // periods excluded, quest part capped at the plausible
            // maximum for the elapsed time (see capRestoredClaims).
            val bonusFloor = xpStore.ledger.derivedTotal() +
                progressionStore.recordedBonusXp(todayKey)
            val totalAfter = maxOf(
                recomputed, totalBefore,
                XpRank.oldRankToMinXp(targetRank),
                bonusFloor
            )
            if (totalAfter != recomputed) xpStore.totalXp = totalAfter
            // Star gate: whatever the restored evidence re-earns
            // under the old gates is grandfathered, so a restore
            // can never relock a theme the backup's owner had.
            service.grandfatherLegacyUnlocks()
            if (totalAfter != totalBefore || targetRank != rankBefore) {
                DiagLog.w(
                    "NovelfaBackup",
                    "restore recompute: rank $rankBefore -> $targetRank, " +
                        "totalXp $totalBefore -> $totalAfter " +
                        "(finished=$finishedTotal)"
                )
            }

            // Durable before success: rank/XP writes go through the
            // bridge's background chain; await it so the result
            // dialog never claims a restore a process death then
            // rolls back. (Prefs/DB/record writes above are already
            // suspend-durable; fonts/avatar are files on disk. The
            // merge steps are idempotent, so a retry after a
            // mid-apply failure converges instead of duplicating.)
            (rankPrefs as? PrefsStoreRankPrefs)?.flush()

            discard(preview)
            BackupApplyResult(
                added, skipped, failed, avatarApplied,
                rankBefore = rankBefore,
                rankAfter = targetRank,
                finishedBefore = finishedBefore,
                finishedAdded = maxOf(0, finishedTotal - finishedBefore),
                finishedTotal = finishedTotal,
                recordsApplied = recordsApplied,
                recordsKept = recordsKept,
                ledgerPending = pendingLedger
            )
        }
}
