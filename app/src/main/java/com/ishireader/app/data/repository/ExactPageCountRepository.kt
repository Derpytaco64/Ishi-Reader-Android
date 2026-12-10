package com.ishireader.app.data.repository

import com.ishireader.app.data.local.ExactPageCountDao
import com.ishireader.app.data.local.ExactPageCountEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Persists PageCountSweeper's full-book results keyed by manifestUrl + layout fingerprint (see
 *  ReaderSettings.layoutFingerprint), so a book reopened under settings/device dimensions it's
 *  already been swept for gets its exact page count instantly instead of re-sweeping.
 *
 *  A sweep of a long book runs for minutes, so its *partial* results are stored too (see
 *  [putPartial]) -- otherwise leaving the book mid-sweep discards every resource measured so far
 *  and the next session starts the book over, which on a 555-resource novel means the sweep may
 *  never get to finish at all. Partials live in the same table under a suffixed key rather than
 *  behind an `isComplete` column: the database falls back to destructive migration (see
 *  IshiReaderDatabase), so adding a column here would wipe every other cache -- positions,
 *  annotations, reading time -- for a row shape that's read and written whole either way. */
class ExactPageCountRepository(private val dao: ExactPageCountDao) {

    suspend fun get(cacheKey: String): Map<String, Int>? = withContext(Dispatchers.IO) {
        read(cacheKey)
    }

    suspend fun put(cacheKey: String, resourcePageCounts: Map<String, Int>) = withContext(Dispatchers.IO) {
        write(cacheKey, resourcePageCounts)
    }

    /** The partial results of an interrupted sweep for [cacheKey] (href -> page count for the
     *  resources it got through), or null if there's no sweep to resume. Deliberately *not*
     *  returned by [get]: a partial is not a page count for the book, and applying one would show
     *  a total that's wrong by however much of the book hasn't been measured yet. */
    suspend fun getPartial(cacheKey: String): Map<String, Int>? = withContext(Dispatchers.IO) {
        read(partialKey(cacheKey))
    }

    /** Checkpoints an in-progress sweep (see PageCountSweeper.sweep's onCheckpoint). Overwrites
     *  the previous checkpoint wholesale -- each one is a superset of the one before it. */
    suspend fun putPartial(cacheKey: String, resourcePageCounts: Map<String, Int>) =
        withContext(Dispatchers.IO) {
            write(partialKey(cacheKey), resourcePageCounts)
        }

    /** Drops [cacheKey]'s resume checkpoint, once its sweep has completed and been stored whole. */
    suspend fun clearPartial(cacheKey: String) = withContext(Dispatchers.IO) {
        dao.delete(partialKey(cacheKey))
    }

    /** Drops every cached sweep for [manifestUrl] regardless of which layout fingerprint it was
     *  swept under -- used by the reader's "Recalculate page numbers" action, since a bad sweep
     *  (e.g. a resource that hit PageCountSweeper's timeout and fell back to 1 page) has no other
     *  way to get cleared short of app data. Deletes by manifestUrl prefix rather than a single
     *  cacheKey since the current fingerprint isn't necessarily the only -- or the broken -- one
     *  cached for this book; the prefix covers partial checkpoints too, so a recalculate can't
     *  resume the very sweep it was asked to throw away. */
    suspend fun deleteForBook(manifestUrl: String) = withContext(Dispatchers.IO) {
        dao.deleteAllForManifest("$manifestUrl::")
    }

    private suspend fun read(key: String): Map<String, Int>? =
        dao.get(key)?.let { entity ->
            runCatching { Json.decodeFromString<Map<String, Int>>(entity.resourcePageCountsJson) }.getOrNull()
        }

    private suspend fun write(key: String, resourcePageCounts: Map<String, Int>) {
        dao.upsert(
            ExactPageCountEntity(
                cacheKey = key,
                resourcePageCountsJson = Json.encodeToString(resourcePageCounts),
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    private companion object {
        /** Distinguishes an interrupted sweep's checkpoint from the completed sweep for the same
         *  book+layout. Safe to append: a complete key is "$manifestUrl::$fingerprint", and a
         *  fingerprint is a "|"-joined list of layout inputs (see ReaderSettings.layoutFingerprint)
         *  that can never itself end in this suffix. */
        fun partialKey(cacheKey: String) = "$cacheKey::partial"
    }
}
