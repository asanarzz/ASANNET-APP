package com.kafinet.asannet

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.kafinet.asannet.databinding.ActivityDownloadsBinding

/** دانلودها در دو صفحه‌ی جدا: «صف دانلود» و «دانلود شده‌ها». */
class DownloadsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDownloadsBinding
    private lateinit var adapter: DownloadsAdapter
    private lateinit var queueTab: TextView
    private lateinit var finishedTab: TextView
    private var pageTitle: TextView? = null
    private var showFinished = false

    private val refreshHandler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            loadDownloads()
            refreshHandler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDownloadsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }

        // گزینه‌ی «فقط با وای‌فای» (روشن/خاموش)؛ موتور دانلود همین مقدار رو می‌خونه
        val prefs = getSharedPreferences("downloads", MODE_PRIVATE)
        val wifi = androidx.appcompat.widget.SwitchCompat(this)
        wifi.text = "دانلود فقط با وای‌فای"
        wifi.isChecked = prefs.getBoolean("wifi_only", false)
        // خاموش: سفید روی خاکستری | روشن: بنفش
        val purple = androidx.core.content.ContextCompat.getColor(this, R.color.primary)
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        wifi.thumbTintList = android.content.res.ColorStateList(states, intArrayOf(purple, 0xFFFFFFFF.toInt()))
        wifi.trackTintList = android.content.res.ColorStateList(states, intArrayOf((purple and 0x00FFFFFF) or 0x66000000, 0xFFB9BCC8.toInt()))
        wifi.setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean("wifi_only", checked).apply() }
        wifi.setPadding(dp(16), dp(10), dp(16), dp(10))
        wifi.layoutDirection = View.LAYOUT_DIRECTION_RTL
        binding.root.addView(wifi, 1, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val header = binding.btnBack.parent as ViewGroup
        pageTitle = (0 until header.childCount).map { header.getChildAt(it) }
            .filterIsInstance<TextView>().firstOrNull { it.id != R.id.btn_back }

        adapter = DownloadsAdapter(
            onClick = { record, _ -> AppDownloadManager.openDownload(this, record.downloadId) },
            onToggle = { record, status ->
                if (!record.isApp) return@DownloadsAdapter
                if (status.state == DownloadState.RUNNING) {
                    AppDownloadService.pause(this, record.downloadId)
                } else if (DownloadHelper.ensureStoragePermission(this)) {
                    AppDownloadService.start(this, record.downloadId)
                }
            },
            onRemove = { record -> confirmRemove(record) }
        )
        binding.recyclerDownloads.layoutManager = LinearLayoutManager(this)
        binding.recyclerDownloads.adapter = adapter

        // نوار پایین برای جابه‌جایی بین دو صفحه
        val bar = LinearLayout(this)
        bar.layoutDirection = View.LAYOUT_DIRECTION_LTR
        bar.setBackgroundColor(0xFFF0F0F6.toInt())
        bar.setPadding(dp(8), dp(8), dp(8), dp(8))
        queueTab = tab(bar) { showFinished = false }
        finishedTab = tab(bar) { showFinished = true }
        binding.root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        loadDownloads()
    }

    override fun onResume() {
        super.onResume()
        refreshHandler.postDelayed(refreshRunnable, 1000)
    }

    override fun onPause() {
        super.onPause()
        refreshHandler.removeCallbacks(refreshRunnable)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun tab(bar: LinearLayout, select: () -> Unit): TextView {
        val view = TextView(this)
        view.gravity = Gravity.CENTER
        view.textSize = 14f
        view.setOnClickListener {
            select()
            loadDownloads()
            binding.recyclerDownloads.scrollToPosition(0)
        }
        val params = LinearLayout.LayoutParams(0, dp(46), 1f)
        params.setMargins(dp(6), 0, dp(6), 0)
        bar.addView(view, params)
        return view
    }

    private fun style(view: TextView, value: String, selected: Boolean) {
        val blue = 0xFF465D91.toInt()
        view.text = value
        view.setTextColor(if (selected) 0xFFFFFFFF.toInt() else blue)
        view.background = GradientDrawable().apply {
            cornerRadius = dp(23).toFloat()
            setColor(if (selected) blue else 0x00000000)
        }
    }

    private fun confirmRemove(record: DownloadRecord) {
        AlertDialog.Builder(this)
            .setTitle(record.title)
            .setMessage("از لیست دانلودها حذف بشه؟")
            .setPositiveButton("حذف") { _, _ ->
                val state = AppDownloadManager.queryStatus(this, record.downloadId).state
                // فایل ناقص هم پاک می‌شه؛ فایلِ کامل‌شده می‌مونه
                if (state != DownloadState.SUCCESSFUL && state != DownloadState.UNKNOWN) {
                    AppDownloadManager.cancelDownload(this, record.downloadId)
                }
                AppDownloadManager.removeRecord(this, record.downloadId)
                loadDownloads()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun loadDownloads() {
        val all = AppDownloadManager.getAllRecords(this)
            .map { it to AppDownloadManager.queryStatus(this, it.downloadId) }
        val (finished, queue) = all.partition {
            it.second.state == DownloadState.SUCCESSFUL || it.second.state == DownloadState.UNKNOWN
        }
        val shown = (if (showFinished) finished else queue).sortedByDescending { it.first.timestamp }
        adapter.updateItems(shown)
        pageTitle?.text = if (showFinished) "دانلود شده‌ها" else "صف دانلود"
        style(queueTab, "▶  صف دانلود (${queue.size})", !showFinished)
        style(finishedTab, "✓  دانلود شده‌ها (${finished.size})", showFinished)
        binding.layoutEmpty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
    }
}
