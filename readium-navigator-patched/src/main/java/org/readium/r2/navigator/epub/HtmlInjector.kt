/*
 * Copyright 2022 Readium Foundation. All rights reserved.
 * Use of this source code is governed by the BSD-style license
 * available in the top-level LICENSE file of the project.
 */

package org.readium.r2.navigator.epub

import org.readium.r2.navigator.epub.css.ReadiumCss
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.epub.EpubLayout
import org.readium.r2.shared.publication.presentation.presentation
import org.readium.r2.shared.publication.services.isProtected
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.util.Try
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.data.ReadError
import org.readium.r2.shared.util.mediatype.MediaType
import org.readium.r2.shared.util.resource.Resource
import org.readium.r2.shared.util.resource.TransformingResource
import timber.log.Timber

/**
 * Injects the Readium CSS files and scripts in the HTML [Resource] receiver.
 *
 * @param baseHref Base URL where the Readium CSS and scripts are served.
 */
@OptIn(ExperimentalReadiumApi::class)
internal fun Resource.injectHtml(
    publication: Publication,
    mediaType: MediaType,
    css: ReadiumCss,
    baseHref: AbsoluteUrl,
    disableSelectionWhenProtected: Boolean,
): Resource =
    TransformingResource(this) { bytes ->
        if (!mediaType.isHtml) {
            return@TransformingResource Try.success(bytes)
        }

        var content = bytes.toString(mediaType.charset ?: Charsets.UTF_8).trim()

        // CLAUDE-ADDED: EPUB resources are served with the media type the OPF manifest declares,
        // which for almost every ebook is application/xhtml+xml -- so the WebView parses them with
        // Chromium's XML parser, which halts at the first well-formedness error and renders only
        // the content preceding it. A bare void element (`<br>` rather than `<br/>`) is valid HTML5
        // but not valid XML, and converter-produced ebooks carry them constantly: the chapter
        // simply stops mid-sentence at the offending tag, with no error shown. Self-closing them
        // before the WebView ever sees the document fixes that class of truncation without giving
        // up strict parsing for the well-formed majority (serving everything as text/html would
        // switch all books to the HTML parser, which reads `<div/>` as an *unclosed* `<div>` and so
        // risks breaking nesting in books that render correctly today). A conforming document has
        // these already self-closed, so this is a no-op there rather than a rewrite.
        content = VOID_ELEMENT_START_TAG.replace(content) { match ->
            val attributes = match.groupValues[2]
            if (attributes.trimEnd().endsWith("/")) {
                match.value
            } else {
                "<${match.groupValues[1]}$attributes/>"
            }
        }

        val injectables = mutableListOf<String>()

        if (publication.metadata.presentation.layout == EpubLayout.FIXED) {
            injectables.add(
                script(baseHref.resolve(Url("readium/scripts/readium-fixed.js")!!))
            )
        } else {
            content = try {
                css.injectHtml(content)
            } catch (e: Exception) {
                return@TransformingResource Try.failure(ReadError.Decoding(e))
            }

            injectables.add(
                script(
                    baseHref.resolve(Url("readium/scripts/readium-reflowable.js")!!)
                )
            )

            // CLAUDE-ADDED: ReadiumCSS-before.css only sets word-wrap:break-word on headers/links
            // and CJK-language blocks, not on ordinary body text -- a long unbreakable token (a
            // long word, URL, etc.) in a paragraph can overflow its paginated column into the next
            // page instead of wrapping. Overriding here rather than editing the vendored CSS file.
            injectables.add(
                """
                <style>
                body, p, div, span, li, blockquote, td, th, figcaption {
                    overflow-wrap: anywhere;
                }
                </style>
            """
            )
        }

        // Disable the text selection if the publication is protected.
        // FIXME: This is a hack until proper LCP copy is implemented, see https://github.com/readium/kotlin-toolkit/issues/221
        if (disableSelectionWhenProtected && publication.isProtected) {
            injectables.add(
                """
                <style>
                *:not(input):not(textarea) {
                    user-select: none;
                    -webkit-user-select: none;
                }
                </style>
            """
            )
        }

        val headEndIndex = content.indexOf("</head>", 0, true)
        if (headEndIndex == -1) {
            Timber.e("</head> closing tag not found in resource with href: $sourceUrl")
        } else {
            content = StringBuilder(content)
                .insert(headEndIndex, "\n" + injectables.joinToString("\n") + "\n")
                .toString()
        }

        Try.success(content.toByteArray())
    }

private fun script(src: Url): String =
    """<script type="text/javascript" src="$src"></script>"""

/** The HTML void elements, which have no end tag and so must be written self-closed to be
 *  well-formed XML. Group 1 is the tag name, group 2 its attribute text (empty for a bare tag);
 *  `[^<>]*` keeps a match from running past the end of its own tag. */
private val VOID_ELEMENT_START_TAG =
    Regex(
        "<(area|base|br|col|embed|hr|img|input|link|meta|param|source|track|wbr)(\\s[^<>]*|)>",
        RegexOption.IGNORE_CASE
    )
