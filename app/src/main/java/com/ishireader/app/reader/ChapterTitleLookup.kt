package com.ishireader.app.reader

import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.flatten
import org.readium.r2.shared.util.Url

/**
 * Resolves "which chapter/section is this locator in?" -- the last table-of-contents entry (in
 * flattened document order, so nested sub-sections are considered too) whose target resource
 * doesn't come after the locator's own resource in the reading order. That's "which TOC entry's
 * span of the book contains this position," which is what most reader UIs mean by "chapter title"
 * even when the TOC nests sub-headings under a parent chapter link.
 *
 * [toc] is this publication's own [Publication.tableOfContents] for an EPUB, but a comic passes in
 * [buildComicToc]'s synthesized list instead -- the local CBZ parser never reads ComicInfo.xml, so
 * a comic's real [Publication.tableOfContents] is always empty.
 *
 * This is a prebuilt index rather than a plain lookup function because the obvious implementation
 * of that function was quadratic *and* allocation-heavy, and the reader called it from inside a
 * composition on every page turn. It walked the flattened TOC and, for each entry, called
 * `readingOrder.indexOfFirstWithHref(...)` -- a fresh linear scan of the reading order, where
 * every comparison goes through Readium's `Url.isEquivalent`, i.e. `normalize()` on *both* sides,
 * and each `normalize()` allocates a `Uri.Builder`, runs a `java.io.File` path normalization,
 * builds a `Uri` and re-parses a `Url`. On a 555-resource book with a 551-entry TOC that worked
 * out to roughly 150,000 such comparisons -- around 300,000 `File` path normalizations and over a
 * million allocations -- per call, which measured as 1.7s+ frames on the UI thread (and ~3.5s when
 * two landed in one frame, the overlay's own plus an annotation row's). Resolving the whole
 * reading-order-index -> title mapping once up front instead makes each lookup a single
 * normalize + hash + array read.
 */
class ChapterTitleIndex(publication: Publication, toc: List<Link>) {

    private val readingOrder: List<Link> = publication.readingOrder

    /** Normalized-url key -> the *first* reading-order index carrying it, matching the
     *  `indexOfFirstWithHref` this replaces (hence putIfAbsent: earlier entries win). */
    private val resourceIndexByKey: Map<Url, Int> = buildMap {
        readingOrder.forEachIndexed { index, link ->
            putIfAbsent(link.url().equivalenceKey(), index)
        }
    }

    /** The answer for every reading-order index, resolved once. A chapter title depends only on
     *  which *resource* the locator is in -- never on where inside it -- so this covers every
     *  locator the book can produce. */
    private val titleByResourceIndex: Array<String?> = run {
        // Flattened TOC in document order, each paired with the reading-order index it targets.
        // Entries pointing outside the reading order are dropped, same as the `?: continue` the
        // original scan used.
        val tocEntries: List<Pair<Int, String?>> = toc.flatten().mapNotNull { link ->
            val index = resourceIndexByKey[link.url().equivalenceKey()] ?: return@mapNotNull null
            index to link.title?.takeUnless { it.isBlank() }
        }

        // Replays the original scan per resource rather than collapsing it into one pass: the
        // running "best" may only move forward (`index in bestIndex..resourceIndex`), so a TOC
        // whose entries aren't in reading-order order resolves differently depending on which
        // resource is being asked about, and that can't be reduced to a single sweep without
        // changing the answer. It's O(readingOrder x toc) -- ~306k integer comparisons for the
        // book above -- but paid once at construction with no allocation, rather than per call.
        Array(readingOrder.size) { resourceIndex ->
            var best: String? = null
            var bestIndex = -1
            for ((index, title) in tocEntries) {
                if (index in bestIndex..resourceIndex) {
                    bestIndex = index
                    best = title
                }
            }
            best
        }
    }

    /** The chapter/section title containing [locator], or null if the TOC doesn't cover it (or the
     *  entry that does has a blank title). */
    fun titleFor(locator: Locator): String? {
        val index = resourceIndexByKey[locator.href.equivalenceKey()] ?: return null
        return titleByResourceIndex.getOrNull(index)
    }
}

/** The map key standing in for the `indexOfFirstWithHref` scans this file used to do, with exactly
 *  the same collision behavior as Readium's [Url.isEquivalent] -- which is `normalize() ==
 *  url.normalize()`. The normalized [Url] *is* the key: `Url.equals` compares the uri's string and
 *  requires the same concrete class (Url / AbsoluteUrl / RelativeUrl), and `Url.hashCode` is that
 *  same string's hash, so two urls land in one bucket and compare equal under exactly the
 *  conditions `isEquivalent` returns true for. Keying on the normalized string alone would instead
 *  wrongly equate a relative and an absolute url that normalize to the same text. */
private fun Url.equivalenceKey(): Url = normalize()
