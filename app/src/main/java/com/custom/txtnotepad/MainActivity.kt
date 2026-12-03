package com.custom.txtnotepad

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter

class MainActivity : AppCompatActivity() {

    private lateinit var etEditor: EditText
    private lateinit var tvFileName: TextView
    private var currentUri: Uri? = null
    private var isHighlighting = false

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

        val prefs = getSharedPreferences("notepad_prefs", MODE_PRIVATE)
        val savedDraft = prefs.getString("draft_text", "") ?: ""
        if (savedDraft.isNotEmpty()) {
            etEditor.setText(savedDraft)
            SyntaxHighlighter.applyHighlight(etEditor.text)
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
                val reader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8))
                val content = reader.readText()
                etEditor.setText(content)
                SyntaxHighlighter.applyHighlight(etEditor.text)
                tvFileName.text = uri.lastPathSegment?.substringAfterLast('/') ?: "file.txt"
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Ошибка открытия файла", Toast.LENGTH_SHORT).show()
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
