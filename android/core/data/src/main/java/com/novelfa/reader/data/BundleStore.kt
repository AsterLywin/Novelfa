package com.novelfa.reader.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.novelfa.reader.parser.BookFormat
import com.novelfa.reader.parser.BundleEntry
import com.novelfa.reader.parser.BundleListing
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Document-bundle state (Ali ArchiveBundle parity): the inner
 * files of one bundle ZIP, each with its own reading position
 * and reader settings. Kept out of Room on purpose, like
 * [ReaderExtrasStore]: inner files are not library rows (the
 * bundle row is the only item search/sort/collections/delete
 * ever see), and a child table would force every library query
 * to filter children out forever. One DataStore value per
 * bundle holds the whole manifest + progress list; a bundle is
 * at most a few hundred small records.
 *
 * Identity: an inner file is (bundle id, entry path, CRC,
 * size). The CRC+size part means a relinked/replaced archive
 * whose same-named entry changed content gets a NEW identity
 * and starts fresh, instead of inheriting the old file's
 * position, bookmarks and highlights. The virtual child book
 * id ([bundleChildId]) carries that identity into the
 * existing readers unchanged: ReaderExtrasStore keys
 * (bookmarks, highlights, quotes, section position, native
 * page bookmarks) are per book id, so they are per inner file
 * for free.
 */
private val Context.bundleDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "document_bundles")

/** Stable inner identity: SHA-256 of path+CRC+size, 24 hex chars. */
internal fun bundleInnerKey(entry: BundleEntry): String {
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(entry.entryName.toByteArray(Charsets.UTF_8))
    digest.update(0)
    digest.update(entry.crc.toString().toByteArray(Charsets.UTF_8))
    digest.update(0)
    digest.update(entry.sizeBytes.toString().toByteArray(Charsets.UTF_8))
    return digest.digest().joinToString("") { "%02x".format(it) }.take(24)
}

/** Virtual book id of one inner file: `bnd_<bundleId>_<innerKey>`. */
fun bundleChildId(bundleId: String, entry: BundleEntry): String =
    "bnd_${bundleId}_${bundleInnerKey(entry)}"

/**
 * Splits a virtual child id back into (bundleId, innerKey), or
 * null when [id] is an ordinary book id. The inner key is
 * fixed-shape hex, so a real UUID can never parse as a child.
 */
internal fun parseBundleChildId(id: String): Pair<String, String>? {
    if (!id.startsWith("bnd_")) return null
    val rest = id.removePrefix("bnd_")
    val sep = rest.lastIndexOf('_')
    if (sep <= 0) return null
    val key = rest.substring(sep + 1)
    if (key.length != 24 || !key.all { it in '0'..'9' || it in 'a'..'f' }) {
        return null
    }
    return rest.substring(0, sep) to key
}

/** One inner file plus everything the readers persist for it. */
data class BundleChildState(
    val entry: BundleEntry,
    val totalChapters: Int = 0,
    val lastChapterIndex: Int = 0,
    val lastAnchor: String? = null,
    val lastOpenedDate: String? = null,
    val fontFamily: String = "",
    val fontSize: Int = 18,
    val lineHeight: Double = 0.0,
    val sideMargin: Int = 0,
    val paragraphSpacing: Double = 0.0
) {
    val innerKey: String get() = bundleInnerKey(entry)

    /** Same percent rule as a library book: unopened 0, else chapter-based. */
    val percent: Int
        get() = when {
            lastOpenedDate.isNullOrEmpty() || totalChapters <= 0 -> 0
            lastChapterIndex + 1 >= totalChapters -> 100
            else -> min(99, (lastChapterIndex + 1) * 100 / totalChapters)
        }

    val isCompleted: Boolean
        get() = totalChapters > 0 && lastChapterIndex + 1 >= totalChapters &&
            !lastOpenedDate.isNullOrEmpty()
}

/** Aggregate bundle percent: the mean of the inner percents. */
fun bundleAggregatePercent(children: List<BundleChildState>): Int =
    if (children.isEmpty()) 0
    else children.map { it.percent }.average().roundToInt().coerceIn(0, 100)

/**
 * Pure manifest codec, unit-testable without DataStore.
 * Format: a `v1` header line, then one line per inner file,
 * `|`-separated fields with text fields URL-encoded (entry
 * names may contain any separator). Malformed lines are
 * dropped, never guessed.
 */
internal fun serializeBundleChildren(children: List<BundleChildState>): String {
    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
    val lines = children.map { c ->
        listOf(
            enc(c.entry.entryName),
            c.entry.format.extension,
            enc(c.entry.displayName),
            c.entry.sizeBytes.toString(),
            c.entry.crc.toString(),
            if (c.entry.readable) "1" else "0",
            c.totalChapters.toString(),
            c.lastChapterIndex.toString(),
            enc(c.lastAnchor ?: ""),
            enc(c.lastOpenedDate ?: ""),
            enc(c.fontFamily),
            c.fontSize.toString(),
            c.lineHeight.toString(),
            c.sideMargin.toString(),
            c.paragraphSpacing.toString()
        ).joinToString("|")
    }
    return (listOf("v1") + lines).joinToString("\n")
}

internal fun parseBundleChildren(raw: String?): List<BundleChildState> {
    if (raw.isNullOrBlank()) return emptyList()
    fun dec(s: String): String? =
        runCatching { URLDecoder.decode(s, "UTF-8") }.getOrNull()
    val lines = raw.split('\n')
    if (lines.firstOrNull() != "v1") return emptyList()
    return lines.drop(1).mapNotNull { line ->
        val f = line.split('|')
        if (f.size != 15) return@mapNotNull null
        val entryName = dec(f[0])?.takeIf { it.isNotBlank() }
            ?: return@mapNotNull null
        val format = BookFormat.fromExtension("x." + f[1])
            ?: return@mapNotNull null
        val displayName = dec(f[2])?.takeIf { it.isNotBlank() }
            ?: entryName.substringAfterLast('/')
        BundleChildState(
            entry = BundleEntry(
                entryName = entryName,
                format = format,
                displayName = displayName,
                sizeBytes = f[3].toLongOrNull() ?: -1L,
                crc = f[4].toLongOrNull() ?: -1L,
                readable = f[5] == "1"
            ),
            totalChapters = (f[6].toIntOrNull() ?: 0).coerceAtLeast(0),
            lastChapterIndex = (f[7].toIntOrNull() ?: 0).coerceAtLeast(0),
            lastAnchor = dec(f[8])?.takeIf { it.isNotBlank() },
            lastOpenedDate = dec(f[9])?.takeIf { it.isNotBlank() },
            fontFamily = dec(f[10]) ?: "",
            fontSize = (f[11].toIntOrNull() ?: 18).coerceIn(8, 72),
            lineHeight = f[12].toDoubleOrNull() ?: 0.0,
            sideMargin = f[13].toIntOrNull() ?: 0,
            paragraphSpacing = f[14].toDoubleOrNull() ?: 0.0
        )
    }
}

class BundleStore(private val context: Context) {

    private fun key(bundleId: String) = stringPreferencesKey("bundle_$bundleId")

    fun children(bundleId: String): Flow<List<BundleChildState>> =
        context.bundleDataStore.data.map {
            parseBundleChildren(it[key(bundleId)])
        }.distinctUntilChanged()

    suspend fun state(bundleId: String): List<BundleChildState> =
        children(bundleId).first()

    suspend fun child(bundleId: String, innerKey: String): BundleChildState? =
        state(bundleId).firstOrNull { it.innerKey == innerKey }

    /**
     * Records a fresh archive listing as the bundle manifest,
     * preserving each surviving inner file's progress/settings
     * by identity. Entries that vanished from the archive drop
     * out; new entries start unread. Returns the merged list.
     */
    suspend fun saveListing(
        bundleId: String,
        listing: BundleListing
    ): List<BundleChildState> {
        var merged: List<BundleChildState> = emptyList()
        context.bundleDataStore.edit { prefs ->
            val old = parseBundleChildren(prefs[key(bundleId)])
                .associateBy { it.innerKey }
            merged = listing.entries.map { entry ->
                old[bundleInnerKey(entry)]?.copy(entry = entry)
                    ?: BundleChildState(entry = entry)
            }
            prefs[key(bundleId)] = serializeBundleChildren(merged)
        }
        return merged
    }

    /**
     * Applies [update] to one inner file and returns the whole
     * list afterwards (the caller maintains the bundle row's
     * aggregate from it). A missing child is a no-op returning
     * the current list.
     */
    suspend fun updateChild(
        bundleId: String,
        innerKey: String,
        update: (BundleChildState) -> BundleChildState
    ): List<BundleChildState> {
        var result: List<BundleChildState> = emptyList()
        context.bundleDataStore.edit { prefs ->
            val current = parseBundleChildren(prefs[key(bundleId)])
            result = current.map {
                if (it.innerKey == innerKey) update(it) else it
            }
            if (result != current) {
                prefs[key(bundleId)] = serializeBundleChildren(result)
            }
        }
        return result
    }

    /** Progress reset for the whole bundle; reader settings survive. */
    suspend fun resetProgress(bundleId: String): List<BundleChildState> {
        var result: List<BundleChildState> = emptyList()
        context.bundleDataStore.edit { prefs ->
            result = parseBundleChildren(prefs[key(bundleId)]).map {
                it.copy(
                    lastChapterIndex = 0,
                    lastAnchor = null,
                    lastOpenedDate = null
                )
            }
            if (result.isNotEmpty()) {
                prefs[key(bundleId)] = serializeBundleChildren(result)
            }
        }
        return result
    }

    /** Removes the manifest entirely (bundle deleted). */
    suspend fun clear(bundleId: String) {
        context.bundleDataStore.edit { prefs -> prefs.remove(key(bundleId)) }
    }

    companion object {
        /**
         * On-demand extraction target for one inner file:
         * `cacheDir/bundle_open/<bundleId>/<innerKey>.<ext>`.
         * Cache, not filesDir — the archive is the book, the
         * extracted copy is regenerable, and the storage
         * manager's clear may reclaim it; the next open
         * re-extracts (DocumentBundle.extract reuses an intact
         * copy, so this is paid once per inner file).
         */
        fun extractedFile(
            context: Context,
            bundleId: String,
            child: BundleChildState
        ): File = File(
            File(File(context.cacheDir, "bundle_open"), bundleId),
            "${child.innerKey}.${child.entry.format.extension}"
        )

        /** Every extracted inner file of one bundle (delete path). */
        fun extractedDir(context: Context, bundleId: String): File =
            File(File(context.cacheDir, "bundle_open"), bundleId)
    }
}
