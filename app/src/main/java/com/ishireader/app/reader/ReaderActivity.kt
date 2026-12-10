@file:OptIn(ExperimentalReadiumApi::class)

package com.ishireader.app.reader

import android.Manifest
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentTransaction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.ishireader.app.IshiReaderApp
import com.ishireader.app.R
import com.ishireader.app.data.model.PositionDisplayAlignment
import com.ishireader.app.data.model.PositionDisplayMode
import com.ishireader.app.data.model.PositionSlot
import com.ishireader.app.data.model.ReaderLayout
import com.ishireader.app.data.model.ReaderSettings
import com.ishireader.app.data.model.effectiveBackgroundHex
import com.ishireader.app.data.model.effectiveTextHex
import com.ishireader.app.data.model.forComicRendering
import com.ishireader.app.data.model.formatPercent
import com.ishireader.app.data.model.layoutFingerprint
import com.ishireader.app.data.model.roundPercent
import com.ishireader.app.data.model.toEpubPreferences
import com.ishireader.app.data.network.ApiResult
import com.ishireader.app.ui.reader.AnnotationsPanelSheet
import com.ishireader.app.ui.reader.BrightnessEdgeControl
import com.ishireader.app.ui.reader.ComicPageContextMenu
import com.ishireader.app.ui.reader.HighlightColorPopover
import com.ishireader.app.ui.reader.ImageViewerOverlay
import com.ishireader.app.ui.reader.NoteEditorDialog
import com.ishireader.app.ui.reader.ReaderSettingsSheet
import com.ishireader.app.ui.reader.ReadingTimerSheet
import com.ishireader.app.ui.reader.TocPanelSheet
import com.ishireader.app.ui.theme.IshiReaderTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.json.JSONObject
import org.readium.r2.navigator.DecorableNavigator
import org.readium.r2.navigator.OverflowableNavigator
import org.readium.r2.navigator.SelectableNavigator
import org.readium.r2.navigator.VisualNavigator
import org.readium.r2.navigator.epub.EpubDefaults
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.Selection
import org.readium.r2.navigator.html.HtmlDecorationTemplates
import org.readium.r2.navigator.preferences.ReadingProgression
import org.readium.r2.navigator.preferences.Spread
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.positions
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.util.Try
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.toUrl
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/** Drives HighlightColorPopover -- [anchorRect] is already converted to the ComposeView's local
 *  coordinate space (see ReaderActivity.overlayRectFor), null falls back to centering the popover.
 *  [existingHighlightId] is null when picking a color for a brand-new selection, non-null when
 *  re-coloring/deleting a highlight the user tapped (mirrors the website's SelectionPopover, which
 *  reuses the same swatch row for both, distinguished by pendingSelection.existing). */
private data class PendingHighlightPicker(
    val locator: Locator,
    val anchorRect: RectF?,
    val existingHighlightId: String? = null
)

/**
 * Downloads a book from the Ishi-Read server (see BookDownloadRepository -- the Go readium
 * server only streams an exploded manifest, it has no raw-file endpoint of its own, so the
 * actual bytes come from the Next.js app's /api/books/download route) into local storage, then
 * renders it with the Readium Kotlin toolkit's EPUB navigator from that local file. Opening a
 * local asset is the well-tested path in the toolkit; streaming a remote RWPM manifest directly
 * (the previous approach here) is fragile and has no offline support. Reading position still
 * syncs back to /api/userdata/position, keyed by the original manifestUrl string.
 *
 * Navigator setup (EpubNavigatorFactory -> createFragmentFactory -> instantiate) matches the
 * documented 3.1.x pattern at https://readium.org/kotlin-toolkit/3.1.2/guides/navigator/preferences/ --
 * confirmed against the docs site since the toolkit's 3.0 release replaced the old
 * EpubNavigatorFragment.createFactory() API with this two-step factory. AssetRetriever/
 * PublicationOpener signatures were not independently re-verified against 3.1.1's exact release
 * notes, so if either of those throws an unresolved-reference error, check
 * https://github.com/readium/kotlin-toolkit/blob/develop/docs/migration-guide.md for what changed.
 */
class ReaderActivity : FragmentActivity() {

    companion object {
        const val EXTRA_MANIFEST_URL = "manifest_url"
        const val EXTRA_TITLE = "title"

        /** Optional Locator (as JSON, Locator.toJSON().toString() shape) to open directly on,
         *  bypassing the usual saved-position lookup -- set when launched from the book detail
         *  screen's "jump to this annotation" action rather than the normal "Read" button. */
        const val EXTRA_INITIAL_LOCATOR = "initial_locator"
        private const val NAVIGATOR_FRAGMENT_TAG = "epub_navigator"

        /** HtmlDecorationTemplate always renders a tinted decoration's background at *this* alpha,
         *  overriding whatever alpha channel the tint color itself carries -- so this is the only
         *  place highlight/note fill opacity can actually be controlled from. */
        private const val ANNOTATION_DECORATION_ALPHA = 0.45

        /** How often [preservePositionAcross] polls currentLocator while waiting for a reflow to
         *  settle. See that function's own doc comment for why this replaced a fixed-delay wait. */
        private const val POSITION_PIN_POLL_INTERVAL_MS = 120L

        /** Safety-valve ceiling on how long [preservePositionAcross] will keep re-snapping before
         *  giving up -- guards against fighting a genuine user page-turn forever if the anchor can
         *  never be reproduced (e.g. its underlying text no longer exists after some other change). */
        private const val POSITION_PIN_TIMEOUT_MS = 3000L

        /** How long the reader has to go untouched before [PageCountSweeper] is allowed to measure
         *  its next resource (see [awaitReaderIdle]). Long enough to clear a page turn's own
         *  animation and reflow, short enough that normal reading -- where a page is on screen for
         *  many seconds -- still leaves the sweep almost all of that time to make progress. */
        private const val SWEEP_IDLE_THRESHOLD_MS = 2_000L

        /** Ceiling on the black scrim's opacity in [applyBrightness]'s "extra dim" zone (negative
         *  session brightness values) -- kept below 1.0 so text stays barely legible at the
         *  darkest setting instead of the screen going fully black, matching Moon+ Reader's own
         *  "extra dim" ceiling. */
        private const val MAX_DIM_SCRIM_ALPHA = 0.85f

        /** [lastPageCountFingerprint] sentinel for comics -- see [resolveExactPageCounts]'s comic
         *  fast path. Any fixed, non-null value works: comic page counts don't depend on layout
         *  settings or content-area size, so unlike EPUB's real fingerprints this never needs to
         *  change or be recomputed once set, just distinguished from "no fingerprint resolved yet"
         *  (null) and from an EPUB fingerprint (in case the same Activity instance were ever reused
         *  across books of different kinds, though it normally isn't). */
        private const val COMIC_FINGERPRINT = "comic"
    }

    private val app: IshiReaderApp by lazy { application as IshiReaderApp }

    private lateinit var progressOverlay: View
    private lateinit var progressBar: ProgressBar
    private lateinit var progressText: TextView
    private lateinit var composeOverlay: ComposeView
    private lateinit var readerContainer: View

    /** Hidden host for PageCountSweeper's off-screen navigator fragments -- see its own layout
     *  file comment for why it must be INVISIBLE rather than GONE. Padding is copied onto it from
     *  [readerContainer] before each sweep (see [resolveExactPageCounts]) and inherited by every
     *  slot inside it, so all workers measure at exactly the real navigator's content size. */
    private lateinit var readerSweepContainer: View

    /** The sweep slots declared inside [readerSweepContainer], one per possible parallel worker --
     *  see the layout file, and [sweepWorkerCount] for how many of them a given device actually
     *  gets used. Real resource ids rather than generated ones so a sweep fragment can survive
     *  process recreation; [PageCountSweeper.MAX_WORKERS] must not exceed this list's size. */
    private val sweepContainerIds = listOf(
        R.id.reader_sweep_slot_1,
        R.id.reader_sweep_slot_2,
        R.id.reader_sweep_slot_3,
        R.id.reader_sweep_slot_4
    )

    /** How many resources [PageCountSweeper] measures in parallel on this device.
     *
     *  Each worker is a whole navigator: its own ViewPager holding the resource being measured
     *  plus the off-screen neighbours Readium preloads around it, so the real cost of a worker is
     *  roughly three live WebViews. That buys less than linear speedup -- every WebView in the
     *  process shares one Blink main thread, so their layout work still serializes -- but a
     *  measurement is mostly waiting (resource load, image decode, a visual-state callback,
     *  Readium's own 100ms location-notification debounce), and that part does overlap.
     *
     *  Scaled by heap class rather than by CPU count alone, since what actually breaks on a small
     *  device is memory, not throughput: a low-RAM device sweeps one resource at a time exactly as
     *  before. Halved CPU count is the other bound -- there's no point running more measurement
     *  threads than there are cores to also keep the foreground reader responsive. */
    private val sweepWorkerCount: Int by lazy {
        val activityManager = getSystemService(ActivityManager::class.java)
        if (activityManager == null || activityManager.isLowRamDevice) return@lazy 1
        val byMemory = when {
            activityManager.memoryClass >= 512 -> 4
            activityManager.memoryClass >= 256 -> 3
            activityManager.memoryClass >= 128 -> 2
            else -> 1
        }
        minOf(
            PageCountSweeper.MAX_WORKERS,
            sweepContainerIds.size,
            byMemory,
            maxOf(1, Runtime.getRuntime().availableProcessors() / 2)
        )
    }

    /** Plain (non-remember) Compose state so it can be mutated from outside the composition --
     *  see setUpSettingsOverlay/applyReaderSettings. Compose's snapshot system observes writes to
     *  this the same way it would a remembered one. */
    private val readerSettingsState = mutableStateOf(ReaderSettings())

    /** Whether the open book is a comic (CBZ/Divina) -- known only once [publication] is loaded
     *  (see [showNavigator]), false until then. Drives [ReaderSettings.forComicRendering] (theme
     *  restricted to Light/Dark, defaulting Dark) and gates the wpm/word-count reading-speed UI in
     *  favor of a page-rate time-left (see setUpSettingsOverlay's comicSecondsLeft). */
    private val isComicState = mutableStateOf(false)

    /** Black-scrim opacity for the "extra dim" zone of [sessionBrightnessState] (negative values)
     *  -- see [applyBrightness]. Separate state so the drag gesture can update it every frame
     *  without going through a full settings copy/persist each time. */
    private val scrimAlphaState = mutableFloatStateOf(0f)

    /** Per-window screen brightness override for the reader, -1f..1f (0f..1f = normal backlight,
     *  -1f..0f = past-the-floor "extra dim" scrim -- see [applyBrightness]'s own doc comment).
     *  Null means "follow the system brightness." Deliberately NOT part of [ReaderSettings] / not
     *  persisted -- at user request, brightness always starts back at "follow system" the moment a
     *  book is opened ([openBook]); the left-edge drag only adjusts it for the rest of that
     *  reading session (surviving pause/resume within the session via [onResume], but reset on the
     *  next fresh [openBook] call). */
    private val sessionBrightnessState = mutableStateOf<Float?>(null)
    private var navigatorFragment: EpubNavigatorFragment? = null
    private var publication: Publication? = null

    /** Drives the chapter-title header and position indicator -- updated from the navigator's
     *  currentLocator flow alongside savePosition/readingTimerTracker below. */
    private val currentLocatorState = mutableStateOf<Locator?>(null)

    /** Publication.positions() walks every resource to build the position list, so it's computed
     *  once (off the main thread via lifecycleScope) rather than per-recomposition. Null until
     *  that finishes -- the page-count indicator just waits until then. */
    private val totalPositionsState = mutableStateOf<Int?>(null)

    /** The same positions() list totalPositionsState is sized from -- kept around (not just the
     *  count) so the scrub slider can resolve a dragged-to progression fraction back to a
     *  concrete Locator to navigate to. */
    private val publicationPositionsState = mutableStateOf<List<Locator>?>(null)

    /** Real, layout-aware page numbers -- see DynamicPageCountTracker's own doc comment. Built
     *  once [publication] is known (showNavigator), since it needs the reading order; mirrored
     *  into this Compose state from its own StateFlow the same way currentLocatorState etc. are. */
    private var dynamicPageCountTracker: DynamicPageCountTracker? = null
    private val dynamicPageCountState = mutableStateOf(DynamicPageCountState())

    /** Manga-only AniList chapter-progress auto-sync -- null for a non-comic book, or a comic
     *  whose series isn't AniList-linked (see MangaAniListProgressTracker's own doc comment). */
    private var mangaAniListProgressTracker: MangaAniListProgressTracker? = null

    /** Comic-only synthesized table of contents (see [buildComicToc]), sourced from
     *  ApiService.getReadingProgression's bookmarks (fetched once per book-open in
     *  [showNavigator]) -- the local CBZ parser never reads ComicInfo.xml, so
     *  [Publication.tableOfContents] itself is always empty for a comic. Reset to empty on every
     *  [showNavigator] call, same as isComicState. */
    private val comicTocState = mutableStateOf<List<Link>>(emptyList())

    /** The settings/device fingerprint (see ReaderSettings.layoutFingerprint) [dynamicPageCountTracker]
     *  currently has exact counts for (or is resolving), so [resolveExactPageCounts] can skip
     *  redundant work when nothing layout-affecting actually changed -- e.g. a non-layout settings
     *  tweak (theme) or a config-change callback that fires with the same size as before. */
    private var lastPageCountFingerprint: String? = null

    /** Serializes actual sweeps (never the cheap fingerprint/cache-check work above them) --
     *  [resolveExactPageCounts] can be called back-to-back many times a second (e.g. dragging a
     *  font-size/margin slider, whose onValueChange fires every tick, not just on release), and
     *  two overlapping calls both trying to add a fragment into [readerSweepContainer] at once
     *  would conflict. Each waiting call re-checks [lastPageCountFingerprint] once it acquires the
     *  lock, so a run of rapid calls collapses into at most one real sweep -- for whichever
     *  fingerprint was still current when its turn came up -- rather than queuing up N of them. */
    private val pageCountSweepMutex = Mutex()

    /** The in-flight [PageCountSweeper.sweep] call, if any -- cancelled from [onPause] when the
     *  Activity is finishing, so leaving the book mid-sweep stops the sweep and discards its
     *  progress instead of racing the fragment/WebView teardown that follows (letting the sweep's
     *  own coroutine cancellation happen later, via lifecycleScope's automatic ON_DESTROY cleanup,
     *  was too late -- by the time it ran, the FragmentManager was already gone, crashing on the
     *  hidden sweep fragment's removal in PageCountSweeper's own finally block). */
    private var pageCountSweepJob: Job? = null

    /** When the reader was last navigated (elapsed-realtime, so it isn't affected by wall-clock
     *  changes) -- the signal [awaitReaderIdle] gates the page-count sweep on. Updated from the
     *  foreground navigator's currentLocator, which covers every way the visible page actually
     *  changes: tap/swipe page turns, TOC and scrub-bar jumps, and the initial load. The hidden
     *  sweep fragment has its own separate currentLocator, so its navigations can't feed back in
     *  here and starve the sweep it's gating. Seeded at construction rather than 0 so the sweep
     *  also holds off through the book's own initial render, which it would otherwise race (the
     *  sweep is kicked off from showNavigator, before the currentLocator collector below has
     *  necessarily emitted anything to back it off with). */
    private var lastReaderNavigationAtMs: Long = SystemClock.elapsedRealtime()

    private val readingTimerTracker: ReadingTimerTracker by lazy {
        ReadingTimerTracker(lifecycleScope, app.readingTimerRepository, app.completedReadsRepository)
    }
    private val annotationsController: AnnotationsController by lazy {
        AnnotationsController(
            scope = lifecycleScope,
            annotationsRepository = app.annotationsRepository,
            notesRepository = app.notesRepository,
            chapterTitleFor = ::chapterTitleFor
        )
    }

    /** Cached [ChapterTitleIndex] and the (publication, toc) pair it was built from. Compared by
     *  identity, not equality: both operands are stable instances (Readium's tableOfContents is a
     *  val on a data class, comicTocState holds one list until it's replaced wholesale), and a
     *  deep list comparison would reintroduce per-call cost on the very path this exists to make
     *  cheap. Rebuilt only when either side actually changes -- i.e. once per book, plus once more
     *  for a comic when its synthesized TOC lands. */
    private var chapterTitleIndex: ChapterTitleIndex? = null
    private var chapterTitleIndexSource: Pair<Publication, List<Link>>? = null

    /** The chapter/section title containing [locator] -- the single entry point for all four
     *  callers (the overlay's chapter pill, the annotations panel, and AnnotationsController's own
     *  row labelling), so none of them can accidentally rebuild the index. */
    private fun chapterTitleFor(locator: Locator): String? {
        val pub = publication ?: return null
        val toc = if (isComicState.value) comicTocState.value else pub.tableOfContents
        val source = chapterTitleIndexSource
        if (source == null || source.first !== pub || source.second !== toc) {
            chapterTitleIndex = ChapterTitleIndex(pub, toc)
            chapterTitleIndexSource = pub to toc
        }
        return chapterTitleIndex?.titleFor(locator)
    }

    /** Plain mutableStateOf, same reasoning as readerSettingsState -- these are written from
     *  outside the composition (the selection ActionMode callback, the decoration-tap listener). */
    private val pendingNewNoteLocator = mutableStateOf<Locator?>(null)
    private val pendingHighlightColorPicker = mutableStateOf<PendingHighlightPicker?>(null)
    private val activeNoteEditId = mutableStateOf<String?>(null)
    private val pendingImageOverlay = mutableStateOf<TappedImage?>(null)

    /** Anchor point (composeOverlay-local, same coordinate space [overlayRectFor] converts into)
     *  for [ComicPageContextMenu] -- set by [comicLongPressDetector] on a long-press, null when the
     *  menu is closed. Comic-only: a comic page has no selectable text for
     *  [AnnotationSelectionActionModeCallback]'s native WebView selection toolbar to anchor to, so
     *  this is that menu's long-press-driven equivalent. */
    private val pendingComicContextMenu = mutableStateOf<PointF?>(null)

    /** Mirrors the website's returnLocator (StatefulAnnotationsContainer/StatefulReaderFooter):
     *  the locator we were at right before jumping to an annotation from the panel, so a "return
     *  to position" affordance can undo that jump. Cleared once the return happens -- there's no
     *  auto-timeout, same as the website. */
    private val returnLocatorState = mutableStateOf<Locator?>(null)

    /** Bumped by every explicit navigation this Activity issues -- a preservePositionAcross
     *  correction, or the user tapping TOC/scrub/annotations/return-to-position (see [navigateTo])
     *  -- so a running correction loop can tell a newer navigation has superseded it and stop
     *  fighting it. Mirrors the website's submitGenerationRef, broadened the same way. */
    private var navigationGeneration = 0

    /** Moon+ Reader-style immersive reading: hidden by default, revealed by a center tap (see
     *  ChromeTapInputListener) -- also drives whether the system bars are shown. */
    private val chromeVisible = mutableStateOf(false)

    private fun setChromeVisible(visible: Boolean) {
        chromeVisible.value = visible
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (visible) {
            // Must reset behavior back to default before showing -- BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            // (set below when hiding) stays set on the controller until something changes it. If it's
            // still active on this show() call, the system reveals the bars as a transient/swipe-style
            // overlay: visually present at full height, but WindowInsets stays 0 since transient bars
            // are defined to float over content instead of pushing it -- confirmed via logging
            // (ReaderInsets) that every show() after the first hide() got stuck at 0 with none of the
            // per-frame animation samples hide() produces, i.e. it wasn't animating a real inset change
            // at all. This is what caused the bottom bar to render with no padding and collide with a
            // legacy 3-button nav bar.
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onResume() {
        super.onResume()
        readingTimerTracker.onResumed()
        applyBrightness(sessionBrightnessState.value)
    }

    /** Volume-down/up turn pages instead of adjusting media volume when the "Volume buttons turn
     *  pages" reader setting is on -- checked here rather than onKeyDown/onKeyUp since a bare
     *  onKeyDown override never sees KEYCODE_VOLUME_* at all (the system intercepts those for the
     *  volume UI before they'd reach it); dispatchKeyEvent runs early enough to claim them first.
     *  Only ACTION_DOWN triggers a turn -- otherwise the matching ACTION_UP would double it. Same
     *  goForward/goBackward call the tap-zone edges use (see ChromeTapInputListener), so this works
     *  in both paginated and scrolled layout. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isVolumeKey = event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_UP
        if (readerSettingsState.value.volumeButtonsPageTurn && isVolumeKey) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                val overflow = navigatorFragment as? OverflowableNavigator
                if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                    overflow?.goForward(animated = true)
                } else {
                    overflow?.goBackward(animated = true)
                }
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    /** Readium's InputListener (see ChromeTapInputListener/ImageTapInputListener) only ever
     *  delivers tap/drag/key events -- there is no long-press hook anywhere in the 3.1.1 navigator
     *  API, and the bundled reflowable-page JS only distinguishes a tap from a drag by movement
     *  past a 6px threshold, never by hold duration, so a stationary long-press produces neither an
     *  onTap nor an onDrag callback for the app to observe. Snooping at the Activity level (instead
     *  of trying to reach into the navigator's own WebView/ViewPager hierarchy) sidesteps needing to
     *  know anything about that internal view structure: every touch reaches here before Android's
     *  normal view-tree dispatch, and passing it to super afterwards leaves that dispatch completely
     *  unmodified, so this can't interfere with existing tap-to-turn/tap-to-reveal-chrome behavior.
     *  Comic-only, since EPUB text already gets a long-press menu for free via the WebView's native
     *  text-selection gesture (see AnnotationSelectionActionModeCallback). */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (isComicState.value) {
            comicLongPressDetector.onTouchEvent(ev)
        }
        return super.dispatchTouchEvent(ev)
    }

    private val comicLongPressDetector by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onLongPress(e: MotionEvent) {
                val overlayLocation = IntArray(2)
                composeOverlay.getLocationInWindow(overlayLocation)
                pendingComicContextMenu.value = PointF(e.x - overlayLocation[0], e.y - overlayLocation[1])
            }
        })
    }

    override fun onPause() {
        super.onPause()
        readingTimerTracker.onPaused()
        // Cancel any in-flight page-count sweep as soon as we know the book is being exited --
        // still well before FragmentManager/WebView teardown, unlike waiting for lifecycleScope's
        // own ON_DESTROY-triggered cancellation (see pageCountSweepJob's doc comment).
        if (isFinishing) {
            pageCountSweepJob?.cancel()
        }
        // CLAUDE-ADDED: notifyCurrentLocation() debounces 100ms on the fragment's own
        // viewLifecycleOwner scope before currentLocator (and so savePosition) ever sees a page
        // change -- a page turned right before backing out of the reader can have that debounce
        // cancelled by view teardown before it fires, silently dropping the final position (see
        // Home's Last Series Read, which is driven by this). Flushing here, in onPause (still well
        // before the fragment's view/lifecycleScope are torn down), forces that pending change to
        // land in currentLocator -- and from there into savePosition below -- immediately instead.
        navigatorFragment?.flushPendingLocationNotification()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Required for WindowInsetsControllerCompat.show()/hide() (see setChromeVisible) to reliably
        // animate real system-bar insets on every API level/OEM skin. Without this the window only
        // draws edge-to-edge where the platform forces it (targetSdk 35 on API 35+ devices); anywhere
        // else decorFitsSystemWindows defaults to true, content isn't laid out full-screen to begin
        // with, and show()/hide() only move the bars visually without producing a real WindowInsets
        // change underneath -- exactly the stuck-at-0/no-animation symptom the cached-inset workaround
        // below papers over rather than fixes.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_reader)
        title = intent.getStringExtra(EXTRA_TITLE)

        // Lock rotation to whatever orientation the reader was opened in -- device tilt no
        // longer flips the page layout underneath the reader; only the explicit rotate button
        // (see toggleOrientationPreservingPosition) does. The manifest already declares
        // configChanges for orientation/screenSize, so this doesn't recreate the Activity.
        requestedOrientation = currentOrientationLock()

        progressOverlay = findViewById(R.id.reader_progress_overlay)
        progressBar = findViewById(R.id.reader_progress_bar)
        progressText = findViewById(R.id.reader_progress_text)
        composeOverlay = findViewById(R.id.reader_compose_overlay)
        readerContainer = findViewById(R.id.reader_container)
        readerSweepContainer = findViewById(R.id.reader_sweep_container)

        val manifestUrl = intent.getStringExtra(EXTRA_MANIFEST_URL)
        if (manifestUrl == null) {
            Toast.makeText(this, "Missing book manifest URL", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        if (savedInstanceState == null) {
            openBook(manifestUrl)
        }
    }

    private fun openBook(manifestUrl: String) {
        showSyncingOverlay()
        lifecycleScope.launch {
            // Format (EPUB vs comic) isn't known yet at this point -- guess EPUB for this early,
            // pre-parse container appearance; showNavigator reloads with the correct format-scoped
            // settings as soon as isComicState is determined, before anything else reads them.
            readerSettingsState.value = app.readerPreferencesStore.settings(isComic = false).first()
            applyContainerAppearance(readerSettingsState.value)
            // Always starts a fresh book-open at the system brightness, per user request --
            // any left-edge adjustment from a previous session is intentionally not restored here.
            sessionBrightnessState.value = null
            applyBrightness(null)
            val localFile = ensureDownloaded(manifestUrl) ?: return@launch
            showSyncingOverlay()
            openPublication(localFile, manifestUrl)
        }
    }

    /** Per-window screen brightness override, independent of the OS brightness slider -- see
     *  sessionBrightnessState's own doc comment for the -1f..1f range/"extra dim" split. Reapplied
     *  in onResume too: window attributes aren't guaranteed to survive every pause/resume on every
     *  OEM skin, so this re-asserts rather than assuming it stuck. */
    private fun applyBrightness(value: Float?) {
        window.attributes = window.attributes.apply {
            screenBrightness = when {
                value == null -> WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                value >= 0f -> value.coerceIn(0f, 1f)
                else -> 0f
            }
        }
        scrimAlphaState.floatValue = if (value != null && value < 0f) (-value).coerceIn(0f, 1f) * MAX_DIM_SCRIM_ALPHA else 0f
    }

    /** Seeds the brightness gesture's starting point when [sessionBrightnessState] is still null
     *  (follow-system) -- reads the OS's own current backlight level so the first drag continues
     *  smoothly from what's already on screen instead of jumping to an arbitrary default. Reading
     *  this system setting needs no permission (only writing one does). */
    private fun currentSystemBrightnessFraction(): Float =
        (Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f).coerceIn(0f, 1f)

    /** [ReaderSettings.verticalMargin] has no Readium preference counterpart -- applied directly
     *  as padding on the navigator's own container view instead (see ReaderSettings' doc comment
     *  for why). That padding is outside the WebView, so it doesn't pick up the page's own
     *  background color automatically -- without this it shows through as a plain white bar
     *  regardless of the active reader theme, so the container's own background is kept in sync
     *  with [ReaderSettings.effectiveBackgroundHex] too (falling back to white, ReadiumCSS's own
     *  default, when theme is null/"Auto"). Safe to call before the navigator fragment exists --
     *  padding and background on the container are independent of when its child view gets attached. */
    private fun applyContainerAppearance(settings: ReaderSettings) {
        val px = (settings.verticalMargin * resources.displayMetrics.density).roundToInt()
        readerContainer.setPadding(readerContainer.paddingLeft, px, readerContainer.paddingRight, px)
        readerContainer.setBackgroundColor(android.graphics.Color.parseColor(settings.effectiveBackgroundHex() ?: "#FFFFFF"))
    }

    /** [Selection.rect]/[DecorableNavigator.OnActivatedEvent.rect] are documented as "in the
     *  coordinate of the navigator view" -- i.e. relative to VisualNavigator.publicationView (the
     *  WebView pager), not this Activity's root or the ComposeView overlay HighlightColorPopover
     *  actually draws into. composeOverlay and the navigator's container are full-size siblings in
     *  the same root FrameLayout, so the only difference between the two coordinate spaces is
     *  publicationView's own on-screen offset within that container (nonzero once vertical margin
     *  padding pushes it down) -- measured fresh each call since that offset can change. */
    private fun overlayRectFor(rect: RectF?): RectF? {
        if (rect == null) return null
        val publicationView = (navigatorFragment as? VisualNavigator)?.publicationView ?: return null

        val navigatorLocation = IntArray(2)
        publicationView.getLocationInWindow(navigatorLocation)
        val overlayLocation = IntArray(2)
        composeOverlay.getLocationInWindow(overlayLocation)

        val dx = (navigatorLocation[0] - overlayLocation[0]).toFloat()
        val dy = (navigatorLocation[1] - overlayLocation[1]).toFloat()
        return RectF(rect.left + dx, rect.top + dy, rect.right + dx, rect.bottom + dy)
    }

    /** Returns the local file for this book, downloading it first if it isn't already cached.
     *  Returns null (and finishes the activity) if the download fails. */
    private suspend fun ensureDownloaded(manifestUrl: String): File? {
        app.bookDownloadRepository.localFileFor(manifestUrl)?.let { return it }

        showDownloadProgress()
        val result = app.bookDownloadRepository.download(manifestUrl) { bytesRead, totalBytes ->
            runOnUiThread { updateDownloadProgress(bytesRead, totalBytes) }
        }

        return when (result) {
            is ApiResult.Success -> result.data
            is ApiResult.Failure -> {
                toastAndFinish(result.message)
                null
            }
        }
    }

    private fun showDownloadProgress() {
        progressOverlay.visibility = View.VISIBLE
        progressBar.isIndeterminate = true
        progressText.setText(R.string.reader_downloading)
    }

    private fun showSyncingOverlay() {
        progressOverlay.visibility = View.VISIBLE
        progressBar.isIndeterminate = true
        progressText.setText(R.string.reader_syncing)
    }

    private fun updateDownloadProgress(bytesRead: Long, totalBytes: Long) {
        if (totalBytes <= 0) {
            progressBar.isIndeterminate = true
            return
        }
        progressBar.isIndeterminate = false
        val percent = ((bytesRead * 100) / totalBytes).toInt()
        progressBar.progress = percent
        progressText.text = getString(R.string.reader_downloading) + " $percent%"
    }

    private suspend fun openPublication(localFile: File, manifestUrl: String) {
        val url = localFile.toUrl()

        val httpClient = DefaultHttpClient()
        val assetRetriever = AssetRetriever(contentResolver, httpClient)
        val publicationParser = FixedLayoutComicPublicationParser(
            DefaultPublicationParser(
                context = this,
                httpClient = httpClient,
                assetRetriever = assetRetriever,
                pdfFactory = null
            )
        )
        val publicationOpener = PublicationOpener(publicationParser)

        val asset = when (val result = assetRetriever.retrieve(url)) {
            is Try.Success -> result.value
            is Try.Failure -> return toastAndFinish("Couldn't open book: ${result.value}")
        }

        val publication = when (val result = publicationOpener.open(asset, allowUserInteraction = false)) {
            is Try.Success -> result.value
            is Try.Failure -> return toastAndFinish("Couldn't open book: ${result.value}")
        }

        val initialLocator = intent.getStringExtra(EXTRA_INITIAL_LOCATOR)
            ?.let { runCatching { Locator.fromJSON(JSONObject(it)) }.getOrNull() }
            ?: fetchSavedLocator(manifestUrl)
        showNavigator(publication, initialLocator, manifestUrl)
    }

    /** Reads the best-known position (PositionRepository tries a quick server refresh first, then
     *  falls back to Room -- safe offline) and bridges its kotlinx.serialization JSON into the
     *  org.json shape Locator.fromJSON expects, since Readium's own model classes parse from
     *  org.json. */
    private suspend fun fetchSavedLocator(manifestUrl: String): Locator? {
        val locatorJson = app.positionRepository.getPosition(manifestUrl) ?: return null
        return runCatching { Locator.fromJSON(JSONObject(locatorJson.toString())) }.getOrNull()
    }

    private suspend fun showNavigator(publication: Publication, initialLocator: Locator?, manifestUrl: String) {
        progressOverlay.visibility = View.GONE
        this.publication = publication
        isComicState.value = publication.metadata.conformsTo.contains(Publication.Profile.DIVINA)
        // Reload now that the real format is known -- EPUB and comic settings are persisted
        // entirely separately (see ReaderPreferencesStore) so theme/reading-direction/etc picked
        // for one format never bleeds into the other.
        readerSettingsState.value = app.readerPreferencesStore.settings(isComicState.value).first()
        applyContainerAppearance(readerSettingsState.value.forComicRendering(isComicState.value))
        comicTocState.value = emptyList()

        val pageCountTracker = DynamicPageCountTracker(publication)
        dynamicPageCountTracker = pageCountTracker
        pageCountTracker.state.onEach { dynamicPageCountState.value = it }.launchIn(lifecycleScope)
        lifecycleScope.launch { resolveExactPageCounts() }

        // CLAUDE-ADDED: One reading-progression fetch per comic open, shared by two things the
        // local CBZ parser can't provide on its own (it never reads ComicInfo.xml): the
        // synthesized TOC/chapter-title source (comicTocState, see buildComicToc) and
        // MangaAniListProgressTracker's chapter-advance bookmarks. Previously the AniList tracker
        // fetched this same endpoint itself; consolidated here so an AniList-linked comic doesn't
        // make the request twice. Reading direction itself is no longer auto-detected from this
        // response -- see ComicReadingDirection's doc comment -- so unlike the TOC/AniList uses,
        // nothing here waits on it or re-submits preferences once it lands.
        if (isComicState.value) {
            val progressTracker = MangaAniListProgressTracker(app.libraryPrefsRepository, app.aniListRepository, lifecycleScope)
            mangaAniListProgressTracker = progressTracker
            // Deliberately NOT pageCountTracker.state.onEach { state.currentPage } here -- that
            // field is only ever updated by EpubNavigatorFragment's deprecated PaginationListener
            // callback, which exactPageFraction's own doc comment already flags as unreliable
            // relative to the currentLocator stream (every other page-driven consumer in this file
            // -- the footer, the slider, exactPageFraction/savePosition -- uses dynamicPageForLocator
            // off currentLocator instead, never this field). For comics that callback doesn't fire
            // at all, so AniList progress is hooked into the currentLocator.onEach block below
            // instead, once it's set up.

            lifecycleScope.launch {
                // CLAUDE-ADDED: Routed through a cached repository (rather than calling
                // app.network.api.getReadingProgression directly) so a comic opened offline still
                // gets a chapter title pill from whatever this endpoint last returned, instead of
                // silently getting none -- see ComicReadingProgressionRepository's own doc comment.
                val body = app.comicReadingProgressionRepository.getReadingProgression(manifestUrl)
                comicTocState.value = buildComicToc(publication.readingOrder, body?.bookmarks.orEmpty())
                progressTracker.start(app.libraryRepository.findCached(manifestUrl), body?.bookmarks.orEmpty())
            }
        }

        lifecycleScope.launch {
            val positions = publication.positions()
            publicationPositionsState.value = positions
            totalPositionsState.value = positions.size
        }

        if (supportFragmentManager.findFragmentByTag(NAVIGATOR_FRAGMENT_TAG) != null) return

        val selectionCallback = AnnotationSelectionActionModeCallback(
            scope = lifecycleScope,
            navigatorProvider = { navigatorFragment as? SelectableNavigator },
            onHighlight = { selection: Selection ->
                pendingHighlightColorPicker.value = PendingHighlightPicker(
                    locator = selection.locator,
                    anchorRect = overlayRectFor(selection.rect)
                )
            },
            onNote = { locator -> pendingNewNoteLocator.value = locator },
            onBookmark = { locator -> annotationsController.addBookmark(locator) },
            onCopy = { locator -> copyToClipboard(locator.text.highlight) },
            isDictionaryConfigured = { readerSettingsState.value.dictionaryAppComponent != null },
            onDictionary = { locator -> launchDictionaryLookup(locator.text.highlight) }
        )

        // Comics get Spread.AUTO (two-page landscape spreads) as a *default*, not a submitted
        // preference -- EpubPreferences.spread's own require() rejects AUTO outright (see
        // ReaderSettings.toEpubPreferences' doc comment), but EpubSettingsResolver falls back to
        // this default whenever preferences.spread is null, which it always is here.
        val navigatorFactory = EpubNavigatorFactory(
            publication = publication,
            configuration = EpubNavigatorFactory.Configuration(
                defaults = EpubDefaults(spread = if (isComicState.value) Spread.AUTO else null)
            )
        )
        val fragmentFactory = navigatorFactory.createFragmentFactory(
            initialLocator = initialLocator,
            initialPreferences = readerSettingsState.value.forComicRendering(isComicState.value).toEpubPreferences(isComic = isComicState.value),
            paginationListener = pageCountTracker,
            configuration = EpubNavigatorFragment.Configuration(
                selectionActionModeCallback = selectionCallback,
                decorationTemplates = HtmlDecorationTemplates.defaultTemplates(alpha = ANNOTATION_DECORATION_ALPHA)
            )
        )
        val fragment = fragmentFactory.instantiate(classLoader, EpubNavigatorFragment::class.java.name)

        supportFragmentManager.commitNow {
            replace(R.id.reader_container, fragment, NAVIGATOR_FRAGMENT_TAG)
        }

        navigatorFragment = fragment as EpubNavigatorFragment
        if (isComicState.value) {
            navigatorFragment!!.pagePreloadDistance = readerSettingsState.value.mangaPreloadPages
        }
        var lastDecoratedHref: String? = null
        navigatorFragment!!.currentLocator
            .onEach { locator ->
                currentLocatorState.value = locator
                lastReaderNavigationAtMs = SystemClock.elapsedRealtime()
                savePosition(locator)
                // Same real, layout-aware page/total fraction savePosition caches as "exact" --
                // preferred over locator.locations.totalProgression for wpm sampling too, since
                // totalProgression is chunk-weighted off Publication.positions (see pageFraction's
                // doc comment), not actual rendered pages, and can disagree with real page density
                // enough per chapter to make a wholly plausible-looking sample's implied wpm wrong
                // by multiples. Null (scroll mode, or the per-resource sweep hasn't finished) falls
                // back to the same totalProgression ReadingTimerTracker always used.
                val exactProgression = exactPageFraction(
                    dynamicPageCountState.value.takeIf { readerSettingsState.value.layout != ReaderLayout.SCROLLED },
                    locator
                )
                readingTimerTracker.onLocatorChanged(locator, exactProgression)
                // Same locator-derived page number exactProgression above already computes this
                // way rather than trusting pageCountTracker.state.currentPage -- see the comic-setup
                // block's own comment on why AniList progress can't use that field either.
                mangaAniListProgressTracker?.let { tracker ->
                    dynamicPageForLocator(dynamicPageCountState.value, locator)?.let { page ->
                        tracker.onPageChanged(page, dynamicPageCountState.value.totalPages)
                    }
                }
                // Belt-and-suspenders against decorations silently missing on a chapter that
                // wasn't the visible one yet when annotationsController.start() first fetched and
                // applied them (Readium's own re-apply-on-load only fires for a resource the very
                // moment its WebView finishes loading, which annotations fetched over the network
                // can easily race) -- forcing one more applyDecorations() while this href is
                // definitely the loaded page uses the exact same code path that already reliably
                // decorates the chapter the reader opens on.
                val href = locator.href.toString()
                if (href != lastDecoratedHref) {
                    lastDecoratedHref = href
                    annotationsController.reapplyDecorations()
                }
            }
            .launchIn(lifecycleScope)

        val decorationListener = object : DecorableNavigator.Listener {
            override fun onDecorationActivated(event: DecorableNavigator.OnActivatedEvent): Boolean {
                when (event.group) {
                    ANNOTATIONS_GROUP_HIGHLIGHTS -> pendingHighlightColorPicker.value = PendingHighlightPicker(
                        locator = event.decoration.locator,
                        anchorRect = overlayRectFor(event.rect),
                        existingHighlightId = event.decoration.id
                    )
                    ANNOTATIONS_GROUP_NOTES -> activeNoteEditId.value = event.decoration.id
                    else -> return false
                }
                return true
            }
        }
        val decorableNavigator = navigatorFragment as DecorableNavigator
        decorableNavigator.addDecorationListener(ANNOTATIONS_GROUP_HIGHLIGHTS, decorationListener)
        decorableNavigator.addDecorationListener(ANNOTATIONS_GROUP_NOTES, decorationListener)

        val visualNavigator = navigatorFragment as VisualNavigator
        val chromeTapListener = ChromeTapInputListener(visualNavigator) { setChromeVisible(!chromeVisible.value) }
        visualNavigator.addInputListener(
            // A comic page is itself one full-frame <img> in the reused EpubNavigatorFragment
            // WebView, so ImageTapInputListener's element-under-tap query would match on almost
            // every tap -- including the middle third ChromeTapInputListener needs for its own
            // tap-to-reveal zone -- and swallow it as an "image tap" before chrome toggling ever
            // runs. ImageTapInputListener only makes sense for a picture embedded in EPUB text, so
            // comics skip straight to the chrome/page-turn listener instead.
            if (isComicState.value) {
                chromeTapListener
            } else {
                ImageTapInputListener(
                    fragment = navigatorFragment!!,
                    publication = publication,
                    scope = lifecycleScope,
                    fallback = chromeTapListener,
                    onImageTapped = { pendingImageOverlay.value = it }
                )
            }
        )
        setChromeVisible(false)

        lifecycleScope.launch {
            readingTimerTracker.start(manifestUrl, publication)
            // Loading (download/parse) can finish after the Activity has already left RESUMED --
            // e.g. the user backed out while the book was still opening. Only (re)start the ticker
            // if we're still actually in the foreground; otherwise the real onResume() will start
            // it once we're back, same as any other cold open. Without this check the ticker was
            // starting unconditionally here and never getting a matching onPause() to stop it,
            // ticking away in the background indefinitely and inflating the stored reading time.
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                readingTimerTracker.onResumed()
            }
        }
        lifecycleScope.launch { annotationsController.start(manifestUrl, decorableNavigator) }

        setUpSettingsOverlay()
    }

    /** Always-on-top gear/timer/annotations buttons, plus the sheets/dialogs they open; set up
     *  once the navigator fragment exists, since most actions here need to reach it (submitting
     *  preferences, jumping to a locator, reading the current selection). readerSettingsState and
     *  the pending-note/active-edit fields are all plain mutableStateOf (not remember{}) so
     *  they're the same objects read here and written from outside the composition -- one source
     *  of truth regardless of which side changes it. */
    private fun setUpSettingsOverlay() {
        val bookTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()

        composeOverlay.setContent {
            IshiReaderTheme {
                var settingsSheetOpen by remember { mutableStateOf(false) }
                var timerSheetOpen by remember { mutableStateOf(false) }
                var annotationsSheetOpen by remember { mutableStateOf(false) }
                var tocSheetOpen by remember { mutableStateOf(false) }
                // Live drag value for the scrub slider -- null when not dragging, in which case
                // the slider tracks currentLocator's own totalProgression instead. Purely local UI
                // state (not a class field) since nothing outside the composition needs it.
                var scrubProgress by remember { mutableStateOf<Float?>(null) }
                val settings by readerSettingsState
                val isComic by isComicState
                // CLAUDE-ADDED: What's actually rendered -- see ReaderSettings.forComicRendering.
                // [settings] itself (passed to ReaderSettingsSheet below) stays the raw persisted
                // value so unrelated edits never silently commit a comic's forced Dark theme back
                // to the shared, cross-book reader settings.
                val renderSettings = settings.forComicRendering(isComic)
                val scrimAlpha by scrimAlphaState
                val sessionBrightness by sessionBrightnessState
                val timerState by readingTimerTracker.state.collectAsState()
                val annotationsState by annotationsController.state.collectAsState()
                val pendingNote by pendingNewNoteLocator
                val highlightPicker by pendingHighlightColorPicker
                val editingNoteId by activeNoteEditId
                val chromeShown by chromeVisible
                val currentLocator by currentLocatorState
                val totalPositions by totalPositionsState
                val publicationPositions by publicationPositionsState
                val returnLocator by returnLocatorState

                // WindowInsetsControllerCompat.show() (see setChromeVisible) doesn't reliably
                // produce a fresh, correct WindowInsets dispatch on this device/emulator combo --
                // confirmed via logging (ReaderInsets) that every show() after the very first one
                // gets WindowInsets.safeDrawing stuck at 0 while the real system bars are visibly
                // full height, with none of the per-frame animation samples a working hide()
                // produces. Resetting systemBarsBehavior before show() didn't fix it either, so
                // this works around it instead of depending on the live value being correct:
                // remember the last known non-zero inset (hide()'s own decay always starts from
                // the true value, so a good reading is always available at least once per cycle)
                // and floor the live reading with it whenever the chrome is supposed to be shown.
                val density = LocalDensity.current
                val liveTopInsetPx = WindowInsets.safeDrawing.getTop(density)
                val liveBottomInsetPx = WindowInsets.safeDrawing.getBottom(density)
                var cachedTopInsetPx by remember { mutableStateOf(0) }
                var cachedBottomInsetPx by remember { mutableStateOf(0) }
                if (liveTopInsetPx > 0) cachedTopInsetPx = liveTopInsetPx
                if (liveBottomInsetPx > 0) cachedBottomInsetPx = liveBottomInsetPx
                val effectiveTopInsetPx = maxOf(liveTopInsetPx, cachedTopInsetPx)
                val effectiveBottomInsetPx = maxOf(liveBottomInsetPx, cachedBottomInsetPx)
                // CLAUDE-ADDED: The chapter-title/position pills (unlike the top/bottom chrome bars,
                // which just fade out entirely with the rest of the chrome) stay visible while chrome
                // is hidden, sliding up/down to fill the space the status/nav bar vacates. They used
                // to do that with a plain `if (!chromeShown) Modifier.windowInsetsPadding(...)` --
                // conditionally reading the *live* WindowInsets value. That's fine while hide() is
                // mid-animation (its own decay is real, per-frame), but produces a visible lag/jump
                // because the padding itself has no animation of its own -- it just tracks however
                // fast (or slow, or step-wise) the live inset happens to be dispatched that frame,
                // instead of a smooth Compose-driven transition. Animating explicitly off the same
                // cached/floored inset value the bars already use gives a consistent, smooth slide
                // regardless of how WindowInsets itself is dispatched.
                val chromeHiddenTopInsetDp by animateDpAsState(
                    targetValue = if (chromeShown) 0.dp else with(density) { effectiveTopInsetPx.toDp() },
                    label = "chromeHiddenTopInset"
                )
                val chromeHiddenBottomInsetDp by animateDpAsState(
                    targetValue = if (chromeShown) 0.dp else with(density) { effectiveBottomInsetPx.toDp() },
                    label = "chromeHiddenBottomInset"
                )
                // Scroll mode has no discrete on-screen pages to count (numPages is meaningless
                // there -- see DynamicPageCountTracker's own doc comment), same gate the website's
                // useExactPageCount uses.
                val dynamicPageCount = dynamicPageCountState.value.takeIf { settings.layout != ReaderLayout.SCROLLED }
                val comicToc by comicTocState
                // CLAUDE-ADDED: Keyed on the locator's *resource* href, not the locator itself: a
                // chapter title can only change when the reader moves to a different resource, so
                // turning pages within a chapter -- and, more importantly, every recomposition
                // that isn't a page turn at all (the chrome inset animations below recompose per
                // frame, and timerState ticks once a second while the overlay is open) -- reuses
                // the resolved value instead of re-resolving it. Capturing currentLocator without
                // keying on it is deliberate: the title depends only on the href that *is* keyed,
                // so a locator that changed without changing href resolves identically.
                val chapterHref = currentLocator?.href?.toString()
                val chapterTitle = remember(chapterHref, comicToc, publication) {
                    currentLocator?.let { chapterTitleFor(it) }
                }
                // While PageCountSweeper is (re-)measuring the book for the current settings, show
                // a spinner in place of a page number rather than the old ratio-estimated guess
                // (see DynamicPageCountTracker's doc comment for why that was removed) or silently
                // falling back to the coarse position -- there's no meaningful number to show yet.
                // Percent-only mode doesn't need a page count at all, so it's unaffected.
                //
                // CUSTOM is the one mode that keeps rendering *something* mid-sweep: its percent
                // cell doesn't depend on a page count, so only the two page cells blank out (see
                // positionSlotTexts' suppressPageCounts), and the spinner takes the centre cell.
                val positionMode = settings.positionDisplayMode.forComicRendering(isComic)
                val pageCountLoading = dynamicPageCount?.isLoading == true && currentLocator != null &&
                    (positionMode == PositionDisplayMode.PAGE ||
                        positionMode == PositionDisplayMode.PAGE_PERCENT ||
                        positionMode == PositionDisplayMode.CHAPTER_PAGE_PERCENT ||
                        (positionMode == PositionDisplayMode.CUSTOM &&
                            (settings.positionBookPageSlot != PositionSlot.OFF ||
                                settings.positionChapterPageSlot != PositionSlot.OFF)))
                val positionText = if (pageCountLoading) {
                    null
                } else {
                    positionDisplayText(positionMode, currentLocator, totalPositions, dynamicPageCount)
                }
                val positionSlots = if (positionMode == PositionDisplayMode.CUSTOM) {
                    positionSlotTexts(
                        settings = settings,
                        locator = currentLocator,
                        totalPositions = totalPositions,
                        dynamicPageCount = dynamicPageCount,
                        suppressPageCounts = pageCountLoading
                    )
                } else {
                    null
                }

                // The chapter title/position overlays sit directly against the page, so they
                // track the reader's own theme colors rather than the app's Material chrome
                // theme (unlike the tap-menu bars, which stay on the app theme). White/#121212
                // mirrors the same "Auto" fallback as applyContainerAppearance/EpubPreferences.
                val readerBackgroundColor = Color(android.graphics.Color.parseColor(renderSettings.effectiveBackgroundHex() ?: "#FFFFFF"))
                val readerTextColor = Color(android.graphics.Color.parseColor(renderSettings.effectiveTextHex() ?: "#121212"))
                // CLAUDE-ADDED: Page-rate "time left" for a comic -- mirrors the website's
                // StatefulReadingTimerContainer.comicSecondsLeft, a plain pagesRead/timeSpent ratio
                // for *this* book (not the rolling wpm sample buffer, which is cross-book and
                // meaningless for a wordless comic -- see ReadingTimerTracker.start's isComic gate).
                // dynamicPageCount already tracks real on-screen pages live, so no separate
                // page-count fetch is needed the way the website's fetchPageCountFromServer is.
                val comicSecondsLeft = if (!isComic) null else {
                    val totalPages = dynamicPageCount?.totalPages
                    val pagesRead = dynamicPageCount?.currentPage
                    if (totalPages == null || pagesRead == null || pagesRead <= 0 || timerState.accumulatedSeconds <= 0) {
                        null
                    } else {
                        val pagesRemaining = totalPages - pagesRead
                        if (pagesRemaining <= 0) 0.0 else (pagesRemaining.toDouble() / pagesRead) * timerState.accumulatedSeconds
                    }
                }
                // The chapter-title/position-indicator bars are page furniture (they sit directly
                // against the page like the text itself), so the extra-dim scrim darkens them too
                // -- blended directly into their own colors rather than via the full-screen scrim
                // Box below, which is deliberately kept from covering the tap-menu/scrub/icon bars
                // (real UI controls that must stay legible/tappable at any brightness setting).
                val dimmedReaderBackgroundColor = lerp(readerBackgroundColor, Color.Black, scrimAlpha)
                val dimmedReaderTextColor = lerp(readerTextColor, Color.Black, scrimAlpha)
                // Comic pages are art, not prose -- a translucent chapter-title/page-number bar lets
                // busy artwork show through and hurts legibility far more than it would over plain
                // text, so those two bars go fully opaque for comics only (text readers keep the
                // original 0.85 translucency). Full-brightness text against that now-solid bar reads
                // as too harsh, so it's dimmed a notch to match.
                val overlayBarBackgroundAlpha = if (isComic) 1f else 0.85f
                val overlayBarTextColor = if (isComic) dimmedReaderTextColor.copy(alpha = 0.75f) else dimmedReaderTextColor

                Box(Modifier.fillMaxSize()) {
                    // "Extra dim" scrim for sessionBrightnessState's negative range -- see
                    // applyBrightness. Declared first (bottom of z-order) so it only dims the raw
                    // page underneath everything else in this overlay -- the chapter-title/
                    // position-indicator bars get their own dimmed colors above instead (so they
                    // darken too without this scrim needing to visually sit on top of them), and
                    // the tap-menu/scrub/icon bars below are real controls that must stay legible
                    // and tappable at any brightness setting, so this deliberately does not cover
                    // them either. Has no pointer input of its own either way.
                    if (scrimAlpha > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = scrimAlpha))
                        )
                    }

                    // Moon+ Reader-style brightness gesture -- see BrightnessEdgeControl's own doc
                    // comment for why taps here still need to fall through to goBackward manually.
                    // Drawn before the top/bottom bars below (not after) so their own buttons --
                    // e.g. the back arrow, which sits in the same top-left corner as this strip's
                    // full-height touch area -- win touch priority over this control in any
                    // overlapping region, rather than this strip's tap-to-go-back silently
                    // swallowing taps meant for them.
                    BrightnessEdgeControl(
                        value = sessionBrightness ?: currentSystemBrightnessFraction(),
                        onPreview = { applyBrightness(it) },
                        onCommit = { sessionBrightnessState.value = it },
                        onTap = {
                            // This strip sits at the physical left edge, same zone as
                            // ChromeTapInputListener's own left-edge tap -- so it must mirror that
                            // listener's RTL handling instead of assuming "left edge always means
                            // go back a page" (only true for LTR; RTL content advances to the left).
                            val overflow = navigatorFragment as? OverflowableNavigator
                            val isRtl = overflow?.overflow?.value?.readingProgression == ReadingProgression.RTL
                            if (isRtl) overflow?.goForward(animated = true) else overflow?.goBackward(animated = true)
                        },
                        // Comic pages are art, not a solid theme-colored background -- readerTextColor
                        // (tuned to sit on readerBackgroundColor, which for the forced Dark/Light comic
                        // theme is white/near-white) reliably disappears against a light manga page. The
                        // app's own accent color is fixed and page-content-independent, so it stays
                        // visible regardless of what's actually on screen.
                        backgroundColor = if (isComic) MaterialTheme.colorScheme.surface else readerBackgroundColor,
                        contentColor = if (isComic) MaterialTheme.colorScheme.primary else readerTextColor,
                        chromeShown = chromeShown,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )

                    // Top: tap-menu bar (back + title) stacked above the persistent chapter-title
                    // header. When the tap-menu is hidden, the chapter title -- if enabled -- is
                    // the topmost element and needs the safe-drawing inset itself; when the
                    // tap-menu is shown, it already absorbed that inset so the header doesn't
                    // need to double up on it.
                    Column(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                        AnimatedVisibility(
                            visible = chromeShown,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                                    .padding(top = with(density) { effectiveTopInsetPx.toDp() })
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { finish() }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close book", tint = MaterialTheme.colorScheme.onSurface)
                                }
                                Text(
                                    text = bookTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 16.dp)
                                )
                            }
                        }

                        val showChapterTitleHeader = settings.showChapterTitle && chapterTitle != null
                        // Follows the same chromeShown fade the top/bottom bars use -- a center tap
                        // hides this along with them (without clearing returnLocatorState, so it
                        // reappears on the next center tap) instead of sitting over the text
                        // permanently until the user taps Undo or the X.
                        val showReturnLocatorBar = returnLocator != null && chromeShown
                        // Comics: a pill that hugs its own content instead of a full-width bar, so it
                        // sits lightly over the artwork instead of cutting a solid stripe across it
                        // (matches the brightness HUD's own pill treatment). Text readers keep the
                        // original full-width bar unchanged.
                        val chapterTitleRowContent: @Composable RowScope.() -> Unit = {
                            val chapterTitleBaseFontSize = MaterialTheme.typography.titleMedium.fontSize
                            val chapterTitleMinFontSize = 10.sp
                            var chapterTitleFontSize by remember(chapterTitle) { mutableStateOf(chapterTitleBaseFontSize) }
                            Text(
                                text = chapterTitle.orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                color = overlayBarTextColor,
                                fontSize = chapterTitleFontSize,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = if (showChapterTitleHeader) TextAlign.Center else TextAlign.Start,
                                onTextLayout = { result ->
                                    // Shrinks the title one sp at a time on overflow until it fits within
                                    // two lines, so long chapter names stay fully visible instead of being
                                    // cut off with an ellipsis.
                                    if (result.hasVisualOverflow && chapterTitleFontSize > chapterTitleMinFontSize) {
                                        chapterTitleFontSize = (chapterTitleFontSize.value - 1).sp
                                    }
                                },
                                modifier = Modifier
                                    // A pill should hug the title's own width, not stretch to fill --
                                    // weight(1f) exists only so the full-width bar's Undo/Close buttons
                                    // land at its trailing edge.
                                    .then(if (isComic) Modifier else Modifier.weight(1f))
                                    .padding(vertical = 4.dp)
                                    .then(if (!showChapterTitleHeader) Modifier.padding(start = 12.dp) else Modifier)
                            )
                            // Mirrors the website's returnLocator affordance (StatefulReaderFooter):
                            // set right before jumping to an annotation from the panel, cleared once
                            // tapped -- no auto-timeout, persists until the user actually uses it.
                            if (showReturnLocatorBar) {
                                IconButton(onClick = {
                                    returnLocator?.let { navigateTo(it, animated = true) }
                                    returnLocatorState.value = null
                                }) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Undo,
                                        contentDescription = "Return to previous position",
                                        tint = dimmedReaderTextColor
                                    )
                                }
                                // Dismisses the bar without navigating -- it otherwise sits over the
                                // text with no way to clear it short of using (and thus undoing) the jump.
                                IconButton(onClick = { returnLocatorState.value = null }) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Dismiss return to position",
                                        tint = dimmedReaderTextColor
                                    )
                                }
                            }
                        }
                        AnimatedVisibility(
                            visible = showChapterTitleHeader || showReturnLocatorBar,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isComic) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = chromeHiddenTopInsetDp)
                                        .padding(top = 8.dp),
                                    contentAlignment = Alignment.TopCenter
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .wrapContentWidth()
                                            .widthIn(max = 340.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(dimmedReaderBackgroundColor.copy(alpha = 0.85f))
                                            .padding(start = 16.dp, end = if (showReturnLocatorBar) 4.dp else 16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        content = chapterTitleRowContent
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(dimmedReaderBackgroundColor.copy(alpha = overlayBarBackgroundAlpha))
                                        .padding(top = chromeHiddenTopInsetDp)
                                        .padding(start = 12.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    content = chapterTitleRowContent
                                )
                            }
                        }
                    }

                    // Bottom: position indicator stacked above the tap-menu icon bar, same
                    // stacking/inset reasoning as the top Column above.
                    Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                        AnimatedVisibility(
                            visible = positionText != null || positionSlots?.isEmpty == false || pageCountLoading,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isComic) {
                                // Pill, same treatment as the chapter title header above -- still
                                // honors positionDisplayAlignment, but as where the pill itself sits
                                // rather than where text sits inside a full-width bar.
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp)
                                        .padding(bottom = chromeHiddenBottomInsetDp)
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = when (settings.positionDisplayAlignment) {
                                        PositionDisplayAlignment.LEFT -> Alignment.BottomStart
                                        PositionDisplayAlignment.CENTER -> Alignment.BottomCenter
                                        PositionDisplayAlignment.RIGHT -> Alignment.BottomEnd
                                    }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(dimmedReaderBackgroundColor.copy(alpha = 0.85f))
                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        if (pageCountLoading) {
                                            SweepProgressIndicator(
                                                loadingProgress = dynamicPageCount?.loadingProgress,
                                                color = dimmedReaderTextColor
                                            )
                                        } else {
                                            Text(
                                                text = positionText.orEmpty(),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = overlayBarTextColor
                                            )
                                        }
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        // Lifts the whole bar a bit off the bottom edge -- applied
                                        // before the background so the gap stays empty rather than
                                        // getting filled in by it.
                                        .padding(bottom = 8.dp)
                                        .background(dimmedReaderBackgroundColor.copy(alpha = overlayBarBackgroundAlpha))
                                        .padding(bottom = chromeHiddenBottomInsetDp)
                                        // Extra horizontal inset (beyond the safe-drawing insets
                                        // above) so left/right-aligned text clears the screen edge
                                        // instead of being cut off by it.
                                        .padding(horizontal = 32.dp, vertical = 6.dp)
                                ) {
                                    if (positionSlots != null) {
                                        // Three equal-weight cells rather than three independently
                                        // aligned Texts in this Box: weighted cells can't overlap
                                        // when the facts are long and the screen is narrow, which
                                        // three Modifier.align'd siblings silently would. The cost
                                        // is that the centre cell is centred within the middle
                                        // third, so it drifts slightly off true screen centre when
                                        // the two side cells differ in width.
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            PositionSlotCell(
                                                text = positionSlots.left,
                                                textAlign = TextAlign.Start,
                                                color = overlayBarTextColor,
                                                modifier = Modifier.weight(1f)
                                            )
                                            // One spinner for the whole bar, in the middle, no
                                            // matter which cells the page facts were assigned to --
                                            // it stands for the book-wide sweep, not for any one
                                            // fact, and three of them would read as three problems.
                                            if (pageCountLoading) {
                                                Box(
                                                    modifier = Modifier.weight(1f),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    SweepProgressIndicator(
                                                        loadingProgress = dynamicPageCount?.loadingProgress,
                                                        color = dimmedReaderTextColor
                                                    )
                                                }
                                            } else {
                                                PositionSlotCell(
                                                    text = positionSlots.center,
                                                    textAlign = TextAlign.Center,
                                                    color = overlayBarTextColor,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            PositionSlotCell(
                                                text = positionSlots.right,
                                                textAlign = TextAlign.End,
                                                color = overlayBarTextColor,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    } else {
                                        val alignmentModifier = Modifier.align(
                                            when (settings.positionDisplayAlignment) {
                                                PositionDisplayAlignment.LEFT -> Alignment.CenterStart
                                                PositionDisplayAlignment.CENTER -> Alignment.Center
                                                PositionDisplayAlignment.RIGHT -> Alignment.CenterEnd
                                            }
                                        )
                                        if (pageCountLoading) {
                                            SweepProgressIndicator(
                                                loadingProgress = dynamicPageCount?.loadingProgress,
                                                color = dimmedReaderTextColor,
                                                modifier = alignmentModifier
                                            )
                                        } else {
                                            Text(
                                                text = positionText.orEmpty(),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = overlayBarTextColor,
                                                modifier = alignmentModifier
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Scrub slider: drags to any point in the book by totalProgression --
                        // navigation itself stays on that coarse mechanism (only navigates on
                        // release, not per-tick; publicationPositions resolves the dragged-to
                        // fraction to a concrete Locator, same list totalPositions is sized from)
                        // -- but the live percentage shown to its right prefers the same real,
                        // page-based figure the footer/book-detail dial show now (see
                        // scrubPercentFraction), so this number doesn't disagree with those.
                        AnimatedVisibility(
                            visible = chromeShown && publicationPositions != null,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val liveProgress = (currentLocator?.locations?.totalProgression ?: 0.0)
                                .toFloat().coerceIn(0f, 1f)
                            val sliderValue = scrubProgress ?: liveProgress

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    // Gap before the background so the bottom icon bar right below
                                    // doesn't visually fuse with this one -- both use the same
                                    // chrome surface color, so with no gap they read as one bar.
                                    .padding(bottom = 6.dp)
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                                    .padding(start = 12.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Slider(
                                    value = sliderValue,
                                    onValueChange = { scrubProgress = it },
                                    onValueChangeFinished = {
                                        val positions = publicationPositions
                                        val fraction = scrubProgress
                                        if (!positions.isNullOrEmpty() && fraction != null) {
                                            val index = (fraction * (positions.size - 1)).roundToInt()
                                                .coerceIn(0, positions.size - 1)
                                            navigateTo(positions[index], animated = false)
                                        }
                                        scrubProgress = null
                                    },
                                    modifier = Modifier.weight(1f).height(24.dp),
                                    // This row sits on the app's chrome surface (like the icon bar
                                    // below it), not the reader page background -- so it needs
                                    // onSurface contrast, not readerTextColor (which is tuned to sit
                                    // on readerBackgroundColor and can wash out against the chrome,
                                    // e.g. a light-on-dark reading theme against a light chrome bar).
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.onSurface,
                                        activeTrackColor = MaterialTheme.colorScheme.onSurface,
                                        inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                                    )
                                )
                                Text(
                                    text = formatPercent(
                                        scrubPercentFraction(
                                            sliderValue = sliderValue,
                                            dragging = scrubProgress != null,
                                            dynamicPageCount = dynamicPageCount,
                                            publicationPositions = publicationPositions
                                        )
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }

                        // Bottom bar: annotations/timer/settings -- moved down from the old
                        // top-right floating row so nothing sits behind a camera cutout.
                        AnimatedVisibility(
                            visible = chromeShown,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                                    .padding(bottom = with(density) { effectiveBottomInsetPx.toDp() })
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                IconButton(onClick = { tocSheetOpen = true }) {
                                    Icon(Icons.AutoMirrored.Filled.Toc, contentDescription = "Table of contents", tint = MaterialTheme.colorScheme.onSurface)
                                }
                                IconButton(onClick = { annotationsSheetOpen = true }) {
                                    Icon(Icons.Filled.Bookmarks, contentDescription = "Annotations", tint = MaterialTheme.colorScheme.onSurface)
                                }
                                IconButton(onClick = { timerSheetOpen = true }) {
                                    Icon(Icons.Filled.Timer, contentDescription = "Reading timer", tint = MaterialTheme.colorScheme.onSurface)
                                }
                                IconButton(onClick = { lifecycleScope.launch { toggleOrientationPreservingPosition() } }) {
                                    Icon(Icons.Filled.ScreenRotation, contentDescription = "Rotate reader", tint = MaterialTheme.colorScheme.onSurface)
                                }
                                IconButton(onClick = { settingsSheetOpen = true }) {
                                    Icon(Icons.Filled.Settings, contentDescription = "Reader settings", tint = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }

                if (settingsSheetOpen) {
                    ReaderSettingsSheet(
                        settings = settings,
                        onSettingsChange = ::applyReaderSettings,
                        onRecalculatePageCount = ::recalculatePageCounts,
                        onDismiss = { settingsSheetOpen = false },
                        isComic = isComic
                    )
                }

                if (timerSheetOpen) {
                    ReadingTimerSheet(
                        state = timerState,
                        onReset = { save -> lifecycleScope.launch { readingTimerTracker.reset(save) } },
                        onDeleteCompleted = { id -> lifecycleScope.launch { readingTimerTracker.deleteCompletedRead(id) } },
                        onDismiss = { timerSheetOpen = false },
                        comicSecondsLeft = comicSecondsLeft
                    )
                }

                if (tocSheetOpen) {
                    publication?.let { pub ->
                        TocPanelSheet(
                            publication = pub,
                            positions = publicationPositions,
                            dynamicStartPages = dynamicPageCount?.resourceStartPages,
                            onJump = { locator ->
                                navigateTo(locator, animated = true)
                                tocSheetOpen = false
                            },
                            onDismiss = { tocSheetOpen = false },
                            toc = if (isComic) comicToc else null
                        )
                    }
                }

                if (annotationsSheetOpen) {
                    AnnotationsPanelSheet(
                        state = annotationsState,
                        totalPositions = totalPositions,
                        dynamicPageCount = dynamicPageCount,
                        onJump = { locator ->
                            currentLocatorState.value?.let { returnLocatorState.value = it }
                            navigateTo(locator, animated = true)
                            annotationsSheetOpen = false
                            // Gives the navigator's go() a moment to actually finish loading/
                            // scrolling to the target chapter before the flash decoration is
                            // pushed -- otherwise it can race a chapter change and land on a page
                            // that hasn't rendered yet.
                            lifecycleScope.launch {
                                delay(350)
                                annotationsController.flashLocator(locator)
                            }
                        },
                        onBookmarkThisPage = {
                            navigatorFragment?.currentLocator?.value?.let { annotationsController.addBookmark(it) }
                        },
                        onDeleteHighlight = annotationsController::deleteHighlight,
                        onDeleteBookmark = annotationsController::deleteBookmark,
                        onEditNote = annotationsController::updateNoteText,
                        onDeleteNote = annotationsController::deleteNote,
                        onDismiss = { annotationsSheetOpen = false },
                        isComic = isComic,
                        chapterTitleFor = ::chapterTitleFor
                    )
                }

                pendingNote?.let { locator ->
                    NoteEditorDialog(
                        initialText = "",
                        isNew = true,
                        onSave = { text ->
                            annotationsController.addNote(locator, text)
                            pendingNewNoteLocator.value = null
                        },
                        onDelete = null,
                        onDismiss = { pendingNewNoteLocator.value = null }
                    )
                }

                highlightPicker?.let { picker ->
                    val existingId = picker.existingHighlightId
                    HighlightColorPopover(
                        anchor = picker.anchorRect,
                        selectedColor = existingId?.let { id ->
                            HighlightColor.fromId(annotationsController.highlightById(id)?.color)
                        },
                        onColorSelected = { color ->
                            if (existingId != null) {
                                annotationsController.updateHighlightColor(existingId, color)
                            } else {
                                annotationsController.addHighlight(picker.locator, color)
                            }
                            pendingHighlightColorPicker.value = null
                        },
                        onDelete = existingId?.let { id ->
                            {
                                annotationsController.deleteHighlight(id)
                                pendingHighlightColorPicker.value = null
                            }
                        },
                        onDismiss = { pendingHighlightColorPicker.value = null }
                    )
                }

                editingNoteId?.let { id ->
                    val note = annotationsController.noteById(id)
                    NoteEditorDialog(
                        initialText = note?.text.orEmpty(),
                        isNew = false,
                        onSave = { text ->
                            annotationsController.updateNoteText(id, text)
                            activeNoteEditId.value = null
                        },
                        onDelete = {
                            annotationsController.deleteNote(id)
                            activeNoteEditId.value = null
                        },
                        onDismiss = { activeNoteEditId.value = null }
                    )
                }

                pendingImageOverlay.value?.let { image ->
                    ImageViewerOverlay(
                        image = image,
                        onClose = { pendingImageOverlay.value = null },
                        onSave = { saveTappedImageToGallery(image) }
                    )
                }

                val comicContextMenuAnchor by pendingComicContextMenu
                if (isComic) {
                    comicContextMenuAnchor?.let { anchor ->
                        ComicPageContextMenu(
                            anchor = anchor,
                            onCopy = ::copyCurrentPageImageToClipboard,
                            onSaveImage = ::saveCurrentPageImageToGallery,
                            onBookmark = {
                                navigatorFragment?.currentLocator?.value?.let { annotationsController.addBookmark(it) }
                            },
                            onNote = { pendingNewNoteLocator.value = navigatorFragment?.currentLocator?.value },
                            onDismiss = { pendingComicContextMenu.value = null }
                        )
                    }
                }
            }
        }
    }

    /** Applies a settings change live to the navigator, then persists it -- in that order, so the
     *  reader responds instantly and a failed/slow write never delays what the user sees.
     *
     *  IMPORTANT: every layout-affecting piece of [updated] -- both the EpubPreferences submit
     *  *and* [applyContainerAppearance]'s View padding (vertical margin has no EpubPreferences
     *  counterpart, see ReaderSettings.verticalMargin) -- MUST run inside the single
     *  [preservePositionAcross] change() below, not before it. This bit us before: calling
     *  applyContainerAppearance synchronously ahead of the coroutine let its padding change (and
     *  the reflow that follows) happen before the "before" anchor was even captured, silently
     *  defeating position preservation for vertical-margin drags specifically while font-size
     *  changes (already routed through submitPreferences inside the wrap) looked fine. If you're
     *  adding a new kind of setting here that can change the WebView's layout, put its
     *  application inside this same lambda -- never call it separately above/below this block. */
    private fun applyReaderSettings(updated: ReaderSettings) {
        readerSettingsState.value = updated
        val rendered = updated.forComicRendering(isComicState.value)
        lifecycleScope.launch {
            preservePositionAcross {
                applyContainerAppearance(rendered)
                navigatorFragment?.submitPreferences(rendered.toEpubPreferences(isComic = isComicState.value))
                if (isComicState.value) {
                    navigatorFragment?.pagePreloadDistance = updated.mangaPreloadPages
                }
            }
            resolveExactPageCounts()
        }
        lifecycleScope.launch { app.readerPreferencesStore.save(updated, isComicState.value) }
    }

    /** Checks/updates the exact, deterministic page count for the book's *current* settings +
     *  content-area size (see ReaderSettings.layoutFingerprint) -- a cache hit (ExactPageCountRepository)
     *  applies instantly; a miss runs [PageCountSweeper] (shows as [DynamicPageCountState.isLoading]
     *  in the meantime, i.e. a spinner in the footer -- see positionDisplayText's caller) and
     *  persists the result so it's instant next time this exact combination comes up. A no-op if
     *  the fingerprint hasn't actually changed since the last call (e.g. a settings save that
     *  didn't touch anything layout-affecting, like theme), or in scroll mode (no discrete pages to
     *  count -- same gate the footer's own dynamicPageCount use already applies).
     *
     *  [waitForNextLayout], when true, waits for the *next* layout pass rather than trusting
     *  [readerContainer]'s already-cached width/height -- needed from [onConfigurationChanged],
     *  where those properties still hold their pre-rotation values until Android actually re-lays
     *  the view out. */
    private suspend fun resolveExactPageCounts(waitForNextLayout: Boolean = false) {
        val publication = publication ?: return
        val tracker = dynamicPageCountTracker ?: return
        val manifestUrl = intent.getStringExtra(EXTRA_MANIFEST_URL) ?: return
        val settings = readerSettingsState.value
        if (settings.layout == ReaderLayout.SCROLLED) return

        // CLAUDE-ADDED: A comic (Divina) resource is a single raster image with no reflowable
        // text, so under paginated layout it always renders as exactly one page -- unlike EPUB,
        // there's no publisher CSS/font/margin combination that could ever split or merge it with
        // another resource. That makes PageCountSweeper's whole reason for existing (measuring
        // Readium's real, settings-dependent reflow by driving hidden WebViews through every
        // resource in the book, seconds at a time) pure overhead here: the count is already known
        // for free from publication.readingOrder.size, with no sweep, no cache lookup, and no
        // dependency on font/margin/content-area fingerprinting at all.
        if (isComicState.value) {
            if (lastPageCountFingerprint == COMIC_FINGERPRINT) return
            lastPageCountFingerprint = COMIC_FINGERPRINT
            tracker.applyExactCounts(
                publication.readingOrder.associate { it.url().toString().substringBefore("#") to 1 }
            )
            return
        }

        if (waitForNextLayout) {
            readerContainer.awaitNextLayout()
        } else if (readerContainer.width == 0 || readerContainer.height == 0) {
            readerContainer.awaitLaidOut()
        }
        val widthPx = readerContainer.width
        val heightPx = readerContainer.height
        if (widthPx == 0 || heightPx == 0) return

        val fingerprint = settings.layoutFingerprint(widthPx, heightPx)
        if (fingerprint == lastPageCountFingerprint) return
        lastPageCountFingerprint = fingerprint
        tracker.markLoading()

        val cacheKey = "$manifestUrl::$fingerprint"
        val cached = app.exactPageCountRepository.get(cacheKey)
        if (cached != null) {
            // Only apply if still current -- a concurrent call for a newer fingerprint may have
            // already won by the time this cache read returns.
            if (lastPageCountFingerprint == fingerprint) tracker.applyExactCounts(cached)
            return
        }

        pageCountSweepMutex.withLock {
            // Re-check after acquiring the lock: while this call was waiting its turn, a newer
            // settings/rotation change may have already superseded it, in which case running this
            // sweep would just be wasted work for a fingerprint nothing cares about anymore.
            if (lastPageCountFingerprint != fingerprint) return@withLock
            readerSweepContainer.setPadding(
                readerContainer.paddingLeft, readerContainer.paddingTop,
                readerContainer.paddingRight, readerContainer.paddingBottom
            )
            pageCountSweepJob = coroutineContext[Job]
            try {
                // A sweep of a long book takes minutes, and leaving the book cancels it (see
                // [pageCountSweepJob]) -- so pick up whatever an earlier attempt at this exact
                // book+layout already measured instead of starting the book over. Nothing is
                // *shown* from a partial (the total would be short by however much is unmeasured);
                // it only seeds the sweep and the progress bar.
                val resumeFrom = app.exactPageCountRepository.getPartial(cacheKey) ?: emptyMap()
                val counts = PageCountSweeper(publication, settings.toEpubPreferences())
                    .sweep(
                        fragmentManager = supportFragmentManager,
                        containerIds = sweepContainerIds.take(sweepWorkerCount),
                        classLoader = classLoader,
                        previouslyMeasured = resumeFrom,
                        awaitIdle = { awaitReaderIdle() },
                        onProgress = { completed, total ->
                            tracker.reportSweepProgress(completed, total)
                        },
                        onCheckpoint = { measured ->
                            app.exactPageCountRepository.putPartial(cacheKey, measured)
                        }
                    )
                if (lastPageCountFingerprint != fingerprint) return@withLock
                app.exactPageCountRepository.put(cacheKey, counts)
                // The resume checkpoint has served its purpose -- the same counts now live in the
                // completed row, which [get] above finds without a sweep at all.
                app.exactPageCountRepository.clearPartial(cacheKey)
                tracker.applyExactCounts(counts)
            } finally {
                pageCountSweepJob = null
            }
        }
    }

    /** Suspends until the reader has gone [SWEEP_IDLE_THRESHOLD_MS] without a navigation, so
     *  [PageCountSweeper] only measures while nothing is competing with it for the main thread
     *  (see its [PageCountSweeper.sweep] doc comment for why that matters). Re-checks rather than
     *  sleeping a fixed amount: each page turn pushes [lastReaderNavigationAtMs] forward, so a
     *  reader turning pages steadily keeps the sweep held off until they actually settle. */
    private suspend fun awaitReaderIdle() {
        while (true) {
            val idleFor = SystemClock.elapsedRealtime() - lastReaderNavigationAtMs
            val remaining = SWEEP_IDLE_THRESHOLD_MS - idleFor
            if (remaining <= 0) return
            delay(remaining)
        }
    }

    /**
     * Rotating the reader reflows the page exactly like a font-size/margin change does (the
     * container's width changes under the WebView), and drifts the same way for the same reason
     * -- so it reuses [preservePositionAcross] rather than a separate mechanism. Locking rotation
     * to only happen through this button (see currentOrientationLock in onCreate) is what makes
     * capturing the anchor "before" meaningful -- a device-tilt rotation would reflow before we
     * ever got a chance to.
     */
    private suspend fun toggleOrientationPreservingPosition() {
        preservePositionAcross { toggleOrientation() }
    }

    /** [android.content.pm.ActivityInfo]-driven config changes we declare in the manifest
     *  (screenSize/screenLayout in particular -- split-screen, a foldable's hinge angle, entering
     *  desktop mode) can reflow the WebView without ever going through [toggleOrientation] or the
     *  requestedOrientation lock that guards it. Without this override those reflows got zero
     *  position correction at all, silently, since nothing else in this Activity ever saw them
     *  happen. Routed through the same [preservePositionAcross] as every other layout-affecting
     *  change. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!::readerContainer.isInitialized) return
        lifecycleScope.launch {
            // Comic-only: DualPage.AUTO (two-page landscape spreads) depends on device orientation,
            // re-checked here since a rotation doesn't otherwise trigger the navigator to
            // reconsider it -- see EpubNavigatorFragment.refreshAutoSpreadForOrientation.
            preservePositionAcross { navigatorFragment?.refreshAutoSpreadForOrientation() }
            resolveExactPageCounts(waitForNextLayout = true)
        }
    }

    private fun toggleOrientation() {
        requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
    }

    private fun currentOrientationLock(): Int =
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }

    /** Bumps [navigationGeneration] before navigating, so any correction loop currently running
     *  inside [preservePositionAcross] notices on its next poll and gives up instead of fighting
     *  a navigation the user actually asked for. Every explicit go() this Activity issues outside
     *  of preservePositionAcross's own corrective re-snaps (TOC/scrub/annotation/return-to-position
     *  jumps) must go through this, not navigatorFragment.go() directly. */
    private fun navigateTo(locator: Locator, animated: Boolean) {
        navigationGeneration++
        navigatorFragment?.go(locator, animated = animated)
    }

    /** Sends the selected passage's text to the user's configured dictionary/lookup app via
     *  Android's standard ACTION_PROCESS_TEXT intent -- the same mechanism system-wide text
     *  selection toolbars use to offer "Process text" entries, so any dictionary/translator app
     *  that already supports being invoked from selected text elsewhere on the device works here
     *  too, no per-app integration needed. Targets the specific activity the user picked in Reader
     *  Settings (rather than showing a chooser) since re-prompting on every lookup would defeat the
     *  point of setting a default. Silently a no-op for an empty/missing quote, same as
     *  [copyToClipboard]. */
    private fun launchDictionaryLookup(text: String?) {
        if (text.isNullOrEmpty()) return
        val componentName = readerSettingsState.value.dictionaryAppComponent
            ?.let { runCatching { ComponentName.unflattenFromString(it) }.getOrNull() }
        if (componentName == null) {
            Toast.makeText(this, "No dictionary app set -- choose one in Reader Settings", Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            component = componentName
            putExtra(Intent.EXTRA_PROCESS_TEXT, text)
            putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        }
        // The target app may have been uninstalled/disabled since it was picked in settings.
        runCatching { startActivity(intent) }
            .onFailure { Toast.makeText(this, "Couldn't open dictionary app", Toast.LENGTH_LONG).show() }
    }

    /** Copies the selected passage's text -- silently a no-op for an empty/missing quote, since a
     *  selection with no anchored text has nothing meaningful to put on the clipboard. */
    private fun copyToClipboard(text: String?) {
        if (text.isNullOrEmpty()) return
        val clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboardManager.setPrimaryClip(ClipData.newPlainText(text, text))
        // Android 13+ shows its own system copy confirmation; older versions don't, so this fills
        // the gap without doubling up on newer ones.
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show()
        }
    }

    /** Writes the current comic page's raw image bytes to a cache file and puts a content:// URI
     *  for it on the system clipboard -- ClipData.newUri (not newPlainText) so a paste target that
     *  accepts images (chat apps, a gallery, etc.) gets the actual picture, not a file path string.
     *  A content:// URI (via FileProvider) is required rather than a plain file:// one so the
     *  clipboard framework can grant the pasting app temporary read access to this app's cache
     *  file. Comic reading-order hrefs point directly at the page's own image resource (unlike an
     *  EPUB, which wraps an <img> in a page of surrounding HTML -- see ImageTapInputListener's DOM
     *  query, not needed here), so this reads it straight from the publication with no DOM
     *  round-trip. */
    private fun copyCurrentPageImageToClipboard() {
        val locator = navigatorFragment?.currentLocator?.value ?: return
        val pub = publication ?: return
        lifecycleScope.launch {
            val bytes = pub.get(locator.href)?.read()?.getOrNull()
            if (bytes == null) {
                Toast.makeText(this@ReaderActivity, "Couldn't copy image", Toast.LENGTH_SHORT).show()
                return@launch
            }
            // The file's own extension is how FileProvider/MimeTypeMap resolve the content
            // resolver's getType(uri) below, which is what ClipData.newUri uses to tag the clip's
            // MIME type -- getting this right is what lets an image-only paste target (e.g. a chat
            // app's attachment picker) recognize the clipboard content as an image at all.
            val extension = locator.href.toString().substringBefore('?').substringAfterLast('.', "jpg")
            val file = withContext(Dispatchers.IO) {
                val dir = File(cacheDir, "comic_pages").apply { mkdirs() }
                File(dir, "page.$extension").apply { writeBytes(bytes) }
            }
            val uri = FileProvider.getUriForFile(this@ReaderActivity, "$packageName.fileprovider", file)
            val clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboardManager.setPrimaryClip(ClipData.newUri(contentResolver, "Comic page", uri))
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
                Toast.makeText(this@ReaderActivity, "Image copied to clipboard", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Reads the current comic page's raw bytes the same way [copyCurrentPageImageToClipboard]
     *  does, then saves them to the device's Pictures gallery instead of the clipboard. */
    private fun saveCurrentPageImageToGallery() {
        val locator = navigatorFragment?.currentLocator?.value ?: return
        val pub = publication ?: return
        lifecycleScope.launch {
            val bytes = pub.get(locator.href)?.read()?.getOrNull()
            if (bytes == null) {
                Toast.makeText(this@ReaderActivity, "Couldn't save image", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val extension = locator.href.toString().substringBefore('?').substringAfterLast('.', "jpg")
            saveImageBytesToGallery(bytes, ImageGallery.mimeTypeForExtension(extension), "comic_page", extension)
        }
    }

    /** EPUB counterpart to [saveCurrentPageImageToGallery] -- [ImageTapInputListener] only ever
     *  hands back a decoded [Bitmap] (see [TappedImage]), not the resource's original bytes/
     *  extension, so this re-encodes it as a PNG (lossless, universally supported) rather than
     *  guessing at a source format. */
    private fun saveTappedImageToGallery(image: TappedImage) {
        lifecycleScope.launch(Dispatchers.IO) {
            val bytes = java.io.ByteArrayOutputStream().use { stream ->
                image.bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                stream.toByteArray()
            }
            withContext(Dispatchers.Main) {
                saveImageBytesToGallery(bytes, "image/png", "epub_image", "png")
            }
        }
    }

    /** Below Android 10 (Q, API 29), inserting into MediaStore's shared image collection still
     *  needs the legacy runtime WRITE_EXTERNAL_STORAGE permission (see the manifest's
     *  maxSdkVersion="28" on it) -- everything from Q onward uses the scoped-storage
     *  RELATIVE_PATH/IS_PENDING columns instead and needs no permission at all. [pendingSaveImage]
     *  re-drives the same save once the permission result comes back, so the user doesn't have to
     *  re-open the menu and tap Save again after granting it. */
    private var pendingSaveImage: (() -> Unit)? = null

    private val storagePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val action = pendingSaveImage
            pendingSaveImage = null
            if (granted) {
                action?.invoke()
            } else {
                Toast.makeText(this, "Storage permission is needed to save images", Toast.LENGTH_SHORT).show()
            }
        }

    private fun saveImageBytesToGallery(bytes: ByteArray, mimeType: String, displayNameBase: String, extension: String) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingSaveImage = { saveImageBytesToGallery(bytes, mimeType, displayNameBase, extension) }
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            val saved = ImageGallery.saveBytes(this@ReaderActivity, bytes, mimeType, displayNameBase, extension)
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    this@ReaderActivity,
                    if (saved) "Image saved to gallery" else "Couldn't save image",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    /** Roughly the same reading position: same resource, and either the same positions-list index
     *  or (when that's unavailable) a total-progression fraction within a tight tolerance. Used to
     *  tell whether a corrective re-snap has actually landed, without demanding byte-for-byte
     *  locator equality (a text-anchor search can resolve to a slightly different cssSelector than
     *  the one it started from and still be "the same place" for this purpose). */
    private fun Locator.roughlyMatches(other: Locator): Boolean {
        if (href != other.href) return false
        val position = locations.position
        val otherPosition = other.locations.position
        if (position != null && otherPosition != null) return position == otherPosition
        val progression = locations.totalProgression
        val otherProgression = other.locations.totalProgression
        return progression != null && otherProgression != null &&
            kotlin.math.abs(progression - otherProgression) < 0.001
    }

    /**
     * Captures a content-anchored locator (firstVisibleElementLocator finds the first visible
     * block and anchors it with a DOM/text-quote locator, not a raw scroll fraction) before
     * [change] runs, then keeps re-asserting it against the navigator's own currentLocator until
     * it actually settles there -- rather than assuming a fixed delay is long enough.
     *
     * This replaced an earlier version that re-asserted the anchor exactly twice, each after a
     * fixed 150ms delay. That assumed the WebView's own internal reflow-driven auto-snap (a
     * ResizeObserver on the *content* WebView's own body, not driven by our corrective go() call at
     * all -- see Ishi-Read commit 831ac5fc, "font size changing fix") would always have finished
     * re-clamping within ~300ms. It doesn't reliably: when it fires later than that, it re-derives
     * position from the *old* pixel scroll offset against the *newly* reflowed (usually wider, for
     * a bigger font/margin) column width, silently undoing our correction and landing much earlier
     * in the text than before the change -- visibly "the page jumped way back in the book" after
     * changing a setting or rotating, exactly the symptom this exists to prevent. Polling
     * currentLocator and re-snapping on every drift -- instead of guessing how long to wait --
     * keeps winning that race for as long as it takes. If you're tempted to go back to a fixed
     * delay()+go() here, don't; that's the bug this replaced.
     *
     * [navigationGeneration] still discards a stale correction loop the moment a newer one
     * (another slider tick, a second rotation, or the user explicitly jumping elsewhere via
     * [navigateTo]) supersedes it, so this never fights a real user action for more than one poll
     * interval. [POSITION_PIN_TIMEOUT_MS] is a pure safety valve for the case where the anchor can
     * never be reproduced (its text no longer exists) -- normal settling is expected to take a
     * handful of poll intervals at most.
     */
    private suspend fun preservePositionAcross(change: () -> Unit) {
        val generation = ++navigationGeneration
        val anchor = (navigatorFragment as? VisualNavigator)?.firstVisibleElementLocator()
        change()
        val fragment = navigatorFragment as? VisualNavigator
        if (anchor == null || fragment == null) return

        var stableStreak = 0
        withTimeoutOrNull(POSITION_PIN_TIMEOUT_MS) {
            while (true) {
                delay(POSITION_PIN_POLL_INTERVAL_MS)
                if (navigationGeneration != generation) return@withTimeoutOrNull

                val current = fragment.currentLocator.value
                if (current.roughlyMatches(anchor)) {
                    stableStreak++
                    if (stableStreak >= 2) return@withTimeoutOrNull
                } else {
                    stableStreak = 0
                    fragment.go(anchor, animated = false)
                }
            }
        }
    }

    private fun savePosition(locator: Locator) {
        val manifestUrl = intent.getStringExtra(EXTRA_MANIFEST_URL) ?: return
        // Deliberately NOT pageFraction(...) here -- that helper falls back to the coarse
        // locator.locations.position/totalPositions ratio whenever the real per-resource sweep
        // hasn't finished yet (or this is scroll mode, which never sweeps at all -- see
        // resolveExactPageCounts), which is fine for the footer's best-effort text but would
        // silently cache that coarse figure as if it were the real thing here: once a coarse
        // value lands in the exact-percent cache, book detail keeps showing it as "exact"
        // (indistinguishable from the totalProgression-based fallback it's supposed to improve
        // on) until another locator change happens to fire *after* the sweep completes -- which a
        // short reading session may never reach. Only ever cache a fraction backed by a real,
        // finished sweep (see exactPageFraction) so a coarse figure never masquerades as exact.
        val dynamicPageCount = dynamicPageCountState.value.takeIf { readerSettingsState.value.layout != ReaderLayout.SCROLLED }
        val exactFraction = exactPageFraction(dynamicPageCount, locator)
        val atBookEnd = exactFraction?.let { it >= 1.0 } ?: isAtBookEndByProgression(locator)
        val exactPercent = if (atBookEnd) 100.0 else exactFraction?.let { roundPercent(it) }
        lifecycleScope.launch {
            var locatorJson = Json.parseToJsonElement(locator.toJSON().toString())
            if (atBookEnd) locatorJson = locatorJson.withTotalProgressionOne()
            app.positionRepository.setPosition(manifestUrl, locatorJson)
            if (exactPercent != null) app.positionRepository.saveExactPercent(manifestUrl, exactPercent)
        }
    }

    /** Readium's own `totalProgression` -- chunk-weighted off [Publication.positions], not
     *  page-based (see [pageFraction]'s doc comment) -- routinely lands a hair under 1.0 even on
     *  the book's literal last page (e.g. 0.996), because the fixed-size content chunk the last
     *  page happens to fall in isn't perfectly aligned with where rendered pagination actually
     *  ends. That's exactly the value [savePosition] hands to [PositionRepository.setPosition],
     *  which is what reaches the server unmodified (see totalProgressionOf) -- so a finished book
     *  shows up there as "99.6% complete" instead of 100%. Used to detect that case so
     *  [savePosition] can snap the synced totalProgression (and the cached exact percent) to
     *  exactly 1.0/100 instead, without touching Readium's own measurement. Only consulted when
     *  [exactPageFraction] itself came back null (scroll mode, or the sweep hasn't finished) --
     *  its page/total >= 1.0 check is the primary, more precise signal. */
    private fun isAtBookEndByProgression(locator: Locator): Boolean {
        val lastHref = publication?.readingOrder?.lastOrNull()?.url()?.toString()?.substringBefore("#") ?: return false
        val locatorHref = locator.href.toString().substringBefore("#")
        if (locatorHref != lastHref) return false
        val progression = locator.locations.progression ?: return false
        return progression >= 0.999
    }

    /** Manual escape hatch for a stuck/wrong exact page-count sweep -- surfaced as "Recalculate
     *  page numbers" in Reader Settings. Deletes both this book's cached sweep (see
     *  ExactPageCountRepository.deleteForBook -- a resource that hit PageCountSweeper's timeout and
     *  fell back to 1 page stays wrong forever otherwise, there's no other invalidation path) and
     *  its cached exact percent (see PositionRepository.clearExactPercent -- stuck stale for the
     *  same underlying reason whenever a Scrolled-layout session skips refreshing it, since
     *  [savePosition] only ever caches a fraction backed by a dynamic page count), then re-sweeps
     *  and immediately re-saves the exact percent for the current locator rather than waiting on the
     *  next page turn. Reads the tracker's own state directly (not the Compose-mirrored
     *  [dynamicPageCountState]) since that mirror is updated by a separate flow collector whose
     *  timing relative to this coroutine isn't guaranteed. A no-op in Scrolled layout, which has no
     *  page concept to sweep (same gate [resolveExactPageCounts] itself applies). */
    private fun recalculatePageCounts() {
        val manifestUrl = intent.getStringExtra(EXTRA_MANIFEST_URL) ?: return
        if (readerSettingsState.value.layout == ReaderLayout.SCROLLED) {
            Toast.makeText(this, "Not available in Scrolled layout", Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            app.exactPageCountRepository.deleteForBook(manifestUrl)
            app.positionRepository.clearExactPercent(manifestUrl)
            lastPageCountFingerprint = null
            dynamicPageCountTracker?.markLoading()
            resolveExactPageCounts()

            val freshState = dynamicPageCountTracker?.state?.value
            val locator = currentLocatorState.value
            if (freshState != null && locator != null) {
                val exactPercent = exactPageFraction(freshState, locator)?.let { roundPercent(it) }
                if (exactPercent != null) app.positionRepository.saveExactPercent(manifestUrl, exactPercent)
            }

            Toast.makeText(this@ReaderActivity, "Page numbers recalculated", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toastAndFinish(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        finish()
    }
}

private inline fun FragmentManager.commitNow(body: FragmentTransaction.() -> Unit) {
    beginTransaction().apply(body).commitNow()
}

/** Suspends until this view has a nonzero measured size -- a no-op resume if it already does.
 *  Used before reading [View.width]/[View.height] for the very first time (book open), when
 *  there's no "previous" layout pass to distinguish from. */
private suspend fun View.awaitLaidOut() {
    if (width > 0 && height > 0) return
    suspendCancellableCoroutine { cont ->
        val listener = object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                if (width > 0 && height > 0) {
                    viewTreeObserver.removeOnGlobalLayoutListener(this)
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
        viewTreeObserver.addOnGlobalLayoutListener(listener)
        cont.invokeOnCancellation { viewTreeObserver.removeOnGlobalLayoutListener(listener) }
    }
}

/** Suspends until this view's *next* layout pass completes, ignoring whatever width/height it
 *  already holds -- unlike [awaitLaidOut], which returns immediately if a size is already known.
 *  Needed after a config change: [View.width]/[View.height] keep their pre-change values until
 *  Android actually re-lays the view out, so trusting an already-nonzero size there would read
 *  stale (pre-rotation) dimensions. */
private suspend fun View.awaitNextLayout() {
    suspendCancellableCoroutine { cont ->
        val listener = object : View.OnLayoutChangeListener {
            override fun onLayoutChange(
                v: View, left: Int, top: Int, right: Int, bottom: Int,
                oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int
            ) {
                removeOnLayoutChangeListener(this)
                if (cont.isActive) cont.resume(Unit)
            }
        }
        addOnLayoutChangeListener(listener)
        cont.invokeOnCancellation { removeOnLayoutChangeListener(listener) }
    }
}

/** Returns a copy of this Locator JSON with `locations.totalProgression` overridden to exactly
 *  1.0 -- see [ReaderActivity.isAtBookEndByProgression] for why that's needed at all. */
private fun JsonElement.withTotalProgressionOne(): JsonElement {
    val root = jsonObject.toMutableMap()
    val locations = (root["locations"] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
    locations["totalProgression"] = JsonPrimitive(1.0)
    root["locations"] = JsonObject(locations)
    return JsonObject(root)
}

/** The real, layout-aware page/total fraction [positionDisplayText]'s PAGE_PERCENT mode prefers
 *  over `totalProgression` for its own best-effort display text -- falls back to the coarse
 *  positions()-derived page/total whenever a real one isn't available yet, which is fine for a
 *  transient footer label but wrong to persist as if it were exact (see [exactPageFraction], which
 *  [ReaderActivity.savePosition] uses instead for that). Null when neither a dynamic nor a coarse
 *  page count is available yet. */
private fun pageFraction(locator: Locator, totalPositions: Int?, dynamicPageCount: DynamicPageCountState?): Double? {
    val page = dynamicPageCount?.currentPage ?: locator.locations.position
    val total = dynamicPageCount?.totalPages ?: totalPositions
    return if (page != null && total != null && total > 0) page.toDouble() / total else null
}

/** The strict counterpart to [pageFraction] -- null unless [dynamicPageCount] carries a real,
 *  finished-sweep page/total (see PageCountSweeper), never the coarse positions()-based fallback
 *  [pageFraction] accepts. [ReaderActivity.savePosition] persists this (see
 *  PositionRepository.saveExactPercent) so a coarse figure never gets cached as if it were the
 *  real, page-accurate one -- which would otherwise stick around indistinguishable from
 *  `totalProgression` until some later locator change happened to fire after the sweep completed.
 *
 *  Derives the page from [locator] itself via [dynamicPageForLocator] rather than
 *  [dynamicPageCount]'s own `currentPage` -- that counter is updated by a *separate* flow
 *  subscription driven by the navigator's pagination-listener callback, whose ordering relative to
 *  the `currentLocator` emission that triggers [ReaderActivity.savePosition] isn't guaranteed. If
 *  `currentPage` consistently landed after the locator on every turn, every save would cache the
 *  *previous* page's fraction -- a permanent one-page lag between the reader's own live footer and
 *  what book detail shows, not just an occasional race. Resolving straight from the locator ties
 *  the cached fraction to the exact position being saved, independent of that ordering. */
private fun exactPageFraction(dynamicPageCount: DynamicPageCountState?, locator: Locator): Double? {
    if (dynamicPageCount == null) return null
    val page = dynamicPageForLocator(dynamicPageCount, locator) ?: return null
    val total = dynamicPageCount.totalPages ?: return null
    return if (total > 0) page.toDouble() / total else null
}

/** Builds the bottom position indicator's text per [mode], or null if there's nothing to show
 *  (mode is NONE, or the data it needs hasn't loaded/isn't available for this locator yet).
 *  [dynamicPageCount], when non-null, supplies real layout-aware page numbers (see
 *  DynamicPageCountTracker) in place of the coarse positions()-derived ones -- falls back to
 *  those (via [totalPositions]/`locator.locations.position`) when it's null (scroll mode, or the
 *  navigator hasn't reported an initial page yet).
 *
 *  [PositionDisplayMode.PERCENT] (shown alone, no page number) still uses `totalProgression` --
 *  the same coarse, chunk-based measure the library screen's fallback uses -- so it stays
 *  consistent with that when no real page count is available at all. But
 *  [PositionDisplayMode.PAGE_PERCENT]'s percent is derived from the *same* page/total fraction as
 *  the page number it's shown next to, not `totalProgression`: the two measures disagree
 *  (chunk-density vs. real-page-density vary chapter to chapter), and showing e.g. "206 of 272
 *  (67%)" -- numbers that don't actually agree with each other -- read as broken even though each
 *  was individually correct for what it measured. The scrub bar's own percent label (see
 *  [scrubPercentFraction]) follows the same page-based preference. */
private fun positionDisplayText(
    mode: PositionDisplayMode,
    locator: Locator?,
    totalPositions: Int?,
    dynamicPageCount: DynamicPageCountState?
): String? {
    if (mode == PositionDisplayMode.NONE || locator == null) return null

    val page = dynamicPageCount?.currentPage ?: locator.locations.position
    val total = dynamicPageCount?.totalPages ?: totalPositions
    val pageText = if (page != null && total != null) "$page of $total" else null
    val totalProgression = locator.locations.totalProgression
    val pageFraction = pageFraction(locator, totalPositions, dynamicPageCount)

    return when (mode) {
        PositionDisplayMode.NONE -> null
        PositionDisplayMode.PAGE -> pageText
        PositionDisplayMode.PERCENT -> totalProgression?.let { formatPercent(it) }
        PositionDisplayMode.PAGE_PERCENT -> {
            val percentText = (pageFraction ?: totalProgression)?.let { formatPercent(it) }
            when {
                pageText != null && percentText != null -> "$pageText ($percentText)"
                pageText != null -> pageText
                percentText != null -> percentText
                else -> null
            }
        }
        PositionDisplayMode.CHAPTER_PAGE_PERCENT -> {
            val chapterPage = dynamicPageCount?.currentChapterPage
            val chapterTotal = dynamicPageCount?.currentChapterTotalPages
            val chapterPageText = if (chapterPage != null && chapterTotal != null) "$chapterPage of $chapterTotal" else null
            val percentText = totalProgression?.let { formatPercent(it) }
            when {
                chapterPageText != null && percentText != null -> "$chapterPageText ($percentText)"
                chapterPageText != null -> chapterPageText
                percentText != null -> percentText
                else -> null
            }
        }
        // Not a single string at all -- see [positionSlotTexts], which the footer uses instead for
        // this mode. Null here rather than a throw so the footer can keep calling this
        // unconditionally and simply get nothing for the one mode it doesn't drive from the result.
        PositionDisplayMode.CUSTOM -> null
    }
}

/** What [PositionDisplayMode.CUSTOM] puts in each of the footer bar's three cells -- any of which
 *  may be null, meaning that cell renders empty (it still takes its share of the width, so the
 *  centre cell stays centred regardless of what the sides hold). */
private data class PositionSlotTexts(
    val left: String? = null,
    val center: String? = null,
    val right: String? = null
) {
    val isEmpty: Boolean get() = left == null && center == null && right == null
}

/** Distributes the footer's three facts into [PositionSlotTexts] per the user's per-fact slot
 *  settings, for [PositionDisplayMode.CUSTOM].
 *
 *  Unlike [positionDisplayText]'s other modes, the percent here is *always* derived from the same
 *  page/total fraction the page numbers are -- even when the book-page slot is off and nothing is
 *  on screen to contradict it -- at user request, so that toggling a slot on or off never shifts
 *  the percentage itself. (The preset modes keep their existing split: `totalProgression` for
 *  percent-only and for CHAPTER_PAGE_PERCENT, page-based for PAGE_PERCENT. See
 *  [positionDisplayText]'s own doc comment for why a percent shown beside a page number has to
 *  agree with it.)
 *
 *  [suppressPageCounts] blanks the two page facts without touching the percent -- for while
 *  PageCountSweeper is still measuring the book, when the only page number available is the coarse
 *  positions()-derived one [pageFraction] falls back to. The percent keeps showing through the
 *  sweep (it has a meaningful coarse value, and the alternative is an otherwise-empty bar), so it
 *  can shift slightly when real counts land -- the same drift the library screen and book detail
 *  dial already show before a sweep finishes.
 *
 *  The chapter page is labelled ("Ch 4/12") while the book page isn't ("206 of 272"): with both
 *  visible in different cells, two bare "x of y" pairs give no clue which is which. */
private fun positionSlotTexts(
    settings: ReaderSettings,
    locator: Locator?,
    totalPositions: Int?,
    dynamicPageCount: DynamicPageCountState?,
    suppressPageCounts: Boolean
): PositionSlotTexts {
    if (locator == null) return PositionSlotTexts()

    val percentText = (pageFraction(locator, totalPositions, dynamicPageCount)
        ?: locator.locations.totalProgression)
        ?.let { formatPercent(it) }

    val page = dynamicPageCount?.currentPage ?: locator.locations.position
    val total = dynamicPageCount?.totalPages ?: totalPositions
    val bookPageText = if (!suppressPageCounts && page != null && total != null) "$page of $total" else null

    val chapterPage = dynamicPageCount?.currentChapterPage
    val chapterTotal = dynamicPageCount?.currentChapterTotalPages
    val chapterPageText =
        if (!suppressPageCounts && chapterPage != null && chapterTotal != null) "Ch $chapterPage/$chapterTotal" else null

    // Page facts first, percent last, so a slot holding a page and the percent reads the way
    // PAGE_PERCENT always has ("206 of 272 (67%)") rather than inverting it.
    val pieces = listOf(
        settings.positionBookPageSlot to bookPageText,
        settings.positionChapterPageSlot to chapterPageText
    )

    // Only ever called for the three real cells: a fact whose slot is OFF matches none of them
    // and so is simply never placed.
    fun textFor(slot: PositionSlot): String? {
        val pageParts = pieces.filter { (pieceSlot, text) -> pieceSlot == slot && text != null }
            .mapNotNull { it.second }
        val percent = percentText?.takeIf { settings.positionPercentSlot == slot }
        val joinedPages = pageParts.joinToString(PIECE_SEPARATOR)
        return when {
            percent == null -> joinedPages.takeIf { it.isNotEmpty() }
            joinedPages.isEmpty() -> percent
            // Parentheses are the percent's alone: they read as "and here's that in percent",
            // which is nonsense wrapped around a page number, so joining two page facts always
            // uses the separator regardless of the toggle.
            settings.positionSlotsUseMiddot -> joinedPages + PIECE_SEPARATOR + percent
            else -> "$joinedPages ($percent)"
        }
    }

    return PositionSlotTexts(
        left = textFor(PositionSlot.LEFT),
        center = textFor(PositionSlot.CENTER),
        right = textFor(PositionSlot.RIGHT)
    )
}

private const val PIECE_SEPARATOR = " · "

/** One cell of [PositionDisplayMode.CUSTOM]'s three-cell footer bar. Renders an empty-but-sized
 *  cell for a null [text] so the cells either side keep their thirds of the width (in particular,
 *  so the centre one stays centred) instead of the row collapsing around whatever happens to be
 *  present. Single-line with ellipsis: a cell that can't fit its fact should lose the overflow
 *  rather than wrap the bar to a second line and shove the content off-centre vertically. */
@Composable
private fun PositionSlotCell(
    text: String?,
    textAlign: TextAlign,
    color: Color,
    modifier: Modifier = Modifier
) {
    Text(
        text = text.orEmpty(),
        style = MaterialTheme.typography.labelLarge,
        color = color,
        textAlign = textAlign,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/** The footer's stand-in for a page number while PageCountSweeper is still measuring the book --
 *  determinate once the sweep has reported its first progress, indeterminate until then (the cache
 *  check that precedes a sweep has nothing to report yet). [trackColor] is transparent in both
 *  cases so the unfilled remainder of the ring stays blank as it fills, rather than showing a dim
 *  track arc sitting opposite the progress arc. */
@Composable
private fun SweepProgressIndicator(
    loadingProgress: Float?,
    color: Color,
    modifier: Modifier = Modifier
) {
    if (loadingProgress != null) {
        CircularProgressIndicator(
            progress = { loadingProgress },
            color = color,
            trackColor = Color.Transparent,
            strokeWidth = 2.dp,
            modifier = modifier.size(16.dp)
        )
    } else {
        CircularProgressIndicator(
            color = color,
            trackColor = Color.Transparent,
            strokeWidth = 2.dp,
            modifier = modifier.size(16.dp)
        )
    }
}

/** The scrub bar's own percent label -- prefers the same real, page-based fraction
 *  [positionDisplayText]'s [PositionDisplayMode.PAGE_PERCENT] uses over the slider's own
 *  `totalProgression`-driven [sliderValue], so the number shown here never disagrees with the
 *  footer or the book detail dial. While actively dragging, there's no live tracker update for
 *  the drag preview (that only updates from real on-screen navigation) -- so the previewed page
 *  is resolved the same way the slider's own release-time jump is (via `publicationPositions`'
 *  matching Locator), rather than reverting to the coarse fraction while the number's still
 *  supposed to read as a real page. Falls back to [sliderValue] itself (i.e. `totalProgression`)
 *  wherever real page data isn't available yet (still loading, or scroll mode). */
private fun scrubPercentFraction(
    sliderValue: Float,
    dragging: Boolean,
    dynamicPageCount: DynamicPageCountState?,
    publicationPositions: List<Locator>?
): Double {
    val totalPages = dynamicPageCount?.totalPages
    if (dynamicPageCount == null || totalPages == null || totalPages <= 0) return sliderValue.toDouble()

    val page = if (dragging) {
        val positions = publicationPositions
        if (positions.isNullOrEmpty()) {
            null
        } else {
            val index = (sliderValue * (positions.size - 1)).roundToInt().coerceIn(0, positions.size - 1)
            dynamicPageForLocator(dynamicPageCount, positions[index])
        }
    } else {
        dynamicPageCount.currentPage
    }
    return page?.let { it.toDouble() / totalPages } ?: sliderValue.toDouble()
}
