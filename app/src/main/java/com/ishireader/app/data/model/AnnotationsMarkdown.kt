package com.ishireader.app.data.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Mirrors exportNotes.ts's buildAnnotationsMarkdown: one markdown document combining a book's
 *  notes, highlights, and bookmarks, oldest first (their actual writing order), each with its
 *  timestamp and the passage it was attached to (if any). note.text is itself markdown, embedded
 *  as-is rather than escaped. */
fun buildAnnotationsMarkdown(
    title: String,
    author: String?,
    notes: List<StoredNote>,
    highlights: List<StoredHighlight> = emptyList(),
    bookmarks: List<StoredBookmark> = emptyList()
): String {
    val header = "# $title\n" + (author?.takeIf { it.isNotBlank() }?.let { "*by $it*\n" } ?: "")

    val entries = buildList {
        notes.forEach { note ->
            add(AnnotationEntry(note.createdAt, "Note", null, note.chapterTitle, quoteOf(note.locator), note.text))
        }
        highlights.forEach { highlight ->
            add(AnnotationEntry(highlight.createdAt, "Highlight", highlight.color, highlight.chapterTitle, quoteOf(highlight.locator), null))
        }
        bookmarks.forEach { bookmark ->
            add(AnnotationEntry(bookmark.createdAt, "Bookmark", null, bookmark.chapterTitle, quoteOf(bookmark.locator), null))
        }
    }.sortedBy { it.createdAt }

    if (entries.isEmpty()) {
        return "$header\n_No annotations yet._\n"
    }

    val counts = mutableMapOf<String, Int>()
    val sections = entries.map { entry ->
        val n = (counts[entry.kind] ?: 0) + 1
        counts[entry.kind] = n

        buildList {
            val detail = entry.detail?.let { " ($it)" } ?: ""
            add("## ${entry.kind} $n$detail — ${formatNoteTimestamp(entry.createdAt)}")
            entry.chapterTitle?.let { add("*$it*") }
            entry.quote?.let { add("> $it") }
            entry.body?.let { add(it) }
        }.joinToString("\n\n")
    }

    return "$header\n${sections.joinToString("\n\n---\n\n")}\n"
}

private data class AnnotationEntry(
    val createdAt: Double,
    val kind: String,
    val detail: String?,
    val chapterTitle: String?,
    val quote: String?,
    val body: String?
)

private fun quoteOf(locator: JsonElement?): String? =
    (locator?.jsonObject?.get("text")?.jsonObject?.get("highlight") as? JsonPrimitive)?.contentOrNull

private fun formatNoteTimestamp(epochMillis: Double): String {
    val formatter = SimpleDateFormat("MMM d, yyyy h:mm a", Locale.getDefault())
    return formatter.format(Date(epochMillis.toLong()))
}

/** Keeps the export filename filesystem-safe without mangling the title past recognition. */
fun annotationsExportFilename(title: String): String {
    val safeTitle = title.trim()
        .replace(Regex("[\\\\/:*?\"<>|]+"), "-")
        .replace(Regex("\\s+"), " ")
        .trim()
    return "${safeTitle.ifEmpty { "Untitled" }} - Annotations.md"
}
