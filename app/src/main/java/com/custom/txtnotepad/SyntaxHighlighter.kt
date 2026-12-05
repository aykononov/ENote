package com.custom.txtnotepad

import android.graphics.Color
import android.text.Editable
import android.text.Spannable
import android.text.style.ForegroundColorSpan
import java.util.regex.Pattern

object SyntaxHighlighter {

    // Ваши пастельные цвета для тёмных тем
    private var colorBlue = Color.parseColor("#8EDCFF")
    private var colorGreen = Color.parseColor("#AAFFCC")
    private var colorOrange = Color.parseColor("#FF877E")

    private val LINK_PATTERN = Pattern.compile("(https?://|www\\.)[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+")
    private val EMAIL_PATTERN = Pattern.compile("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")
    private val DOUBLE_QUOTE_PATTERN = Pattern.compile("\"[^\"]*\"")
    private val SINGLE_QUOTE_PATTERN = Pattern.compile("'[^']*'")
    private val IGNORED_WORD_PATTERN = Pattern.compile("[^\\s\"']*\\p{L}[^\\s\"']*")
    private val NUMERIC_PATTERN = Pattern.compile("(?:\\+)?\\b\\d+(?:[./:-]\\d+)*\\b")

    fun setLightMode(isLight: Boolean) {
        if (isLight) {
            // Насыщенные контрастные цвета для светлого фона и сепии
            colorBlue = Color.parseColor("#0969DA")
            colorGreen = Color.parseColor("#116329")
            colorOrange = Color.parseColor("#C2410C")
        } else {
            // Ваши пастельные цвета для тёмных тем
            colorBlue = Color.parseColor("#8EDCFF")
            colorGreen = Color.parseColor("#AAFFCC")
            colorOrange = Color.parseColor("#FF877E")
        }
    }

    fun applyHighlight(editable: Editable) {
        val oldSpans = editable.getSpans(0, editable.length, HighlightSpan::class.java)
        for (span in oldSpans) {
            editable.removeSpan(span)
        }

        val text = editable.toString()
        if (text.isEmpty()) return

        val occupied = BooleanArray(text.length)

        applyPattern(editable, text, LINK_PATTERN, colorBlue, occupied)
        applyPattern(editable, text, EMAIL_PATTERN, colorBlue, occupied)
        applyPattern(editable, text, DOUBLE_QUOTE_PATTERN, colorGreen, occupied)
        applyPattern(editable, text, SINGLE_QUOTE_PATTERN, colorGreen, occupied)
        applyPattern(editable, text, IGNORED_WORD_PATTERN, null, occupied)
        applyPattern(editable, text, NUMERIC_PATTERN, colorOrange, occupied)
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
