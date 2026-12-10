@file:OptIn(ExperimentalReadiumApi::class)

package com.ishireader.app.reader

import android.net.Uri
import android.os.SystemClock
import androidx.fragment.app.FragmentManager
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import kotlin.coroutines.resume

/**
 * Measures a real, exact page count for every resource in [publication]'s reading order -- not
 * just chapters the user happens to visit -- by driving hidden (but attached and laid-out)
 * [EpubNavigatorFragment]s through the whole book and capturing Readium's own
 * scrollWidth/viewportWidth pagination measurement for each resource in turn. There's no
 * headless/off-screen measurement API in this Readium version (readium-navigator 3.1.1) -- the
 * internals that turn preferences into CSS (HtmlInjector/WebViewServer) are `internal` to
 * org.readium.r2.navigator.epub -- so reusing the real fragment/WebView stack via its public
 * factory is the only way to reproduce Readium's exact pagination math without reflecting into
 * internal classes. The host container is expected to be `View.INVISIBLE` (not `GONE`, which would
 * skip layout/measurement) and sized to match the real navigator's own content area, since the
 * measured viewport size is itself a layout input (see ReaderSettings.layoutFingerprint).
 *
 * Each resource costs a real WebView navigation, and a long book has hundreds of them, so the
 * sweep is minutes of work no matter what. Three things keep that bounded (all three matter on a
 * 555-resource web novel, where this used to take over half an hour):
 *
 *  - **One navigation per resource, not two.** An image that reflows the page after Readium's
 *    first measurement used to be caught by re-navigating to the same resource after a blind 400ms
 *    delay -- roughly tripling the cost of every resource to correct the minority that needed it.
 *    [Worker.settledPageCount] instead polls the live WebView over
 *    [EpubNavigatorFragment.evaluateJavascript], waiting on the actual image/font load state and
 *    reading the page count straight out of the DOM, so a text-only resource settles in one poll
 *    interval and an image-heavy one waits exactly as long as it actually needs.
 *  - **Several resources at once.** [sweep] splits the reading order into one contiguous slice per
 *    container in [containerIds] and drives a separate navigator through each. WebView's Blink
 *    main thread is shared across every WebView in the process, so this is not linear speedup --
 *    but a measurement is mostly *latency* (resource load, image decode, a visual-state callback,
 *    Readium's own 100ms location-notification debounce), and overlapping those is where the time
 *    comes back.
 *  - **Nothing measured twice.** [previouslyMeasured] seeds the results, so a sweep interrupted by
 *    the user leaving the book resumes from wherever its last checkpoint landed instead of
 *    starting the book over.
 */
class PageCountSweeper(
    private val publication: Publication,
    private val preferences: EpubPreferences
) {

    /** Runs the sweep, hosting one temporary fragment per entry in [containerIds] and removing
     *  them when done. Each resource gets up to [RESOURCE_TIMEOUT_MS] to report a page count
     *  before falling back to 1 page, so one stuck resource can't hang the whole sweep. Must be
     *  called from the main thread (fragment transactions require it), and must not switch
     *  dispatchers internally -- the shared result/progress state below is main-thread confined
     *  rather than locked.
     *
     *  [previouslyMeasured] is a partial result from an earlier, interrupted sweep of this same
     *  book+layout fingerprint (see ExactPageCountRepository.getPartial): any reading-order
     *  resource already in it is skipped, and it's included in both the progress reports and the
     *  returned map. [onCheckpoint] is called every [CHECKPOINT_INTERVAL_RESOURCES] resources --
     *  and once more, uncancellably, when the sweep ends for any reason, including the user backing
     *  out of the book -- with everything measured so far, so that work survives to seed the next
     *  run. [onProgress] is called after each resource finishes (or times out) with (resources
     *  known so far, total resources), so callers can show a determinate progress indicator
     *  instead of an indeterminate one.
     *
     *  [awaitIdle] is awaited before each resource is measured, letting the caller hold the sweep
     *  off while the reader is being actively used: measuring is real render work contending with
     *  the foreground navigator, which shows up as page-turn jank for the whole sweep. Gating per
     *  resource (rather than cancelling and restarting, which would throw away every count
     *  measured so far) keeps the contention to at most the resources already in flight when the
     *  reader is touched. */
    suspend fun sweep(
        fragmentManager: FragmentManager,
        containerIds: List<Int>,
        classLoader: ClassLoader,
        previouslyMeasured: Map<String, Int> = emptyMap(),
        awaitIdle: suspend () -> Unit = {},
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
        onCheckpoint: suspend (measured: Map<String, Int>) -> Unit = {}
    ): Map<String, Int> {
        val readingOrder = publication.readingOrder
        if (readingOrder.isEmpty()) return emptyMap()
        val total = readingOrder.size

        // Seeded from the resume map, but only with entries that are actually in *this* book's
        // reading order and actually hold a usable count -- a cached partial can outlive the file
        // it was measured from (same manifest URL, re-downloaded book).
        val results = HashMap<String, Int>(total)
        for (link in readingOrder) {
            val href = link.url().toString()
            previouslyMeasured[href]?.takeIf { it > 0 }?.let { results[href] = it }
        }
        var completed = results.size
        onProgress(completed, total)

        val remaining = readingOrder.filter { it.url().toString() !in results }
        if (remaining.isEmpty()) return results

        var sinceCheckpoint = 0
        // Called on the main thread by every worker (see the dispatcher note on [sweep]), so the
        // shared map and counters need no synchronization. The snapshot handed to [onCheckpoint] is
        // copied *before* suspending on it, so a worker recording a count while that write is in
        // flight can't mutate the map being serialized.
        suspend fun record(href: String, pages: Int) {
            if (results.put(href, pages) == null) {
                completed++
                onProgress(completed, total)
            }
            if (++sinceCheckpoint >= CHECKPOINT_INTERVAL_RESOURCES) {
                sinceCheckpoint = 0
                val snapshot = results.toMap()
                onCheckpoint(snapshot)
            }
        }

        val workerCount = containerIds.size.coerceAtMost(remaining.size)
        if (workerCount < 1) return results
        // Contiguous slices, not interleaved: each worker then walks neighbouring resources, which
        // Readium's own ViewPager has already instantiated as off-screen neighbours of the one
        // before it (offscreenPageLimit = pagePreloadDistance), so the next go() frequently lands
        // on an already-loaded WebView.
        val sliceSize = (remaining.size + workerCount - 1) / workerCount
        val slices = remaining.chunked(sliceSize)

        try {
            coroutineScope {
                slices.forEachIndexed { index, slice ->
                    launch {
                        Worker(
                            fragmentManager = fragmentManager,
                            containerId = containerIds[index],
                            tag = SWEEP_FRAGMENT_TAG_PREFIX + index,
                            classLoader = classLoader,
                            awaitIdle = awaitIdle,
                            record = ::record
                        ).run(slice)
                    }
                }
            }
        } finally {
            // Cancellation here is the normal case, not an error: the user left the book mid-sweep
            // (see ReaderActivity.pageCountSweepJob). Everything measured since the last checkpoint
            // would otherwise be thrown away, so flush it outside the cancelled job -- up to
            // CHECKPOINT_INTERVAL_RESOURCES resources of real render work per interrupted sweep, on
            // a book where the whole sweep is minutes long. Guarded: there's nothing left worth
            // crashing over once the sweep is already unwinding.
            val snapshot = results.toMap()
            withContext(NonCancellable) { runCatching { onCheckpoint(snapshot) } }
        }
        return results
    }

    /** One hidden navigator, driven through one contiguous slice of the reading order. Owns its
     *  own pagination continuation state, so workers never see each other's measurements. */
    private inner class Worker(
        private val fragmentManager: FragmentManager,
        private val containerId: Int,
        private val tag: String,
        private val classLoader: ClassLoader,
        private val awaitIdle: suspend () -> Unit,
        private val record: suspend (href: String, pages: Int) -> Unit
    ) {

        private var fragment: EpubNavigatorFragment? = null

        /** Fragment-free href string, not org.readium.r2.shared.util.Url -- Url.equals is a strict,
         *  non-normalized comparison of the raw URI string (see its own doc comment, which warns
         *  about exactly this and recommends `isEquivalent` instead), so a live pagination locator's
         *  href carrying so much as a fragment the reading-order Link itself never had -- or any
         *  other difference in exact string form -- silently fails `==` against this below. That's
         *  not a transient race: it fails the same way for the same resource on every sweep, so the
         *  affected resource permanently times out and falls back to 1 page no matter how many times
         *  the book is re-swept. Same fix as DynamicPageCountTracker's own onPageChanged matching. */
        private var awaitingHref: String? = null
        private var continuation: CancellableContinuation<Int>? = null

        /** How many times in a row [settledPageCount]'s JavaScript measurement has come back
         *  unusable. Once it reaches [MAX_JS_FAILURES] this worker stops trying it and settles
         *  every remaining resource the old way ([legacySettledPageCount]) -- a JS path that's
         *  broken for structural reasons (a Readium version whose injected scripts no longer expose
         *  the Android viewport bridge, say) would otherwise pay its timeout on every single
         *  resource before falling back anyway, making the sweep slower than not having it. */
        private var jsFailures = 0

        private val listener = object : EpubNavigatorFragment.PaginationListener {
            override fun onPageChanged(pageIndex: Int, totalPages: Int, locator: Locator) {
                if (totalPages > 0 && locator.href.toString().substringBefore("#") == awaitingHref) {
                    continuation?.takeIf { it.isActive }?.resume(totalPages)
                    continuation = null
                }
            }
        }

        suspend fun run(slice: List<Link>) {
            try {
                for (link in slice) {
                    val href = link.url().toString()
                    val locator = publication.locatorFromLink(link)
                    if (locator == null) {
                        // Recorded rather than skipped: an unlocatable resource can never be
                        // measured, so leaving it out of the results would make every resumed
                        // sweep retry it forever. 1 page is what DynamicPageCountTracker falls
                        // back to for a missing href anyway.
                        record(href, 1)
                        continue
                    }
                    awaitIdle()
                    val pages = if (fragment == null) measureFirst(link, locator) else measure(link, locator)
                    record(href, pages)
                }
            } finally {
                detach()
            }
        }

        /** Measures this worker's first resource, which doubles as attaching its navigator. The
         *  continuation is registered *before* the fragment is attached, so whichever
         *  onPageChanged fires first -- from the implicit navigation the non-null initialLocator
         *  triggers in EpubNavigatorFragment's own onViewCreated -- is the one this catches.
         *  Calling go() on top of that would race the implicit navigation rather than replace it. */
        private suspend fun measureFirst(link: Link, locator: Locator): Int {
            val fragmentFactory = EpubNavigatorFactory(publication = publication)
                .createFragmentFactory(
                    initialLocator = locator,
                    initialPreferences = preferences,
                    paginationListener = listener,
                    configuration = EpubNavigatorFragment.Configuration()
                )
            val created = fragmentFactory
                .instantiate(classLoader, EpubNavigatorFragment::class.java.name) as EpubNavigatorFragment
            fragment = created

            awaitingHref = link.url().toString().substringBefore("#")
            val firstPass = awaitPageCount {
                fragmentManager.beginTransaction().add(containerId, created, tag).commitNow()
            } ?: 0
            return settle(created, link, locator, firstPass)
        }

        private suspend fun measure(link: Link, locator: Locator): Int {
            val navigator = fragment ?: return 1
            awaitingHref = link.url().toString().substringBefore("#")
            val firstPass = awaitPageCount { navigator.go(locator, animated = false) } ?: 0
            return settle(navigator, link, locator, firstPass)
        }

        /** Waits for the next onPageChanged matching [awaitingHref], returning its totalPages (or
         *  null on timeout). [trigger] is run *after* the continuation is registered, so a
         *  navigation that reports back synchronously can't be missed. */
        private suspend fun awaitPageCount(trigger: () -> Unit): Int? =
            withTimeoutOrNull(RESOURCE_TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    continuation = cont
                    trigger()
                }
            }

        /** Reconciles Readium's own first reading ([firstPass]) with a settled re-measurement.
         *
         *  Readium's R2WebView.numPages (what onPageChanged reports) is computed live from the
         *  WebView's *current* scrollWidth at the moment notifyCurrentLocation happens to poll it
         *  -- and that resolves off a postVisualStateCallback the instant a frame is painted, not
         *  once every <img> in the resource has finished decoding and reflowed the page. An image
         *  without explicit width/height reserved in its markup grows the page *after* that first
         *  measurement lands, and nothing re-triggers notifyCurrentLocation during a headless
         *  sweep (no user scroll ever happens) to pick up the corrected, larger count -- so an
         *  image-containing resource's page count would otherwise silently stick at whatever it
         *  measured before its images finished loading, every single sweep.
         *
         *  Takes the larger of the two readings rather than trusting the later one outright: the
         *  settled reading comes from a different measurement path (the DOM, not Readium's own
         *  View-level arithmetic), so it's used to catch an under-count, never to talk one down. */
        private suspend fun settle(
            navigator: EpubNavigatorFragment,
            link: Link,
            locator: Locator,
            firstPass: Int
        ): Int {
            if (jsFailures < MAX_JS_FAILURES) {
                val settled = settledPageCount(navigator, link)
                if (settled != null) {
                    jsFailures = 0
                    return maxOf(firstPass, settled).coerceAtLeast(1)
                }
                // Only held against the JavaScript path when the navigation it was measuring
                // actually completed. A resource whose own pagination notification never arrived
                // (firstPass == 0) leaves the WebView showing something else, which this correctly
                // refuses to measure -- counting that as evidence the path is broken would let a
                // run of timeouts disable the fast path for the rest of the book.
                if (firstPass > 0) jsFailures++
            }
            return legacySettledPageCount(navigator, locator, firstPass)
        }

        /** Polls the live WebView until its layout has stopped moving, then returns the page count
         *  its DOM actually reports -- see [MEASURE_SCRIPT] for the arithmetic, which mirrors
         *  R2WebView.numPages. Null if the measurement can't be trusted (no WebView reachable,
         *  script error, or the WebView turns out to be showing a resource other than the one being
         *  measured), which sends [settle] to the slow path.
         *
         *  Two consecutive identical readings are required before accepting one, even once
         *  everything reports loaded: reading scrollWidth forces a synchronous layout, but an image
         *  whose `complete` flag flipped during this very poll may not have had its reflow
         *  accounted for yet, and one extra round-trip is far cheaper than being wrong.
         *
         *  Pending *images* hold the poll open (they're the whole reason this isn't a single
         *  reading), but a pending *font* only delays acceptance by a few more polls: a web font
         *  that errors, or a document.fonts implementation that never reports 'loaded', would
         *  otherwise park every single resource here until [SETTLE_TIMEOUT_MS] -- turning the
         *  fast path into one slower than the fallback it replaced. A page whose count hasn't
         *  budged across [PAGES_STABLE_POLLS] polls with every image already loaded isn't about to
         *  reflow. */
        private suspend fun settledPageCount(navigator: EpubNavigatorFragment, link: Link): Int? {
            val expected = resourceFileName(link.url().toString()) ?: return null
            val deadline = SystemClock.elapsedRealtime() + SETTLE_TIMEOUT_MS
            var stableAt = -1
            var stableRuns = 0
            var polls = 0
            while (true) {
                val raw = withTimeoutOrNull(JS_TIMEOUT_MS) {
                    navigator.evaluateJavascript(MEASURE_SCRIPT)
                } ?: return null
                val reading = Reading.parse(raw) ?: return null
                if (reading.resourceFileName != expected || reading.pages <= 0) return null
                polls++

                if (reading.pages == stableAt) {
                    stableRuns++
                } else {
                    stableAt = reading.pages
                    stableRuns = 1
                }
                val settledEnough = when {
                    reading.isSettled -> stableRuns >= 2
                    reading.pendingImages == 0 -> stableRuns >= PAGES_STABLE_POLLS
                    else -> false
                }
                if (settledEnough || SystemClock.elapsedRealtime() >= deadline) return reading.pages

                // Tight at first (the common case settles within a couple of polls), then backed
                // off: once a resource is clearly waiting on something slow, there's no value in
                // asking it 70 more times before the deadline.
                delay(if (polls < PAGES_STABLE_POLLS) SETTLE_POLL_INTERVAL_MS else SETTLE_POLL_BACKOFF_MS)
            }
        }

        /** Pre-JavaScript settle path, kept as the fallback for [settle]: wait a fixed delay for
         *  images to decode, then force a whole second measurement by re-issuing go() to the same
         *  locator (go() -> loadLocator -> onProgressionChanged -> notifyCurrentLocation runs even
         *  when already on this resource). Correct, but ~3x the cost of measuring once. */
        private suspend fun legacySettledPageCount(
            navigator: EpubNavigatorFragment,
            locator: Locator,
            firstPass: Int
        ): Int {
            delay(IMAGE_SETTLE_DELAY_MS)
            val secondPass = awaitPageCount { navigator.go(locator, animated = false) } ?: 0
            return maxOf(firstPass, secondPass).coerceAtLeast(1)
        }

        private fun detach() {
            continuation = null
            val attached = fragment ?: return
            fragment = null
            // Guarded: if the sweep was cancelled because the host Activity is being torn down
            // (see ReaderActivity.pageCountSweepJob), this cleanup can end up running after the
            // FragmentManager itself has already saved state or been destroyed, and a plain
            // commitNow() would throw in either case -- there's nothing left worth crashing over
            // at that point, the hidden fragment is going away with the rest of the Activity
            // regardless of whether this transaction actually runs.
            runCatching {
                fragmentManager.beginTransaction().remove(attached).commitNowAllowingStateLoss()
            }
        }
    }

    /** One [MEASURE_SCRIPT] result. [resourceFileName] identifies which resource the WebView was
     *  actually showing, so a measurement can never be attributed to the wrong one. */
    private data class Reading(
        val pendingImages: Int,
        val fontsReady: Boolean,
        val pages: Int,
        val resourceFileName: String
    ) {
        val isSettled: Boolean get() = pendingImages == 0 && fontsReady

        companion object {
            /** Parses the JSON string WebView.evaluateJavascript hands back -- a quoted,
             *  backslash-escaped JS string, or the literal "null" when the script didn't run. Only
             *  the surrounding quotes need undoing: every field is either a number or a URL path
             *  segment, so no escape sequence can appear inside one. */
            fun parse(raw: String): Reading? {
                val parts = raw.trim().removeSurrounding("\"").split('|')
                if (parts.size != 4) return null
                val pending = parts[0].toIntOrNull() ?: return null
                val pages = parts[2].toIntOrNull() ?: return null
                val name = resourceFileName(parts[3]) ?: return null
                return Reading(
                    pendingImages = pending,
                    fontsReady = parts[1] == "1",
                    pages = pages,
                    resourceFileName = name
                )
            }
        }
    }

    companion object {
        private const val SWEEP_FRAGMENT_TAG_PREFIX = "page_count_sweep_fragment_"

        /** Most workers [sweep] will ever run at once, i.e. how many navigators (and so how many
         *  WebViews, counting each one's off-screen neighbours) can be alive for measurement at the
         *  same time. The caller picks the actual number from the device's own capabilities (see
         *  ReaderActivity.sweepWorkerCount) and must pass a container id for each. */
        const val MAX_WORKERS = 4

        private const val RESOURCE_TIMEOUT_MS = 4_000L

        /** How often [sweep] hands its partial results to onCheckpoint. Small enough that an
         *  interrupted sweep loses seconds rather than minutes of work; large enough that
         *  serializing a few hundred entries isn't happening on every single resource. */
        private const val CHECKPOINT_INTERVAL_RESOURCES = 20

        /** How long to wait after a resource's first page-count measurement before forcing a second
         *  one on the fallback path (see Worker.legacySettledPageCount) -- long enough for a
         *  locally-bundled EPUB image to finish decoding and reflow the page, short enough not to
         *  badly bloat total sweep time across a few hundred resources. */
        private const val IMAGE_SETTLE_DELAY_MS = 400L

        /** Gap between [Worker.settledPageCount] polls. This is the *whole* per-resource settle cost
         *  for text-only content (two round-trips one interval apart), so it's deliberately around a
         *  frame rather than the old fixed 400ms -- an image-heavy resource just takes more polls. */
        private const val SETTLE_POLL_INTERVAL_MS = 32L

        /** Interval [Worker.settledPageCount] falls back to once a resource has clearly not settled
         *  in its first few polls -- see that function's own comment. */
        private const val SETTLE_POLL_BACKOFF_MS = 128L

        /** How many consecutive identical page counts [Worker.settledPageCount] accepts as settled
         *  when every image has loaded but fonts still report pending. */
        private const val PAGES_STABLE_POLLS = 4

        /** Ceiling on [Worker.settledPageCount]'s polling for one resource, after which its last
         *  reading is accepted as-is. Guards against content that never finishes loading (a remote
         *  image the book references but the device can't fetch, an animated GIF whose `complete`
         *  flag flaps) holding a worker on one resource indefinitely. */
        private const val SETTLE_TIMEOUT_MS = 2_500L

        /** Per-poll timeout on the JavaScript round-trip itself, which also covers the awaitLoaded()
         *  that EpubNavigatorFragment.evaluateJavascript does first. */
        private const val JS_TIMEOUT_MS = 1_500L

        /** Consecutive unusable JavaScript measurements before a worker gives up on that path --
         *  see Worker.jsFailures. */
        private const val MAX_JS_FAILURES = 3

        /** Measures the resource currently displayed in a WebView, as
         *  `pendingImages|fontsReady|pages|resourceFileName`.
         *
         *  The page count mirrors R2WebView.numPages -- `round(computeHorizontalScrollRange() /
         *  computeHorizontalScrollExtent())`, floored at 1 -- in DOM terms: scrollingElement's
         *  scrollWidth is that same content width in CSS pixels, and the Android-side viewport width
         *  divided by devicePixelRatio is that same client width in CSS pixels. Readium's own
         *  injected scripts compute their `pageWidth` from exactly that bridge (see
         *  assets/_scripts/src/utils.js, onViewportWidthChanged) rather than from window.innerWidth,
         *  because a non-integer device pixel ratio makes innerWidth disagree with what the
         *  navigator itself paginates against -- so this uses the bridge too, and only falls back to
         *  innerWidth if it isn't there.
         *
         *  `complete` is true for a failed image as well as a loaded one, which is what's wanted
         *  here: either way it can no longer change the layout. Fonts are checked for the same
         *  reason -- a reader font swapping in after the first measurement reflows the text just
         *  like a late image does. */
        private val MEASURE_SCRIPT = """
            (function () {
              try {
                var pending = 0;
                var images = document.images || [];
                for (var i = 0; i < images.length; i++) {
                  if (!images[i].complete) pending++;
                }
                var fontsReady = (!document.fonts || document.fonts.status === 'loaded') ? 1 : 0;
                var element = document.scrollingElement || document.documentElement;
                var viewport = (typeof Android !== 'undefined' && Android.getViewportWidth)
                  ? Android.getViewportWidth() / window.devicePixelRatio
                  : window.innerWidth;
                var pages = viewport > 0
                  ? Math.max(1, Math.round(element.scrollWidth / viewport))
                  : 0;
                var path = window.location.pathname;
                return pending + '|' + fontsReady + '|' + pages + '|' +
                  path.substring(path.lastIndexOf('/') + 1);
              } catch (e) {
                return 'error';
              }
            })()
        """.trimIndent()

        /** The last path segment of [href], percent-decoded and case-folded -- enough to tell
         *  whether a WebView is showing the resource being measured, without having to reconcile a
         *  reading-order href against a served URL (different bases, and potentially different
         *  percent-encoding of the same characters -- the problem Url.isEquivalent exists for). */
        private fun resourceFileName(href: String): String? =
            href.substringBefore('#')
                .substringAfterLast('/')
                .takeIf { it.isNotBlank() }
                ?.let { Uri.decode(it) }
                ?.lowercase()
    }
}
