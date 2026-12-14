package com.kafinet.asannet

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.kafinet.asannet.databinding.ActivityContactBinding
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** راه‌های ارتباطی از contacts.json (کنار content.json) خونده می‌شه و از پنل مدیریت عوض می‌شه. */
class ContactActivity : AppCompatActivity() {

    private lateinit var binding: ActivityContactBinding
    private lateinit var list: LinearLayout

    private val social = mapOf(
        "instagram" to "اینستاگرام", "telegram" to "تلگرام", "eitaa" to "ایتا",
        "bale" to "بله", "whatsapp" to "واتس‌اپ"
    )
    private val fallback = """[{"type":"eitaa","value":"ASAN_NETT"}]"""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityContactBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }

        // ظرف کارت‌ها رو داخل ScrollView می‌ذاریم تا با موارد زیاد هم اسکرول بشه
        list = binding.rowPhone.parent as LinearLayout
        val root = list.parent as ViewGroup
        val index = root.indexOfChild(list)
        root.removeView(list)
        val scroll = ScrollView(this)
        scroll.addView(list)
        root.addView(scroll, index, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val prefs = getSharedPreferences("contacts", MODE_PRIVATE)
        render(prefs.getString("json", null) ?: fallback)

        val base = getString(R.string.remote_content_url)
        if (base.isBlank()) return
        val url = base.substringBeforeLast('/') + "/contacts.json?t=" + System.currentTimeMillis()
        thread {
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 4000
                c.readTimeout = 4000
                c.useCaches = false
                if (c.responseCode != HttpURLConnection.HTTP_OK) return@thread
                val text = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                JSONArray(text)
                prefs.edit().putString("json", text).apply()
                runOnUiThread { if (!isDestroyed) render(text) }
            } catch (_: Exception) {
                // بدون اینترنت، همون مقدار قبلی می‌مونه
            }
        }
    }

    private fun render(json: String) {
        list.removeAllViews()
        val array = try { JSONArray(json) } catch (_: Exception) { JSONArray(fallback) }
        val items = (0 until array.length()).mapNotNull { array.optJSONObject(it) }
            .map { it.optString("type") to it.optString("value").trim() }
            .filter { it.second.isNotEmpty() }

        items.filter { it.first == "phone" }.forEach { (_, value) ->
            val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$value"))
            card(getString(R.string.contact_phone_label), listOf(value to dial))
        }
        val networks = items.filter { it.first in social }.map { (type, value) ->
            val isLink = value.contains("/")
            val label = social.getValue(type) + if (isLink || type == "whatsapp") "" else ":  @" + value.removePrefix("@")
            label to Intent(Intent.ACTION_VIEW, Uri.parse(socialUrl(type, value)))
        }
        if (networks.isNotEmpty()) card("شبکه‌های اجتماعی", networks)
        items.filter { it.first == "email" }.forEach { (_, value) ->
            val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$value"))
            card(getString(R.string.contact_email_label), listOf(value to mail))
        }
        if (list.childCount == 0) card(getString(R.string.contact_title), listOf(getString(R.string.contact_placeholder) to null))
    }

    private fun socialUrl(type: String, value: String): String {
        if (value.startsWith("http", ignoreCase = true)) return value
        if (value.contains("/")) return "https://$value"
        val id = value.removePrefix("@")
        return when (type) {
            "instagram" -> "https://instagram.com/$id"
            "telegram" -> "https://t.me/$id"
            "eitaa" -> "https://eitaa.com/$id"
            "bale" -> "https://ble.ir/$id"
            else -> {
                val digits = id.filter { it.isDigit() }.map { Character.getNumericValue(it) }.joinToString("")
                "https://wa.me/" + if (digits.startsWith("0")) "98" + digits.drop(1) else digits
            }
        }
    }

    private fun card(title: String, rows: List<Pair<String, Intent?>>) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(16), dp(16), dp(8))
        box.setBackgroundResource(R.drawable.card_ripple)
        box.addView(label(title, 17f, R.color.text_muted))
        rows.forEach { (value, intent) ->
            val row = label(value, 19f, R.color.text_main)
            row.setPadding(0, dp(10), 0, dp(10))
            if (intent != null) row.setOnClickListener {
                try {
                    startActivity(intent)
                } catch (_: Exception) {
                    Toast.makeText(this, "برنامه‌ای برای باز کردنش پیدا نشد", Toast.LENGTH_SHORT).show()
                }
            }
            box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        params.bottomMargin = dp(12)
        list.addView(box, params)
    }

    private fun label(value: String, size: Float, color: Int): TextView {
        val view = TextView(this)
        view.text = value
        view.textSize = size
        view.setTextColor(ContextCompat.getColor(this, color))
        view.setTypeface(view.typeface, android.graphics.Typeface.BOLD)
        return view
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
