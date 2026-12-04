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
    private var currentRealFile: java.io.File? = null

    private var currentFileName = "note.txt"
    private var isModified = false
    private var isHighlighting = false
    private var isWordWrap = true
    private var currentFontSizeSp = 14f

    private val availableFontSizes = listOf(10f, 12f, 14f, 16f, 18f, 20f, 24f)

    private data class FontOption(val title: String, val typeface: android.graphics.Typeface)

    private val availableFonts = listOf(
        FontOption("Monospace (код)", android.graphics.Typeface.MONOSPACE),
        FontOption("Monospace жирный", android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)),
        FontOption("Sans-serif (обычный)", android.graphics.Typeface.SANS_SERIF),
        FontOption("Serif (с засечками)", android.graphics.Typeface.SERIF)
    )

    private var currentFontIndex = 0


    private data class BgTheme(
        val title: String,
        val bgHex: String,
        val textHex: String,
        val hintHex: String,
        val lineNumHex: String,
        val dividerHex: String
    )

    private val availableBgThemes = listOf(
        BgTheme("Тёмный", "#1E1F22", "#BCBEC4", "#5A5D63", "#606366", "#3C3F41"),
        BgTheme("Чёрный", "#000000", "#D4D4D4", "#555555", "#5A5A5A", "#2A2A2A"),
        BgTheme("Графит", "#1B1F28", "#E8EAED", "#80868B", "#70757A", "#3C4043"),
        BgTheme("Сепия", "#F4ECD8", "#3B3228", "#8C7D6B", "#8C7D6B", "#D8CCB4"),
        BgTheme("Светлый", "#FFFFFF", "#1F2328", "#8C959F", "#8C959F", "#D0D7DE")
    )

    private var currentBgIndex = 0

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
            currentRealFile = resolveRealFileFromUri(uri)
            writeTextToUri(uri)
        } else {
            // Возвращаем фокус обратно в текст блокнота при отмене
            etEditor.requestFocus()
        }
    }

    private fun showSaveAsDialog() {
        val input = EditText(this).apply {
            setText(currentFileName)
            setSelection(text.length)
            setSingleLine(true)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
            addView(input)
        }

        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Сохранить как")
            .setView(container)
            .setPositiveButton("Продолжить") { _, _ ->
                val enteredName = input.text.toString().trim().ifBlank { "note.txt" }
                val finalName = if (enteredName.contains('.')) enteredName else "$enteredName.txt"
                createFileLauncher.launch(finalName)
            }
            .setNegativeButton("Отмена") { d, _ ->
                d.dismiss()
                etEditor.requestFocus()
            }
            .create()

        dialog.show()

        // Красим текст кнопок "Сохранить" и "Отмена" в голубой цвет
        val blueColor = Color.parseColor("#589DF6")
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)?.setTextColor(blueColor)
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE)?.setTextColor(blueColor)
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

        // Восстанавливаем цвет фона
        val savedBgIndex = prefs.getInt("bg_theme_index", 0).coerceIn(availableBgThemes.indices)
        applyEditorBackground(savedBgIndex)
        // Восстановление стиля шрифта
        val savedFontIndex = prefs.getInt("font_family_index", 0).coerceIn(availableFonts.indices)
        applyFontFamily(savedFontIndex)


        etEditor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (isHighlighting) return
                if (!isModified) {
                    isModified = true
                    updateFileNameTitle()
                }
                handler.removeCallbacks(highlightRunnable)
                handler.postDelayed(highlightRunnable, 120)
            }
        })

        setupSearchControls()

        btnFileMenu.setOnClickListener {
            showFilePopupMenu(prefs)
        }
        checkAndRequestStoragePermission()
        handleIncomingIntent(intent)
    }

    private fun checkAndRequestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!android.os.Environment.isExternalStorageManager()) {
                try {
                    val intent = Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                    Toast.makeText(this, "Включите «Доступ ко всем файлам» для прямого сохранения", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    val intent = Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    startActivity(intent)
                }
            }
        }
    }

    private fun resolveRealFileFromUri(uri: Uri): java.io.File? {
        try {
            // 1. Обычный file:// путь
            if (uri.scheme.equals("file", ignoreCase = true)) {
                val path = uri.path ?: return null
                val file = java.io.File(path)
                if (file.exists()) return file
            }

            // 2. Стандартный ExternalStorageProvider (Documents / Загрузки / Внутренняя память)
            if (uri.authority == "com.android.externalstorage.documents") {
                val docId = android.provider.DocumentsContract.getDocumentId(uri)
                val split = docId.split(":")
                if (split.size >= 2) {
                    val type = split[0]
                    val relativePath = split[1]
                    if ("primary".equals(type, ignoreCase = true)) {
                        return java.io.File(android.os.Environment.getExternalStorageDirectory(), relativePath)
                    } else {
                        // SD-карта
                        val sdFile = java.io.File("/storage/$type/$relativePath")
                        if (sdFile.exists()) return sdFile
                    }
                }
            }

            // 3. Путь от проводников (включая Samsung My Files), где в конце пути идёт /storage/emulated/0/...
            val decodedPath = Uri.decode(uri.toString())
            val storageIndex = decodedPath.indexOf("/storage/")
            if (storageIndex >= 0) {
                val rawPath = decodedPath.substring(storageIndex)
                val file = java.io.File(rawPath)
                if (file.exists()) return file
            }
        } catch (_: Exception) {
        }
        return null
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
                currentMatchIndex =
                    if (currentMatchIndex - 1 < 0) searchMatches.size - 1 else currentMatchIndex - 1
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
                index =
                    text.indexOf(query, index + query.length.coerceAtLeast(1), ignoreCase = true)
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

        val fontSubMenu = popup.menu.addSubMenu(
            Menu.NONE,
            6,
            7,
            "Размер шрифта (${currentFontSizeSp.toInt()} sp)"
        )

        val familySubMenu = popup.menu.addSubMenu(Menu.NONE, 10, 8, "Шрифт")

        availableFonts.forEachIndexed { index, font ->
            val itemId = 300 + index
            val fontItem = familySubMenu.add(3, itemId, index, font.title)
            fontItem.isCheckable = true
            fontItem.isChecked = (index == currentFontIndex)
        }

        familySubMenu.setGroupCheckable(3, true, true)

        availableFontSizes.forEachIndexed { index, sizeSp ->
            val itemId = 100 + index
            val sizeItem = fontSubMenu.add(1, itemId, index, "${sizeSp.toInt()} sp")
            sizeItem.isCheckable = true
            sizeItem.isChecked = (sizeSp == currentFontSizeSp)
        }
        val bgSubMenu = popup.menu.addSubMenu(Menu.NONE, 9, 8, "Тема")
        availableBgThemes.forEachIndexed { index, theme ->
            val itemId = 200 + index
            val bgItem = bgSubMenu.add(2, itemId, index, theme.title)
            bgItem.isCheckable = true
            bgItem.isChecked = (index == currentBgIndex)
        }
        bgSubMenu.setGroupCheckable(2, true, true)

        fontSubMenu.setGroupCheckable(1, true, true)

        popup.menu.add(Menu.NONE, 7, 8, "Выход")

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> {
                    currentUri = null
                    currentFileName = "note.txt"
                    isModified = false
                    updateFileNameTitle()
                    isHighlighting = true
                    etEditor.setText("")
                    isHighlighting = false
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
                    showSaveAsDialog()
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

                in 200 until (200 + availableBgThemes.size) -> {
                    val selectedIndex = item.itemId - 200
                    applyEditorBackground(selectedIndex)
                    prefs.edit().putInt("bg_theme_index", selectedIndex).apply()
                    true
                }

                in 300 until (300 + availableFonts.size) -> {
                    val selectedIndex = item.itemId - 300
                    applyFontFamily(selectedIndex)
                    prefs.edit().putInt("font_family_index", selectedIndex).apply()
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

    private fun applyFontFamily(index: Int) {
        currentFontIndex = index
        etEditor.typeface = availableFonts[index].typeface
        etEditor.requestLayout()
        etEditor.invalidate()
    }

    private fun applyEditorBackground(index: Int) {
        currentBgIndex = index
        val theme = availableBgThemes[index]
        val bgColor = Color.parseColor(theme.bgHex)

        verticalScroll.setBackgroundColor(bgColor)
        horizontalScroll.setBackgroundColor(bgColor)
        etEditor.setBackgroundColor(bgColor)
        etEditor.setTextColor(Color.parseColor(theme.textHex))
        etEditor.setHintTextColor(Color.parseColor(theme.hintHex))

        (etEditor as? LineNumberEditText)?.updateGutterColors(
            numberColor = Color.parseColor(theme.lineNumHex),
            dividerColor = Color.parseColor(theme.dividerHex)
        )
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
        // 1. Если удалось определить реальный файл на диске — берём его точное имя
        val realName = currentRealFile?.name ?: resolveRealFileFromUri(uri)?.name
        if (!realName.isNullOrBlank()) {
            return realName
        }

        // 2. Пробуем получить DISPLAY_NAME через ContentResolver
        if (uri.scheme == "content") {
            try {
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
            } catch (_: Exception) {
            }
        }

        // 3. Отрезаем имя из последнего сегмента пути (учитывая и '/', и ':')
        val decoded = Uri.decode(uri.toString())
        val lastPart = decoded.substringAfterLast('/').substringAfterLast(':')
        return lastPart.ifBlank { "file.txt" }
    }


    private fun updateFileNameTitle() {
        tvFileName.text = if (isModified) "$currentFileName *" else currentFileName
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
                currentRealFile = resolveRealFileFromUri(uri)
                currentFileName = getFileNameFromUri(uri)
                isModified = false
                updateFileNameTitle()
            }
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Ошибка: ${e.javaClass.simpleName}: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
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
            val realFile = currentRealFile ?: resolveRealFileFromUri(uri)
            if (realFile != null && realFile.exists() && realFile.canWrite()) {
                realFile.writeText(etEditor.text.toString(), Charsets.UTF_8)
                currentRealFile = realFile
                currentFileName = realFile.name
                isModified = false
                updateFileNameTitle()
                Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show()
                return
            }

            // Если файл виртуальный (например, внутри кэша Telegram) — пишем через ContentResolver
            val outputStream = try {
                contentResolver.openOutputStream(uri, "wt")
            } catch (e: Exception) {
                contentResolver.openOutputStream(uri, "w")
            }

            if (outputStream != null) {
                outputStream.use { stream ->
                    OutputStreamWriter(stream, Charsets.UTF_8).use { writer ->
                        writer.write(etEditor.text.toString())
                    }
                }
                currentFileName = getFileNameFromUri(uri)
                isModified = false
                updateFileNameTitle()
                Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show()
            } else {
                createFileLauncher.launch(currentFileName)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Выберите папку для сохранения копии", Toast.LENGTH_SHORT).show()
            createFileLauncher.launch(currentFileName)
        }
    }

//    private fun writeTextToUri(uri: Uri) {
//        try {
//            val outputStream = try {
//                contentResolver.openOutputStream(uri, "wt")
//            } catch (e: Exception) {
//                contentResolver.openOutputStream(uri, "w")
//            }
//
//            if (outputStream == null) {
//                Toast.makeText(this, "Файл только для чтения — выберите место сохранения", Toast.LENGTH_SHORT).show()
//                createFileLauncher.launch(currentFileName)
//                return
//            }
//
//            outputStream.use { stream ->
//                OutputStreamWriter(stream, Charsets.UTF_8).use { writer ->
//                    writer.write(etEditor.text.toString())
//                }
//            }
//            currentRealFile = resolveRealFileFromUri(uri)
//            isModified = false
//            updateFileNameTitle()
//            Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show()
//        } catch (e: SecurityException) {
//            // Если проводник/Telegram выдал права только на чтение — предлагаем "Сохранить как..."
//            Toast.makeText(this, "Нет прав на перезапись — выберите куда сохранить", Toast.LENGTH_SHORT).show()
//            createFileLauncher.launch(currentFileName)
//        } catch (e: Exception) {
//            Toast.makeText(this, "Ошибка сохранения: ${e.message}", Toast.LENGTH_SHORT).show()
//        }
//    }

}
