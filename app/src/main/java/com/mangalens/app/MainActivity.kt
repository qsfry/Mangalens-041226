package com.mangalens.app

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private lateinit var urlBox: EditText
    private lateinit var sw: SwitchCompat
    private lateinit var status: TextView
    private val translators = HashMap<String, Translator>()
    private val mtJs: String by lazy { assets.open("mt.js").bufferedReader().use { it.readText() } }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        web = findViewById(R.id.web)
        urlBox = findViewById(R.id.urlBox)
        sw = findViewById(R.id.translateSwitch)
        status = findViewById(R.id.status)

        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.loadWithOverviewMode = true
        web.settings.useWideViewPort = true
        web.addJavascriptInterface(Bridge(), "Android")
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                urlBox.setText(url ?: "")
                view.evaluateJavascript(mtJs, null)
                if (sw.isChecked) view.evaluateJavascript("window.__mt && __mt.start()", null)
            }
        }

        sw.setOnCheckedChangeListener { _, on ->
            if (on) {
                status.text = "Translating Korean/Japanese…"
                web.evaluateJavascript("window.__mt && __mt.start()", null)
            } else {
                status.text = ""
                web.evaluateJavascript("window.__mt && __mt.stop()", null)
            }
        }

        findViewById<Button>(R.id.goBtn).setOnClickListener { go() }
        urlBox.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_GO) { go(); true } else false
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else finish()
            }
        })

        web.loadUrl("https://www.google.com")
    }

    private fun go() {
        val t = urlBox.text.toString().trim()
        if (t.isEmpty()) return
        val url = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            !t.contains(" ") && t.contains(".") -> "https://$t"
            else -> "https://www.google.com/search?q=" + java.net.URLEncoder.encode(t, "UTF-8")
        }
        web.loadUrl(url)
    }

    // Korean (Hangul) -> ko, anything with kana or kanji -> ja
    private fun langOf(text: String): String {
        for (c in text) {
            if (c in '\uAC00'..'\uD7AF' || c in '\u1100'..'\u11FF') return TranslateLanguage.KOREAN
        }
        return TranslateLanguage.JAPANESE
    }

    private fun translatorFor(lang: String): Translator =
        translators.getOrPut(lang) {
            Translation.getClient(
                TranslatorOptions.Builder()
                    .setSourceLanguage(lang)
                    .setTargetLanguage(TranslateLanguage.ENGLISH)
                    .build()
            )
        }

    private fun handle(json: String) {
        val arr = JSONArray(json)
        val total = arr.length()
        if (total == 0) return
        val results = JSONArray()
        var done = 0

        fun finish(id: Int, text: String) {
            results.put(JSONObject().put("i", id).put("t", text))
            done++
            if (done == total) {
                web.evaluateJavascript("window.__mt && __mt.apply($results)", null)
            }
        }

        for (k in 0 until total) {
            val o = arr.getJSONObject(k)
            val id = o.getInt("i")
            val text = o.getString("t")
            val tr = translatorFor(langOf(text))
            tr.downloadModelIfNeeded()
                .addOnSuccessListener {
                    tr.translate(text)
                        .addOnSuccessListener { out -> finish(id, out) }
                        .addOnFailureListener { finish(id, text) }
                }
                .addOnFailureListener {
                    status.text = "Language pack download failed (needs internet the first time)"
                    finish(id, text)
                }
        }
    }

    inner class Bridge {
        @JavascriptInterface
        fun translate(json: String) {
            runOnUiThread { handle(json) }
        }
    }

    override fun onDestroy() {
        translators.values.forEach { it.close() }
        super.onDestroy()
    }
}
