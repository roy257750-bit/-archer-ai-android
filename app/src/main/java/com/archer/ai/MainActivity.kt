package com.archer.ai

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var prefs: SharedPreferences
    private lateinit var chatBox: TextView
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var tts: TextToSpeech

    private val history = mutableListOf<Pair<String, String>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("archer", MODE_PRIVATE)
        tts = TextToSpeech(this, this)
        buildUi()

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        }
        if (apiKey().isEmpty()) showSettings()
    }

    override fun onDestroy() {
        tts.shutdown()
        super.onDestroy()
    }

    // ---------- UI ----------

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1020"))
            setPadding(24, 24, 24, 24)
        }

        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(TextView(this).apply {
            text = "Archer AI"
            textSize = 22f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        top.addView(Button(this).apply {
            text = "⚙"
            setOnClickListener { showSettings() }
        })
        root.addView(top)

        chatBox = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            setLineSpacing(0f, 1.2f)
        }
        scroll = ScrollView(this).apply { addView(chatBox) }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        input = EditText(this).apply {
            hint = "বাংলায় লিখুন..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(input)
        row.addView(Button(this).apply {
            text = "🎤"
            setOnClickListener { startListening() }
        })
        row.addView(Button(this).apply {
            text = "➤"
            setOnClickListener { send(input.text.toString()) }
        })
        root.addView(row)

        setContentView(root)
        append("AI: হ্যালো! আমি আর্চার। কথা বলুন, বা লিখুন।")
    }

    private fun append(line: String) {
        chatBox.append(line + "\n\n")
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    // ---------- Settings ----------

    private fun apiKey() = prefs.getString("key", "") ?: ""
    private fun model() = prefs.getString("model", "gemini-3.8-flash") ?: "gemini-3.8-flash"

    private fun showSettings() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 0)
        }
        val keyField = EditText(this).apply {
            hint = "Gemini API key"
            setText(apiKey())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val modelField = EditText(this).apply {
            hint = "Model name"
            setText(model())
        }
        box.addView(keyField)
        box.addView(modelField)

        AlertDialog.Builder(this)
            .setTitle("সেটিংস")
            .setView(box)
            .setPositiveButton("সেভ") { _, _ ->
                prefs.edit()
                    .putString("key", keyField.text.toString().trim())
                    .putString("model", modelField.text.toString().trim().ifEmpty { "gemini-3.8-flash" })
                    .apply()
                append("AI: সেটিংস সেভ হয়েছে।")
            }
            .setNegativeButton("বাতিল", null)
            .show()
    }

    // ---------- Chat ----------

    private fun send(text: String) {
        val msg = text.trim()
        if (msg.isEmpty()) return
        input.setText("")
        append("আপনি: $msg")

        val key = apiKey()
        if (key.isEmpty()) {
            append("AI: আগে ⚙ থেকে API key দিন।")
            return
        }

        history.add("user" to msg)
        val snapshot = history.takeLast(20)
        val usedModel = model()

        Thread {
            val reply = try {
                Gemini.ask(key, usedModel, snapshot)
            } catch (e: Exception) {
                Reply("ত্রুটি হয়েছে: ${e.message}", "none", "")
            }
            runOnUiThread { handleReply(reply) }
        }.start()
    }

    private fun handleReply(r: Reply) {
        append("AI: ${r.reply}")
        if (r.reply.isNotEmpty()) {
            history.add("model" to r.reply)
            speak(r.reply)
        }
        when (r.action) {
            "open_app" -> openApp(r.target)
            "open_map" -> openMap(r.target)
        }
    }

    private fun speak(t: String) {
        tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "reply")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val r = tts.setLanguage(Locale("bn", "BD"))
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.US)
            }
        }
    }

    // ---------- Actions ----------

    private fun openApp(name: String) {
        if (name.isBlank()) return
        val pm = packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val match = pm.queryIntentActivities(launcher, 0).firstOrNull {
            it.loadLabel(pm).toString().contains(name, ignoreCase = true)
        }
        if (match == null) {
            append("AI: '$name' নামের কোনো অ্যাপ পাইনি।")
            return
        }
        pm.getLaunchIntentForPackage(match.activityInfo.packageName)?.let { startActivity(it) }
    }

    private fun openMap(place: String) {
        if (place.isBlank()) return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place)))
        try {
            startActivity(intent)
        } catch (e: Exception) {
            append("AI: ম্যাপ অ্যাপ পাওয়া যায়নি।")
        }
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            append("AI: এই ফোনে ভয়েস সুবিধা নেই।")
            return
        }
        val rec = SpeechRecognizer.createSpeechRecognizer(this)
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                rec.destroy()
                if (!spoken.isNullOrEmpty()) send(spoken)
            }
            override fun onError(error: Int) {
                rec.destroy()
                append("AI: ঠিকমতো শুনতে পারিনি, আবার চাপুন।")
            }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        rec.startListening(intent)
    }
}
