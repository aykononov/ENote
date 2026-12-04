package com.custom.txtnotepad

import android.graphics.Color
import android.text.Editable
import android.text.Spannable
import android.text.style.ForegroundColorSpan
import java.util.regex.Pattern

object SyntaxHighlighter {

    private val COLOR_BLUE = Color.parseColor("#589DF6")
    private val COLOR_GREEN = Color.parseColor("#6A8759")
    private val COLOR_ORANGE = Color.parseColor("#CC7832")

    private val LINK_PATTERN = Pattern.compile("(https?://|www\\.)[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+")
    private val EMAIL_PATTERN = Pattern.compile("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")
    private val DOUBLE_QUOTE_PATTERN = Pattern.compile("\"[^\"]*\"")
    private val SINGLE_QUOTE_PATTERN = Pattern.compile("'[^']*'")
    private val IGNORED_WORD_PATTERN = Pattern.compile("[^\\s\"']*\\p{L}[^\\s\"']*")
    private val NUMERIC_PATTERN = Pattern.compile("(?:\\+)?\\b\\d+(?:[./:-]\\d+)*\\b")

    fun applyHighlight(editable: Editable) {
        val oldSpans = editable.getSpans(0, editable.length, HighlightSpan::class.java)
        for (span in oldSpans) {
            editable.removeSpan(span)
        }

        val text = editable.toString()
        if (text.isEmpty()) return

        val occupied = BooleanArray(text.length)

        applyPattern(editable, text, LINK_PATTERN, COLOR_BLUE, occupied)
        applyPattern(editable, text, EMAIL_PATTERN, COLOR_BLUE, occupied)
        applyPattern(editable, text, DOUBLE_QUOTE_PATTERN, COLOR_GREEN, occupied)
        applyPattern(editable, text, SINGLE_QUOTE_PATTERN, COLOR_GREEN, occupied)
        applyPattern(editable, text, IGNORED_WORD_PATTERN, null, occupied)
        applyPattern(editable, text, NUMERIC_PATTERN, COLOR_ORANGE, occupied)
    }

    private fun applyPattern(
        editable: Editable,
        text: String,
        pattern: Pattern,
        color: Int?,
        occupied: BooleanArray
    ) {
        val matcher = pattern.matcher(text)
        while (matcher.find()) {
            val start = matcher.start()
            val end = matcher.end()
            if (start >= end) continue

            var overlaps = false
            for (i in start until end) {
                if (occupied[i]) {
                    overlaps = true
                    break
                }
            }
            if (!overlaps) {
                for (i in start until end) {
                    occupied[i] = true
                }
                if (color != null) {
                    editable.setSpan(
                        HighlightSpan(color),
                        start,
                        end,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
        }
    }

    private class HighlightSpan(color: Int) : ForegroundColorSpan(color)
}
