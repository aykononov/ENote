package ru.aykononov.enote

import android.R
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatEditText

class LineNumberEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = R.attr.editTextStyle
) : AppCompatEditText(context, attrs, defStyleAttr) {

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#606366")
        textAlign = Paint.Align.RIGHT
    }

    private val dividerPaint = Paint().apply {
        color = Color.parseColor("#3C3F41")
        strokeWidth = 2f
    }

    private var lastLineCount = -1
    private var lastTextSize = -1f

    init {
        updateLeftPadding(1)
    }

    private fun updateLeftPadding(digits: Int) {
        linePaint.textSize = textSize * 0.85f
        val charWidth = linePaint.measureText("0")
        val gutterWidth = (charWidth * digits + 32f).toInt()
        if (paddingLeft != gutterWidth) {
            setPadding(gutterWidth, paddingTop, paddingRight, paddingBottom)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val currentLayout = layout
        if (currentLayout != null) {
            val totalLines = lineCount.coerceAtLeast(1)
            if (totalLines != lastLineCount || textSize != lastTextSize) {
                lastLineCount = totalLines
                lastTextSize = textSize
                updateLeftPadding(totalLines.toString().length.coerceAtLeast(2))
            }

            linePaint.textSize = textSize * 0.85f

            val dividerX = paddingLeft - 14f
            canvas.drawLine(
                dividerX,
                scrollY.toFloat(),
                dividerX,
                (scrollY + height).toFloat(),
                dividerPaint
            )

            val firstVisibleLine = currentLayout.getLineForVertical(scrollY)
            val lastVisibleLine = currentLayout.getLineForVertical(scrollY + height)
            val numberX = paddingLeft - 24f

            var logicalLineNumber = 1
            for (i in 0 until firstVisibleLine) {
                if (i == 0 || text?.getOrNull(currentLayout.getLineStart(i) - 1) == '\n') {
                    logicalLineNumber++
                }
            }

            for (i in firstVisibleLine..lastVisibleLine) {
                val lineStart = currentLayout.getLineStart(i)
                val isNewParagraph = i == 0 || text?.getOrNull(lineStart - 1) == '\n'
                if (isNewParagraph) {
                    val baseline = currentLayout.getLineBaseline(i) + totalPaddingTop
                    canvas.drawText(logicalLineNumber.toString(), numberX, baseline.toFloat(), linePaint)
                    logicalLineNumber++
                }
            }
        }

        super.onDraw(canvas)
    }

    fun updateGutterColors(numberColor: Int, dividerColor: Int) {
        linePaint.color = numberColor
        dividerPaint.color = dividerColor
        invalidate()
    }
}
