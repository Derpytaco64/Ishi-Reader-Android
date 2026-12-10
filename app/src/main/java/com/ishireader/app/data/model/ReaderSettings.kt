@file:OptIn(ExperimentalReadiumApi::class)

package com.ishireader.app.data.model

import kotlinx.serialization.Serializable
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.Color as ReadiumColor
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.ReadingProgression as ReadiumReadingProgression
import org.readium.r2.navigator.preferences.TextAlign
import org.readium.r2.shared.ExperimentalReadiumApi

/**
 * The first 7 entries match the website's theme palette (src/preferences/models/theme.ts)
 * exactly, including hex values. Deliberately NOT mapped to Readium's own `Theme` enum
 * (LIGHT/DARK/SEPIA only) -- the website itself never sets that field either, driving every theme
 * including its own "light"/"dark"/"sepia" purely through backgroundColor/textColor preference
 * overrides, which is also the only per-theme mechanism Readium's EpubPreferences actually
 * exposes (theme.ts's own link/hover/select/etc. roles are never submitted anywhere, web or
 * Android). See [ReaderSettings.effectiveBackgroundHex]/[ReaderSettings.effectiveTextHex]. CUSTOM
 * is Android-only, with no website counterpart.
 */
enum class ReaderTheme(val backgroundHex: String, val textHex: String) {
    LIGHT("#FFFFFF", "#121212"),
    DARK("#000000", "#FEFEFE"),
    SEPIA("#e9ddc8", "#000000"),
    PAPER("#faf4e8", "#121212"),
    CONTRAST1("#000000", "#ffff00"),
    CONTRAST2("#181842", "#ffffff"),
    CONTRAST3("#c5e7cd", "#000000"),

    /** User-picked background/text pair (see ReaderSettings.customBackgroundHex/customTextHex) --
     *  this entry's own hex values are never actually rendered, just a placeholder so [label]/enum
     *  iteration have something to show before the user has picked a color; [ReaderSettings.
     *  effectiveBackgroundHex]/[effectiveTextHex] always resolve CUSTOM through those two fields
     *  instead of reading backgroundHex/textHex directly. */
    CUSTOM("#FFFFFF", "#121212")
}

enum class ReaderFontFamily { SERIF, SANS_SERIF, MONOSPACE, OPEN_DYSLEXIC }

enum class ReaderTextAlign { START, JUSTIFY }

enum class ReaderLineHeight(val value: Double) { COMPACT(1.35), NORMAL(1.5), RELAXED(1.75) }

enum class ReaderLayout { PAGINATED, SCROLLED }

/** Comic-only page-turn direction (see [ReaderSettings.comicReadingDirection]/[ReaderSettingsSheet]'s
 *  Reading Direction row, gated on isComic same as the Theme row). User-set only -- there used to
 *  be an [AUTO] option that followed the server's detection of the CBZ's own ComicInfo.xml `<Manga>`
 *  tag (`YesAndRightToLeft` -> rtl, see Ishi-Read's comicInfo.ts), but that round-tripped through
 *  ApiService.getReadingProgression asynchronously *after* the navigator was already constructed
 *  with a null/LTR guess, re-submitting once the real value landed -- the window between those two
 *  states meant tap-to-turn briefly had the wrong direction on every comic open, so it was dropped
 *  in favor of just always using whatever the user picked (default [LTR]). */
enum class ComicReadingDirection { LTR, RTL }

/** What the bottom position indicator shows, if anything. [PAGE] mirrors Readium's own
 *  Locator.Locations.position (1-based index into Publication.positions()); [PERCENT] mirrors
 *  the exact rounding the library screen uses for its progress percentage
 *  (see percentFromLocator); [PAGE_PERCENT] combines both, matching the "8 of 100 (8%)" example
 *  given for it -- a whole-number percent in parentheses, distinct from [PERCENT]'s own
 *  one-decimal format used everywhere else in the app. [CHAPTER_PAGE_PERCENT] shows the current
 *  page within just the current chapter instead of the whole book, alongside the book-wide
 *  percent, e.g. "12 of 34 (67%)" where 12/34 is chapter-relative and 67% is the whole book. */
/** Which of the footer position indicator's facts to show, and in which pre-arranged combination.
 *  Every entry but [CUSTOM] renders as a single string placed by [PositionDisplayAlignment];
 *  [CUSTOM] instead places each fact independently via [ReaderSettings.positionPercentSlot],
 *  [ReaderSettings.positionBookPageSlot] and [ReaderSettings.positionChapterPageSlot], which lets
 *  e.g. the book page sit centred while the chapter page sits hard right. New entries must be
 *  *appended*: this enum is persisted by name inside ReaderSettings' JSON blob (see
 *  ReaderPreferencesStore), so reordering is harmless but renaming silently resets the setting. */
enum class PositionDisplayMode { NONE, PAGE, PERCENT, PAGE_PERCENT, CHAPTER_PAGE_PERCENT, CUSTOM }

enum class PositionDisplayAlignment { LEFT, CENTER, RIGHT }

/** Where one fact sits within the footer bar under [PositionDisplayMode.CUSTOM] -- the per-fact
 *  counterpart to [PositionDisplayAlignment], with an extra "don't show this one at all" state so
 *  each fact can be turned off independently rather than only in the combinations
 *  [PositionDisplayMode]'s other entries offer. Several facts can share a slot; see
 *  ReaderActivity.positionSlotTexts for how they're joined. */
enum class PositionSlot { OFF, LEFT, CENTER, RIGHT }

/**
 * In-book reading preferences (font/spacing/theme/layout) -- distinct from [AppSettings], which
 * is the app's own chrome theme/accent/shelf config, not anything about how a book's text renders.
 *
 * This is a curated subset of the website's much larger Epub settings panel (its settings.ts has
 * ~20 fields across font/spacing/theme/layout/UI-visibility), restricted to what Readium's Kotlin
 * toolkit actually exposes as native EpubPreferences fields -- porting the rest would mean
 * reimplementing pieces of it outside Readium's preference system entirely. Deliberately left out:
 * font weight (flagged "unstable"/WIP on the site itself), ligatures/noRuby/textNormalization
 * (niche, CJK/typography-specific), column count (Readium 3.1.1's ColumnCount enum only has AUTO
 * in this toolkit version, nothing to choose from), and per-language font curation. All of
 * Readium's nullable fields keep their "use the publication's own styling" meaning here too --
 * there's no single "publisher default" enum value that would work uniformly across every field,
 * so it's spelled as null per-field instead.
 *
 * [pageMargins] uses Readium's native EpubPreferences.pageMargins Double preference rather than
 * the website's raw-CSS-injection approach (the website deliberately avoids Readium's own margin
 * preference because, per its own code comments, submitting it fed Readium's internal "Auto"
 * column-count heuristic and had no visible effect in paginated mode there). The Kotlin toolkit's
 * ColumnCount enum only has AUTO in this version (no manual 1/2-column choice to fight over), and
 * this toolkit exposes no public CSS/JS-injection hook for its WebView-rendered spreads, so the
 * website's workaround isn't portable here -- using the native preference is the only available
 * mechanism. Exact documented bounds for pageMargins could not be confirmed (not in the Kotlin
 * toolkit's prose docs, not in readium-css's own preference docs, and unextractable via
 * strings-on-bytecode since it's a constant-pool double literal); 0.5-4.0 default 1.0 is chosen
 * from the toolkit docs' own usage example (`pageMargins = 1.5` shown as a valid value) and
 * readium-css's general convention of expressing this as a multiplier of the base gutter (the
 * upper bound was doubled from an initial 2.0 cap at user request for more room on large screens).
 *
 * [verticalMargin] has no Readium counterpart at all -- EpubPreferences.pageMargins is
 * documented as "Factor applied to horizontal margins" only, and the toolkit exposes no vertical
 * equivalent or CSS-injection hook to fake one. It's applied outside Readium entirely, as plain
 * View padding around the navigator's container in ReaderActivity, in dp rather than a factor
 * since there's no toolkit-side base value to multiply.
 *
 * [showChapterTitle]/[positionDisplayMode]/[positionDisplayAlignment] drive the reading-frame
 * overlays (current TOC chapter title up top, page/percent indicator at the bottom) -- both are
 * app-level Compose UI, not Readium preferences, computed from the live Locator/Publication in
 * ReaderActivity rather than submitted to the navigator.
 */
@Serializable
data class ReaderSettings(
    val theme: ReaderTheme? = null,
    /** Only meaningful when [theme] is [ReaderTheme.CUSTOM] -- "#RRGGBB" hex strings, same
     *  convention as [com.ishireader.app.data.model.AppSettings.accentColor], picked via
     *  ColorWheelPicker. Null (before the user has picked yet) falls back to CUSTOM's own
     *  placeholder hex -- see [effectiveBackgroundHex]/[effectiveTextHex]. */
    val customBackgroundHex: String? = null,
    val customTextHex: String? = null,
    val fontFamily: ReaderFontFamily? = null,
    val fontSize: Double = 1.0,
    val textAlign: ReaderTextAlign? = null,
    val lineHeight: ReaderLineHeight? = null,
    val paragraphSpacing: Double? = null,
    val paragraphIndent: Double? = null,
    val wordSpacing: Double? = null,
    val letterSpacing: Double? = null,
    val hyphens: Boolean? = null,
    val publisherStyles: Boolean = false,
    val layout: ReaderLayout = ReaderLayout.PAGINATED,
    val comicReadingDirection: ComicReadingDirection = ComicReadingDirection.LTR,
    /** Comic-only: shifts which pages get paired into a two-page landscape spread by one (see
     *  EpubPreferences.spreadOffset). Off by default; the user flips this on when a scanned
     *  double-page illustration is landing split across the wrong spread boundary, so its two
     *  halves render together again. */
    val comicSpreadOffset: Boolean = false,
    /** Comic-only: how many pages before/after the current one stay pre-decoded in the pager (see
     *  EpubNavigatorFragment.pagePreloadDistance) -- avoids a blank/loading flash when paging
     *  quickly through a manga's large bitmap pages. 2 means the current page plus 2 ahead and 2
     *  behind. Not exposed for EPUBs: reflowable HTML pages don't have this loading-flash problem. */
    val mangaPreloadPages: Int = 2,
    val pageMargins: Double? = null,
    val verticalMargin: Double = 0.0,
    val showChapterTitle: Boolean = false,
    val positionDisplayMode: PositionDisplayMode = PositionDisplayMode.NONE,
    val positionDisplayAlignment: PositionDisplayAlignment = PositionDisplayAlignment.CENTER,
    /** Where the book-wide progress percent sits under [PositionDisplayMode.CUSTOM]; ignored by
     *  every other mode. Defaults put the percent alongside the book page in the centre and the
     *  chapter page off to the right -- the arrangement CUSTOM was added for -- so picking the
     *  mode is useful before touching any of the three. */
    val positionPercentSlot: PositionSlot = PositionSlot.CENTER,
    /** Where the book-wide page ("206 of 272") sits under [PositionDisplayMode.CUSTOM]. */
    val positionBookPageSlot: PositionSlot = PositionSlot.CENTER,
    /** Where the within-chapter page ("Ch 4/12") sits under [PositionDisplayMode.CUSTOM]. */
    val positionChapterPageSlot: PositionSlot = PositionSlot.RIGHT,
    /** How two facts sharing a slot under [PositionDisplayMode.CUSTOM] are joined: on, with a
     *  middot ("206 of 272 · 67%"); off, with the percent in parentheses the way
     *  [PositionDisplayMode.PAGE_PERCENT] has always shown it ("206 of 272 (67%)"). Only ever
     *  consulted when a slot actually holds more than one fact. */
    val positionSlotsUseMiddot: Boolean = false,
    /** When on, hardware volume-down/volume-up turn pages forward/backward instead of adjusting
     *  the device's media volume -- handled entirely in ReaderActivity's dispatchKeyEvent, not a
     *  Readium/EpubPreferences concept. */
    val volumeButtonsPageTurn: Boolean = false,
    /** A flattened ComponentName (`ComponentName.flattenToString()`) of the activity to send
     *  selected text to for lookup -- e.g. a dictionary or translator app that supports Android's
     *  standard ACTION_PROCESS_TEXT "Process text" intent. Null means no "Dictionary" action is
     *  offered on the selection toolbar (see AnnotationSelectionActionModeCallback). Stored as a
     *  plain string rather than a ComponentName since this class is @Serializable and
     *  ComponentName isn't. */
    val dictionaryAppComponent: String? = null
)

/** Resolves [ReaderSettings.theme] to the background hex actually rendered -- routes
 *  [ReaderTheme.CUSTOM] through [ReaderSettings.customBackgroundHex] instead of that enum entry's
 *  own placeholder value. Null means "Auto" (no override, let Readium/the publisher decide), same
 *  as a null theme always has. */
fun ReaderSettings.effectiveBackgroundHex(): String? = when (theme) {
    null -> null
    ReaderTheme.CUSTOM -> customBackgroundHex ?: ReaderTheme.CUSTOM.backgroundHex
    else -> theme.backgroundHex
}

/** Text-color counterpart to [effectiveBackgroundHex]. */
fun ReaderSettings.effectiveTextHex(): String? = when (theme) {
    null -> null
    ReaderTheme.CUSTOM -> customTextHex ?: ReaderTheme.CUSTOM.textHex
    else -> theme.textHex
}

/** A comic (CBZ/Divina) page is a raw bitmap with no publisher CSS to theme, and Sepia/Paper/
 *  Contrast/Custom don't read well against photographic or inked art -- so rendering is restricted
 *  to plain Light or Dark, defaulting to Dark whenever the persisted theme isn't already one of
 *  those two. [ReaderSettings.verticalMargin] is a text-reading-comfort setting with no comic
 *  equivalent; left on, it pads the navigator's container above/below the page (see
 *  applyContainerAppearance) and shows as solid black/white bars around fixed-layout comic pages,
 *  so it's forced to zero here too. Only used to compute what's actually *rendered* (navigator
 *  preferences, container padding/background); the persisted [ReaderSettings] itself is left
 *  untouched, so an explicit Light/Dark pick or margin made while reading a comic still persists
 *  as a normal settings change, same as any other book. */
fun ReaderSettings.forComicRendering(isComic: Boolean): ReaderSettings {
    if (!isComic) return this
    val themed = if (theme == ReaderTheme.LIGHT || theme == ReaderTheme.DARK) this else copy(theme = ReaderTheme.DARK)
    return if (themed.verticalMargin == 0.0) themed else themed.copy(verticalMargin = 0.0)
}

/** A comic's resources are one bitmap page each, so its "chapter page" is always "1 of 1" and
 *  [PositionDisplayMode.CUSTOM]'s whole point -- placing three facts independently -- collapses to
 *  two, one of which is noise. The comic footer is also a centred pill rather than a full-width
 *  bar (see ReaderActivity's position overlay), with nowhere for a left/right slot to sit. So a
 *  comic renders CUSTOM as [PositionDisplayMode.PAGE_PERCENT] instead. The settings sheet doesn't
 *  offer CUSTOM for comics at all; this only covers a mode persisted from the EPUB side leaking
 *  across, and (like [ReaderSettings.forComicRendering]) changes what's rendered without touching
 *  what's stored. */
fun PositionDisplayMode.forComicRendering(isComic: Boolean): PositionDisplayMode =
    if (isComic && this == PositionDisplayMode.CUSTOM) PositionDisplayMode.PAGE_PERCENT else this

/** [isComic] gates [comicReadingDirection] -- only ever consulted for a comic; a plain EPUB always
 *  submits a null readingProgression so Readium/the publication's own metadata decides (a comic
 *  session's leftover comicReadingDirection must never leak into an EPUB's rendering, since the two
 *  formats' settings are otherwise stored entirely separately -- see ReaderPreferencesStore).
 *
 *  Two-page landscape spreads for comics are NOT set here: EpubPreferences' own init block hard-
 *  rejects any spread value other than null/NEVER/ALWAYS (see EpubPreferences.kt's
 *  `require(spread in listOf(null, Spread.NEVER, Spread.ALWAYS))`) -- [Spread.AUTO] is only a
 *  valid *resolved* EpubSettings value, never a valid user-submitted preference, so submitting it
 *  here crashed on every comic open. Spread is left null (deferring to EpubSettingsResolver's
 *  defaults fallback) and the comic/EPUB AUTO-vs-NEVER split lives where the navigator factory is
 *  built instead (ReaderActivity.showNavigator), via EpubNavigatorFactory.Configuration's
 *  EpubDefaults(spread). */
fun ReaderSettings.toEpubPreferences(isComic: Boolean = false): EpubPreferences {
    val backgroundColor = effectiveBackgroundHex()?.toReadiumColor()
    val textColor = effectiveTextHex()?.toReadiumColor()
    val readingProgression = if (!isComic) {
        null
    } else {
        when (comicReadingDirection) {
            ComicReadingDirection.LTR -> ReadiumReadingProgression.LTR
            ComicReadingDirection.RTL -> ReadiumReadingProgression.RTL
        }
    }
    return EpubPreferences(
        backgroundColor = backgroundColor,
        textColor = textColor,
        fontFamily = fontFamily?.toReadium(),
        fontSize = fontSize,
        textAlign = textAlign?.toReadium(),
        lineHeight = lineHeight?.value,
        paragraphSpacing = paragraphSpacing,
        paragraphIndent = paragraphIndent,
        wordSpacing = wordSpacing,
        letterSpacing = letterSpacing,
        hyphens = hyphens,
        publisherStyles = publisherStyles,
        scroll = layout == ReaderLayout.SCROLLED,
        pageMargins = pageMargins,
        readingProgression = readingProgression,
        spread = null,
        spreadOffset = if (isComic) comicSpreadOffset else null
    )
}

/** Readium's Color is a Kotlin inline value class wrapping a plain @ColorInt Int, not
 *  androidx.compose.ui.graphics.Color -- construct via android.graphics.Color.parseColor. */
private fun String.toReadiumColor(): ReadiumColor = ReadiumColor(android.graphics.Color.parseColor(this))

private fun ReaderFontFamily.toReadium(): FontFamily = when (this) {
    ReaderFontFamily.SERIF -> FontFamily.SERIF
    ReaderFontFamily.SANS_SERIF -> FontFamily.SANS_SERIF
    ReaderFontFamily.MONOSPACE -> FontFamily.MONOSPACE
    ReaderFontFamily.OPEN_DYSLEXIC -> FontFamily.OPEN_DYSLEXIC
}

private fun ReaderTextAlign.toReadium(): TextAlign = when (this) {
    ReaderTextAlign.START -> TextAlign.START
    ReaderTextAlign.JUSTIFY -> TextAlign.JUSTIFY
}

/** Deterministic key for every layout-affecting input to page rendering, for caching a full-book
 *  exact page-count sweep (see PageCountSweeper/ExactPageCountRepository) across sessions that
 *  share it. Covers every field [toEpubPreferences] submits to Readium plus [verticalMargin]
 *  (applied outside Readium, see its own doc comment) and [contentWidthPx]/[contentHeightPx] --
 *  the actual laid-out pixel size of the navigator's container, which feeds Readium's own
 *  column-count "auto" heuristic and so is as much a layout input as any user-facing setting, even
 *  though the user doesn't set it directly. Deliberately excludes [theme] (colors don't reflow
 *  text) and anything about system chrome/inset visibility -- this app's content area doesn't
 *  resize when the status/nav bar show or hide (see ReaderActivity's chrome handling), so chrome
 *  state is not a layout input here. */
fun ReaderSettings.layoutFingerprint(contentWidthPx: Int, contentHeightPx: Int): String = listOf(
    fontFamily, fontSize, textAlign, lineHeight, paragraphSpacing, paragraphIndent,
    wordSpacing, letterSpacing, hyphens, publisherStyles, layout, pageMargins, verticalMargin,
    contentWidthPx, contentHeightPx
).joinToString("|")
