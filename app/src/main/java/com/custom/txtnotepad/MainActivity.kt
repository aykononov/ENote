package com.custom.txtnotepad

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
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
    private lateinit var btnWrap: Button
    private lateinit var horizontalScroll: HorizontalScrollView

    private var currentUri: Uri? = null
    private var isHighlighting = false
    private var isWordWrap = true

    private val handler = Handler(Looper.getMainLooper())
    private val highlightRunnable = Runnable {
        isHighlighting = true
        SyntaxHighlighter.applyHighlight(etEditor.text)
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
        btnWrap = findViewById(R.id.btnWrap)
        horizontalScroll = findViewById(R.id.horizontalScroll)

        val prefs = getSharedPreferences("notepad_prefs", MODE_PRIVATE)
        val savedDraft = prefs.getString("draft_text", "") ?: ""
        if (savedDraft.isNotEmpty()) {
            isHighlighting = true
            etEditor.setText(savedDraft)
            SyntaxHighlighter.applyHighlight(etEditor.text)
            isHighlighting = false
        }

        // Настройка переноса строк (Word Wrap)
        val savedWrap = prefs.getBoolean("word_wrap", true)
        applyWordWrap(savedWrap)

        btnWrap.setOnClickListener {
            val newState = !isWordWrap
            applyWordWrap(newState)
            prefs.edit().putBoolean("word_wrap", newState).apply()
            val msg = if (newState) "Перенос строк: ВКЛ" else "Перенос строк: ВЫКЛ"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        etEditor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (isHighlighting) return
                handler.removeCallbacks(highlightRunnable)
                handler.postDelayed(highlightRunnable, 120)
            }
        })

        findViewById<Button>(R.id.btnNew).setOnClickListener {
            currentUri = null
            tvFileName.text = "note.txt"
            etEditor.setText("")
        }

        findViewById<Button>(R.id.btnOpen).setOnClickListener {
            openFileLauncher.launch(arrayOf("text/plain", "*/*"))
        }

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            val uri = currentUri
            if (uri != null) {
                writeTextToUri(uri)
            } else {
                createFileLauncher.launch("note.txt")
            }
        }
    }

    private fun applyWordWrap(wrap: Boolean) {
        isWordWrap = wrap
        btnWrap.alpha = if (wrap) 1.0f else 0.5f

        etEditor.post {
            val params = etEditor.layoutParams
            if (wrap) {
                // Ограничиваем ширину редактора видимой шириной контейнера
                val containerWidth = horizontalScroll.width.takeIf { it > 0 }
                    ?: resources.displayMetrics.widthPixels
                params.width = containerWidth
                etEditor.maxWidth = containerWidth
                etEditor.setHorizontallyScrolling(false)
                horizontalScroll.isFillViewport = true
                horizontalScroll.scrollTo(0, 0)
            } else {
                // Разрешаем редактору растягиваться вправо без ограничений
                params.width = android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                etEditor.maxWidth = Int.MAX_VALUE
                etEditor.setHorizontallyScrolling(true)
                horizontalScroll.isFillViewport = false
            }
            etEditor.layoutParams = params
            etEditor.requestLayout()
            etEditor.invalidate()
        }
    }


    override fun onPause() {
        super.onPause()
        getSharedPreferences("notepad_prefs", MODE_PRIVATE)
            .edit()
            .putString("draft_text", etEditor.text.toString())
            .apply()
    }

    private fun readTextFromUri(uri: Uri) {
        try {
            contentResolver.openInputStream(uri)?.use { inputStream ->
                val bytes = inputStream.readBytes()
                val content = decodeTextAuto(bytes)
                isHighlighting = true
                etEditor.setText(content)
                SyntaxHighlighter.applyHighlight(etEditor.text)
                isHighlighting = false
                tvFileName.text = uri.lastPathSegment?.substringAfterLast('/') ?: "file.txt"
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Ошибка открытия файла", Toast.LENGTH_SHORT).show()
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
            tvFileName.text = uri.lastPathSegment?.substringAfterLast('/') ?: "note.txt"
            Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Ошибка сохранения файла", Toast.LENGTH_SHORT).show()
        }
    }
}
