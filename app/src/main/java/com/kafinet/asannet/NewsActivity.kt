package com.kafinet.asannet

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.time.OffsetDateTime

/** بخش اخبار: پنج دسته که ربات سرور از خبرگزاری‌ها پر می‌کند (جدول news_items). */
class NewsActivity : AppCompatActivity() {

    private data class NewsItem(
        val title: String,
        val summary: String,
        val source: String,
        val link: String,
        val publishedAt: Long
    )

    private val categories = listOf(
        "politics" to "سیاسی",
        "economy" to "اقتصادی",
        "society" to "اجتماعی",
        "sport" to "ورزشی",
        "car" to "ثبت نام جدید خودرو"
    )

    private var selected = "politics"
    private var loadJob: Job? = null
    private val tabs = mutableMapOf<String, TextView>()
    private val items = mutableListOf<NewsItem>()
    private val adapter = NewsAdapter()

    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var emptyText: TextView

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun col(id: Int): Int = ContextCompat.getColor(this, id)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selected = savedInstanceState?.getString("category") ?: "politics"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(col(R.color.bg))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.header_gradient)
            setPadding(dp(16), dp(20), dp(16), dp(14))
        }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(34), dp(34)))
        header.addView(TextView(this).apply {
            text = "اخبار"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(12), 0, dp(12), 0)
        })
        root.addView(header)

        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(10), dp(8), dp(4))
        }
        categories.forEach { (key, label) ->
            val tab = TextView(this).apply {
                text = label
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(18), dp(9), dp(18), dp(9))
                setOnClickListener {
                    if (selected != key) {
                        selected = key
                        styleTabs()
                        items.clear()
                        adapter.notifyDataSetChanged()
                        load()
                    }
                }
            }
            tabs[key] = tab
            tabRow.addView(tab, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            })
        }
        root.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabRow)
        })

        emptyText = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(col(R.color.text_muted))
            setPadding(dp(24), dp(24), dp(24), dp(8))
            visibility = View.GONE
        }
        root.addView(emptyText)

        val list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@NewsActivity)
            adapter = this@NewsActivity.adapter
            clipToPadding = false
            setPadding(0, dp(4), 0, dp(16))
        }
        swipe = SwipeRefreshLayout(this).apply {
            addView(list)
            setOnRefreshListener { load() }
        }
        root.addView(swipe, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        styleTabs()
        load()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("category", selected)
    }

    private fun styleTabs() {
        tabs.forEach { (key, tab) ->
            val active = key == selected
            tab.background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(if (active) Color.parseColor("#4F2DB7") else col(R.color.surface))
            }
            tab.setTextColor(if (active) Color.WHITE else col(R.color.text_main))
        }
    }

    private fun load() {
        loadJob?.cancel()
        val category = selected
        emptyText.visibility = View.GONE
        swipe.isRefreshing = true
        loadJob = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { fetch(applicationContext, category) }
            swipe.isRefreshing = false
            if (result != null) {
                items.clear()
                items.addAll(result)
                adapter.notifyDataSetChanged()
            }
            emptyText.text = if (result == null) {
                "دریافت خبرها ممکن نشد. اینترنت را بررسی کنید و صفحه را به پایین بکشید."
            } else {
                "هنوز خبر تازه‌ای نرسیده است."
            }
            emptyText.visibility = if (items.isEmpty() || result == null) View.VISIBLE else View.GONE
        }
    }

    /** null یعنی خطای شبکه یا سرور. */
    private fun fetch(context: Context, category: String): List<NewsItem>? {
        var connection: HttpURLConnection? = null
        return try {
            val base = context.getString(R.string.supabase_url).trimEnd('/')
            val key = context.getString(R.string.supabase_anon_key)
            val url = URL(
                "$base/rest/v1/news_items?select=title,summary,source,link,published_at" +
                    "&category=eq.$category&order=published_at.desc&limit=100"
            )
            connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 12000
            connection.readTimeout = 12000
            connection.setRequestProperty("apikey", key)
            connection.setRequestProperty("Authorization", "Bearer $key")
            if (connection.responseCode !in 200..299) {
                null
            } else {
                val array = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
                (0 until array.length()).map { i ->
                    val row = array.getJSONObject(i)
                    NewsItem(
                        title = row.getString("title"),
                        summary = if (row.isNull("summary")) "" else row.getString("summary"),
                        source = row.getString("source"),
                        link = row.getString("link"),
                        publishedAt = runCatching {
                            OffsetDateTime.parse(row.getString("published_at")).toInstant().toEpochMilli()
                        }.getOrDefault(0L)
                    )
                }
            }
        } catch (e: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun timeAgo(millis: Long): String {
        if (millis <= 0L) return ""
        val minutes = ((System.currentTimeMillis() - millis) / 60000L).coerceAtLeast(0L)
        return when {
            minutes < 1 -> "همین حالا"
            minutes < 60 -> "$minutes دقیقه پیش"
            minutes < 24 * 60 -> "${minutes / 60} ساعت پیش"
            else -> "${minutes / (24 * 60)} روز پیش"
        }
    }

    private fun open(item: NewsItem) {
        // خبر ثبت‌نام خودرو: لینک بیرونی باز نمی‌شود؛ کاربر برای ثبت‌نام به کافی‌نت راهنمایی می‌شود
        if (selected == "car") {
            AlertDialog.Builder(this)
                .setTitle(item.title)
                .setMessage(
                    listOf(item.summary, "برای ثبت‌نام، مدارک خود را ارسال کنید یا به کافی‌نت آسان‌نت مراجعه کنید.")
                        .filter { it.isNotBlank() }
                        .joinToString("\n\n")
                )
                .setPositiveButton("ارسال مدارک") { _, _ ->
                    startActivity(Intent(this, SubmitDocumentsActivity::class.java))
                }
                .setNegativeButton("بستن", null)
                .show()
            return
        }
        startActivity(Intent(this, WebViewActivity::class.java).apply {
            putExtra(WebViewActivity.EXTRA_URL, item.link)
            putExtra(WebViewActivity.EXTRA_TITLE, item.source)
            putExtra(WebViewActivity.EXTRA_DESKTOP_MODE, false)
        })
    }

    private inner class NewsAdapter : RecyclerView.Adapter<NewsHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NewsHolder {
            val card = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(col(R.color.surface))
                }
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(12), dp(5), dp(12), dp(5)) }
            }
            fun line(size: Float, colorId: Int, bold: Boolean): TextView =
                TextView(parent.context).apply {
                    textSize = size
                    setTextColor(col(colorId))
                    if (bold) typeface = Typeface.DEFAULT_BOLD
                    textDirection = View.TEXT_DIRECTION_RTL
                    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                    card.addView(this, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(4) })
                }
            val title = line(16f, R.color.text_main, true)
            val summary = line(14f, R.color.text_muted, false).apply {
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
            }
            val meta = line(12f, R.color.text_muted, false)
            return NewsHolder(card, title, summary, meta)
        }

        override fun onBindViewHolder(holder: NewsHolder, position: Int) {
            val item = items[position]
            holder.title.text = item.title
            holder.summary.text = item.summary
            holder.summary.visibility = if (item.summary.isBlank()) View.GONE else View.VISIBLE
            holder.meta.text = listOf(item.source, timeAgo(item.publishedAt))
                .filter { it.isNotBlank() }
                .joinToString("  •  ")
            holder.itemView.setOnClickListener { open(item) }
        }

        override fun getItemCount(): Int = items.size
    }

    private class NewsHolder(
        view: View,
        val title: TextView,
        val summary: TextView,
        val meta: TextView
    ) : RecyclerView.ViewHolder(view)
}
