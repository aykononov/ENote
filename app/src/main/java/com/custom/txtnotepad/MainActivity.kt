package com.custom.txtnotepad

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.Editable
import android.text.Spannable
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.util.TypedValue
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.OutputStreamWriter
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

class MainActivity : AppCompatActivity() {

    private lateinit var etEditor: EditText
    private lateinit var tvFileName: TextView
    private lateinit var btnFileMenu: Button
    private lateinit var horizontalScroll: HorizontalScrollView
    private lateinit var verticalScroll: ScrollView

    // Элементы поиска и замены
    private lateinit var searchPanel: LinearLayout
    private lateinit var etSearchQuery: EditText
    private lateinit var etReplaceQuery: EditText
    private lateinit var tvMatchCount: TextView

    private val searchMatches = mutableListOf<IntRange>()
    private var currentMatchIndex = -1

    private var currentUri: Uri? = null
    private var isHighlighting = false
    private var isWordWrap = true
    private var currentFontSizeSp = 14f

    private val availableFontSizes = listOf(10f, 12f, 14f, 16f, 18f, 20f, 24f)

    private val handler = Handler(Looper.getMainLooper())
    private val highlightRunnable = Runnable {
        isHighlighting = true
        SyntaxHighlighter.applyHighlight(etEditor.text)
        if (searchPanel.visibility == View.VISIBLE) {
            updateSearchMatches(jumpToCurrent = false)
        }
        isHighlighting = false
    }

    private val openFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            currentUri = uri
            readTextFromUri(uri)
        }
    }

    private val createFileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        if (uri != null) {
            currentUri = uri
            writeTextToUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        etEditor = findViewById(R.id.etEditor)
        tvFileName = findViewById(R.id.tvFileName)
        btnFileMenu = findViewById(R.id.btnFileMenu)
        horizontalScroll = findViewById(R.id.horizontalScroll)
        verticalScroll = findViewById(R.id.verticalScroll)

        searchPanel = findViewById(R.id.searchPanel)
        etSearchQuery = findViewById(R.id.etSearchQuery)
        etReplaceQuery = findViewById(R.id.etReplaceQuery)
        tvMatchCount = findViewById(R.id.tvMatchCount)

        val prefs = getSharedPreferences("notepad_prefs", MODE_PRIVATE)
        if (prefs.contains("draft_text")) {
            prefs.edit().remove("draft_text").apply()
        }

        val savedFontSize = prefs.getFloat("font_size", 14f)
        applyFontSize(savedFontSize)

        val savedWrap = prefs.getBoolean("word_wrap", true)
        applyWordWrap(savedWrap)

        etEditor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (isHighlighting) return
                handler.removeCallbacks(highlightRunnable)
                handler.postDelayed(highlightRunnable, 120)
            }
        })

        setupSearchControls()

        btnFileMenu.setOnClickListener {
            showFilePopupMenu(prefs)
        }

        handleIncomingIntent(intent)
    }
    private fun setupSearchControls() {
        etSearchQuery.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                currentMatchIndex = 0
                updateSearchMatches(jumpToCurrent = true)
            }
        })

        findViewById<Button>(R.id.btnNextMatch).setOnClickListener {
            if (searchMatches.isNotEmpty()) {
                currentMatchIndex = (currentMatchIndex + 1) % searchMatches.size
                updateSearchMatches(jumpToCurrent = true)
            }
        }

        findViewById<Button>(R.id.btnPrevMatch).setOnClickListener {
            if (searchMatches.isNotEmpty()) {
                currentMatchIndex = if (currentMatchIndex - 1 < 0) searchMatches.size - 1 else currentMatchIndex - 1
                updateSearchMatches(jumpToCurrent = true)
            }
        }

        findViewById<Button>(R.id.btnReplaceOne).setOnClickListener {
            if (searchMatches.isEmpty() || currentMatchIndex !in searchMatches.indices) return@setOnClickListener
            val range = searchMatches[currentMatchIndex]
            val replacement = etReplaceQuery.text.toString()
            etEditor.text.replace(range.first, range.last + 1, replacement)
            updateSearchMatches(jumpToCurrent = true)
        }

        findViewById<Button>(R.id.btnReplaceAll).setOnClickListener {
            val query = etSearchQuery.text.toString()
            if (query.isEmpty() || searchMatches.isEmpty()) return@setOnClickListener
            val replacement = etReplaceQuery.text.toString()
            val count = searchMatches.size
            val newText = etEditor.text.toString().replace(query, replacement, ignoreCase = true)
            etEditor.setText(newText)
            SyntaxHighlighter.applyHighlight(etEditor.text)
            updateSearchMatches(jumpToCurrent = false)
            Toast.makeText(this, "Заменено совпадений: $count", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnCloseSearch).setOnClickListener {
            searchPanel.visibility = View.GONE
            clearSearchSpans()
        }
    }

    private fun clearSearchSpans() {
        val editable = etEditor.text
        val oldSpans = editable.getSpans(0, editable.length, SearchHighlightSpan::class.java)
        for (span in oldSpans) {
            editable.removeSpan(span)
        }
    }

    private fun updateSearchMatches(jumpToCurrent: Boolean) {
        isHighlighting = true
        clearSearchSpans()
        searchMatches.clear()

        val query = etSearchQuery.text.toString()
        val text = etEditor.text.toString()

        if (query.isNotEmpty()) {
            var index = text.indexOf(query, 0, ignoreCase = true)
            while (index >= 0) {
                searchMatches.add(index until (index + query.length))
                index = text.indexOf(query, index + query.length.coerceAtLeast(1), ignoreCase = true)
            }
        }

        if (searchMatches.isEmpty()) {
            currentMatchIndex = -1
            tvMatchCount.text = "0/0"
            isHighlighting = false
            return
        }

        if (currentMatchIndex !in searchMatches.indices) {
            currentMatchIndex = 0
        }

        tvMatchCount.text = "${currentMatchIndex + 1}/${searchMatches.size}"

        val editable = etEditor.text
        searchMatches.forEachIndexed { idx, range ->
            val bgColor = if (idx == currentMatchIndex) {
                Color.parseColor("#80D97706") // Яркий оранжевый для текущего совпадения
            } else {
                Color.parseColor("#4D589DF6") // Синий для остальных совпадений
            }
            editable.setSpan(
                SearchHighlightSpan(bgColor),
                range.first,
                range.last + 1,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }

        if (jumpToCurrent) {
            val activeRange = searchMatches[currentMatchIndex]
            etEditor.setSelection(activeRange.first, activeRange.last + 1)
            val layout = etEditor.layout
            if (layout != null) {
                val line = layout.getLineForOffset(activeRange.first)
                val targetY = (layout.getLineTop(line) - 120).coerceAtLeast(0)
                verticalScroll.smoothScrollTo(0, targetY)
            }
        }

        isHighlighting = false
    }

    private class SearchHighlightSpan(color: Int) : BackgroundColorSpan(color)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(incomingIntent: Intent?) {
        if (incomingIntent == null) return

        val uri: Uri? = when (incomingIntent.action) {
            Intent.ACTION_VIEW -> incomingIntent.data
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    incomingIntent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    incomingIntent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            }
            else -> null
        }

        if (uri != null) {
            currentUri = uri
            readTextFromUri(uri)
        }
    }

    private fun showFilePopupMenu(prefs: android.content.SharedPreferences) {
        val popup = PopupMenu(this, btnFileMenu)
        popup.menu.add(Menu.NONE, 1, 1, "Новый")
        popup.menu.add(Menu.NONE, 2, 2, "Открыть")
        popup.menu.add(Menu.NONE, 3, 3, "Сохранить")
        popup.menu.add(Menu.NONE, 4, 4, "Сохранить как...")
        popup.menu.add(Menu.NONE, 8, 5, "Поиск и замена")

        val wrapItem = popup.menu.add(Menu.NONE, 5, 6, "Перенос строк")
        wrapItem.isCheckable = true
        wrapItem.isChecked = isWordWrap

        val fontSubMenu = popup.menu.addSubMenu(Menu.NONE, 6, 7, "Размер шрифта (${currentFontSizeSp.toInt()} sp)")
        availableFontSizes.forEachIndexed { index, sizeSp ->
            val itemId = 100 + index
            val sizeItem = fontSubMenu.add(1, itemId, index, "${sizeSp.toInt()} sp")
            sizeItem.isCheckable = true
            sizeItem.isChecked = (sizeSp == currentFontSizeSp)
        }
        fontSubMenu.setGroupCheckable(1, true, true)

        popup.menu.add(Menu.NONE, 7, 8, "Выход")

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> {
                    currentUri = null
                    tvFileName.text = "note.txt"
                    etEditor.setText("")
                    true
                }
                2 -> {
                    openFileLauncher.launch(arrayOf("text/plain", "*/*"))
                    true
                }
                3 -> {
                    val uri = currentUri
                    if (uri != null) {
                        writeTextToUri(uri)
                    } else {
                        createFileLauncher.launch("note.txt")
                    }
                    true
                }
                4 -> {
                    val defaultName = tvFileName.text.toString().ifBlank { "note.txt" }
                    createFileLauncher.launch(defaultName)
                    true
                }
                8 -> {
                    searchPanel.visibility = View.VISIBLE
                    etSearchQuery.requestFocus()
                    updateSearchMatches(jumpToCurrent = true)
                    true
                }
                5 -> {
                    val newState = !isWordWrap
                    applyWordWrap(newState)
                    prefs.edit().putBoolean("word_wrap", newState).apply()
                    true
                }
                in 100 until (100 + availableFontSizes.size) -> {
                    val selectedSize = availableFontSizes[item.itemId - 100]
                    applyFontSize(selectedSize)
                    prefs.edit().putFloat("font_size", selectedSize).apply()
                    true
                }
                7 -> {
                    finishAndRemoveTask()
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun applyFontSize(sizeSp: Float) {
        currentFontSizeSp = sizeSp
        etEditor.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        etEditor.requestLayout()
        etEditor.invalidate()
    }

    private fun applyWordWrap(wrap: Boolean) {
        isWordWrap = wrap

        etEditor.post {
            val params = etEditor.layoutParams
            if (wrap) {
                val containerWidth = horizontalScroll.width.takeIf { it > 0 }
                    ?: resources.displayMetrics.widthPixels
                params.width = containerWidth
                etEditor.maxWidth = containerWidth
                etEditor.setHorizontallyScrolling(false)
                horizontalScroll.isFillViewport = true
                horizontalScroll.scrollTo(0, 0)
            } else {
                params.width = ViewGroup.LayoutParams.WRAP_CONTENT
                etEditor.maxWidth = Int.MAX_VALUE
                etEditor.setHorizontallyScrolling(true)
                horizontalScroll.isFillViewport = false
            }
            etEditor.layoutParams = params
            etEditor.requestLayout()
            etEditor.invalidate()
        }
    }

    private fun getFileNameFromUri(uri: Uri): String {
        if (uri.scheme == "content") {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0) {
                        val displayName = cursor.getString(nameIndex)
                        if (!displayName.isNullOrBlank()) {
                            return displayName
                        }
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file.txt"
    }

    private fun readTextFromUri(uri: Uri) {
        try {
            val inputStream = contentResolver.openInputStream(uri)
            if (inputStream == null) {
                Toast.makeText(this, "Не удалось получить поток файла", Toast.LENGTH_LONG).show()
                return
            }
            inputStream.use { stream ->
                val bytes = stream.readBytes()
                val content = decodeTextAuto(bytes)
                isHighlighting = true
                etEditor.setText(content)
                SyntaxHighlighter.applyHighlight(etEditor.text)
                isHighlighting = false
                tvFileName.text = getFileNameFromUri(uri)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Ошибка: ${e.javaClass.simpleName}: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun decodeTextAuto(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""

        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }

        if (bytes.size >= 2 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xFE.toByte()
        ) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }

        if (bytes.size >= 2 &&
            bytes[0] == 0xFE.toByte() &&
            bytes[1] == 0xFF.toByte()
        ) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }

        return try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: Exception) {
            String(bytes, Charset.forName("windows-1251"))
        }
    }

    private fun writeTextToUri(uri: Uri) {
        try {
            contentResolver.openOutputStream(uri, "wt")?.use { outputStream ->
                OutputStreamWriter(outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(etEditor.text.toString())
                }
            }
            tvFileName.text = getFileNameFromUri(uri)
            Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Ошибка сохранения файла", Toast.LENGTH_SHORT).show()
        }
    }
}
