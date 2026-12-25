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
import com.bumptech.glide.Glide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.OffsetDateTime

/**
 * بخش اخبار (چهار دسته) و بخش خاموشی برق (استان به استان).
 * هر دو از جدول news_items خوانده می‌شوند که ربات سرور پر می‌کند.
 */
class NewsActivity : AppCompatActivity() {

    companion object {
        /** true یعنی صفحه‌ی خاموشی برق باز شود. */
        const val EXTRA_POWER = "extra_power"

        private val PROVINCES = arrayOf(
            "آذربایجان شرقی", "آذربایجان غربی", "اردبیل", "اصفهان", "البرز", "ایلام", "بوشهر",
            "تهران", "چهارمحال و بختیاری", "خراسان جنوبی", "خراسان رضوی", "خراسان شمالی",
            "خوزستان", "زنجان", "سمنان", "سیستان و بلوچستان", "فارس", "قزوین", "قم", "کردستان",
            "کرمان", "کرمانشاه", "کهگیلویه و بویراحمد", "گلستان", "گیلان", "لرستان",
            "مازندران", "مرکزی", "هرمزگان", "همدان", "یزد"
        )
    }

    private var powerMode = false
    private var province: String? = null
    private lateinit var provinceButton: TextView

    private data class NewsItem(
        val title: String,
        val summary: String,
        val source: String,
        val link: String,
        val publishedAt: Long,
        val imageUrl: String
    )

    private val categories = listOf(
        "car" to "ثبت نام جدید خودرو",
        "politics" to "سیاسی",
        "economy" to "اقتصادی",
        "sport" to "ورزشی"
    )

    private var selected = "car"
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
        powerMode = intent.getBooleanExtra(EXTRA_POWER, false)
        selected = if (powerMode) "power" else savedInstanceState?.getString("category") ?: "car"
        province = getSharedPreferences("news", Context.MODE_PRIVATE).getString("province", null)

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
            text = if (powerMode) "خاموشی برق" else "اخبار"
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
        if (powerMode) {
            addPowerControls(root)
        } else {
            root.addView(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(tabRow)
            })
        }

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
        if (powerMode && province == null) chooseProvince()
    }

    private fun addPowerControls(root: LinearLayout) {
        fun button(label: String, filled: Boolean, onClick: () -> Unit): TextView =
            TextView(this).apply {
                text = label
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setTextColor(if (filled) Color.WHITE else col(R.color.text_main))
                background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(if (filled) Color.parseColor("#4F2DB7") else col(R.color.surface))
                }
                setOnClickListener { onClick() }
                root.addView(this, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(12), dp(10), dp(12), 0) })
            }
        provinceButton = button(provinceLabel(), true) { chooseProvince() }
        // فایل‌ها و لینک‌هایی که مدیر از پنل برای خاموشی برق گذاشته
        button("فایل‌ها و لینک‌های کافی‌نت", false) {
            startActivity(Intent(this, CategoryListActivity::class.java).apply {
                putExtra(CategoryListActivity.EXTRA_TYPE, ContentType.POWER_OUTAGE.key)
                putExtra(CategoryListActivity.EXTRA_LABEL, getString(R.string.cat_power))
            })
        }
    }

    private fun provinceLabel(): String = province?.let { "استان: $it  ▾" } ?: "انتخاب استان  ▾"

    private fun chooseProvince() {
        AlertDialog.Builder(this)
            .setTitle("استان خود را انتخاب کنید")
            .setSingleChoiceItems(PROVINCES, PROVINCES.indexOf(province)) { dialog, which ->
                dialog.dismiss()
                province = PROVINCES[which]
                getSharedPreferences("news", Context.MODE_PRIVATE).edit().putString("province", province).apply()
                provinceButton.text = provinceLabel()
                items.clear()
                adapter.notifyDataSetChanged()
                load()
            }
            .show()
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
        val wantedProvince = if (powerMode) province else null
        if (powerMode && wantedProvince == null) {
            swipe.isRefreshing = false
            emptyText.text = "برای دیدن جدول خاموشی، استان را انتخاب کنید."
            emptyText.visibility = View.VISIBLE
            return
        }
        emptyText.visibility = View.GONE
        swipe.isRefreshing = true
        loadJob = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { fetch(applicationContext, category, wantedProvince) }
            swipe.isRefreshing = false
            if (result != null) {
                items.clear()
                items.addAll(result)
                adapter.notifyDataSetChanged()
            }
            emptyText.text = if (result == null) {
                "دریافت خبرها ممکن نشد. اینترنت را بررسی کنید و صفحه را به پایین بکشید."
            } else if (powerMode) {
                "برای این استان هنوز جدول تازه‌ای نرسیده است."
            } else {
                "هنوز خبر تازه‌ای نرسیده است."
            }
            emptyText.visibility = if (items.isEmpty() || result == null) View.VISIBLE else View.GONE
        }
    }

    /** null یعنی خطای شبکه یا سرور. */
    private fun fetch(context: Context, category: String, province: String?): List<NewsItem>? {
        var connection: HttpURLConnection? = null
        return try {
            val base = context.getString(R.string.supabase_url).trimEnd('/')
            val key = context.getString(R.string.supabase_anon_key)
            val filter = province?.let { "&province=eq." + URLEncoder.encode(it, "UTF-8").replace("+", "%20") } ?: ""
            val url = URL(
                "$base/rest/v1/news_items?select=title,summary,source,link,published_at,image_url" +
                    "&category=eq.$category$filter&order=published_at.desc&limit=100"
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
                        }.getOrDefault(0L),
                        imageUrl = if (row.isNull("image_url")) "" else row.getString("image_url")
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
        // پیام کانال‌ها همین‌جا کامل نشان داده می‌شود و آدرس کانال باز نمی‌شود
        if (item.link.contains("eitaa.com/") || item.link.contains("t.me/")) return
        startActivity(Intent(this, WebViewActivity::class.java).apply {
            putExtra(WebViewActivity.EXTRA_URL, item.link)
            putExtra(WebViewActivity.EXTRA_TITLE, item.source)
            putExtra(WebViewActivity.EXTRA_DESKTOP_MODE, false)
            putExtra(WebViewActivity.EXTRA_ALLOW_EXTERNAL_BROWSER, false)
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
            val image = ImageView(parent.context).apply {
                adjustViewBounds = true
                card.addView(this, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) })
            }
            val meta = line(12f, R.color.text_muted, false)
            return NewsHolder(card, title, summary, image, meta)
        }

        override fun onBindViewHolder(holder: NewsHolder, position: Int) {
            val item = items[position]
            holder.title.text = item.title
            holder.summary.text = item.summary
            holder.summary.visibility = if (item.summary.isBlank()) View.GONE else View.VISIBLE
            // در خاموشی برق متن کامل لازم است (ساعت و محله‌ها) و عکسِ جدول هم نشان داده می‌شود
            holder.summary.maxLines = if (powerMode) Int.MAX_VALUE else 3
            holder.title.visibility = if (powerMode && item.summary.startsWith(item.title)) View.GONE else View.VISIBLE
            if (powerMode && item.imageUrl.isNotBlank()) {
                holder.image.visibility = View.VISIBLE
                Glide.with(holder.image).load(item.imageUrl).into(holder.image)
                holder.image.setOnClickListener {
                    startActivity(Intent(this@NewsActivity, ImageViewerActivity::class.java).apply {
                        putExtra(ImageViewerActivity.EXTRA_URL, item.imageUrl)
                        putExtra(ImageViewerActivity.EXTRA_TITLE, item.source)
                    })
                }
            } else {
                Glide.with(holder.image).clear(holder.image)
                holder.image.visibility = View.GONE
                holder.image.setOnClickListener(null)
            }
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
        val image: ImageView,
        val meta: TextView
    ) : RecyclerView.ViewHolder(view)
}
