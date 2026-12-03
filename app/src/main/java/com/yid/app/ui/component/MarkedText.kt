package com.yid.app.ui.component

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

/**
 * The words typed in Search marked in a post's text, every match of every word in any case, as Gmail and Google Keep
 * mark a match (Frontr's and LinkedOut's MarkedText, point 55 of Frontr). Bluesky's text is an AnnotatedString already
 * (its facets: links, mentions, tags), so the text is appended whole and the mark added over each matched run with
 * addStyle, the facets' own spans staying under it.
 * Ported from
 * https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-text/samples/src/main/java/androidx/compose/ui/text/samples/AnnotatedStringBuilderSamples.kt#AnnotatedStringBuilderSample
 * (buildAnnotatedString, append, addStyle(SpanStyle, start, end), toAnnotatedString).
 * not ported: the sample's pushStyle and pop and its Color.Green and Color.Red (the theme's colours come in through
 * [style]); the file's other samples (constructors, string annotations, links, bullet lists: a mark needs only addStyle).
 */
fun annotatedStringWithStyle(text: AnnotatedString, typed: String, style: SpanStyle): AnnotatedString {
    if (typed.isBlank()) return text
    // Which characters sit inside a match; matches of several words, or one inside another, merge by themselves.
    val matched = BooleanArray(text.length)
    for (word in typed.split(' ', '\n', '\t')) {
        if (word.isEmpty()) continue
        for (start in 0..text.length - word.length) {
            if (text.text.regionMatches(start, word, 0, word.length, ignoreCase = true)) {
                for (at in start until start + word.length) matched[at] = true
            }
        }
    }
    return buildAnnotatedString {
        append(text)
        var from = 0
        while (from < text.length) {
            var to = from
            while (to < text.length && matched[to] == matched[from]) to++
            // The marked run, styled over what the text already carries.
            if (matched[from]) addStyle(style, from, to)
            from = to
        }
        toAnnotatedString()
    }
}
