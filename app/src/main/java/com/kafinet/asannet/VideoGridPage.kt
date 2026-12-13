package com.kafinet.asannet

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import java.util.Calendar

private const val PAGE_SIZE = 30
private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/** جدیدترین اول؛ پین‌شده‌ها بالاتر. موارد بدون تاریخ: هرچه آخرتر در فایل، جدیدتر. */
fun List<ContentItem>.newestFirst(): List<ContentItem> = asReversed().sortedWith(
    compareByDescending<ContentItem> { it.pinned }.thenByDescending { maxOf(it.addedAt, it.episodeAt) }
)

private data class TitleInfo(val name: String, val year: String?, val imdb: String?)

private fun normalize(text: String): String = buildString {
    for (c in text) when (c) {
        in '۰'..'۹' -> append('0' + (c - '۰'))
        in '٠'..'٩' -> append('0' + (c - '٠'))
        '٫' -> append('.')
        '\u200e', '\u200f', in '\u202a'..'\u202e', in '\u2066'..'\u2069' -> {}
        else -> append(c)
    }
}.trim()

// «First Man 2018 7.1» -> اسم، سال، امتیاز
private val TITLE_PATTERN = Regex(
    "^(.+?)[\\s\\-–|(]+((?:19|20)\\d\\d|1[34]\\d\\d)\\)?(?:[\\s\\-–|]+(10|\\d(?:\\.\\d)?)(?:\\s*[/⁄]\\s*10)?)?$"
)

private fun parseTitle(title: String): TitleInfo {
    val clean = normalize(title)
    val plain = TitleInfo(title, null, null)
    val match = TITLE_PATTERN.find(clean) ?: return plain
    val (name, year, imdb) = match.destructured
    val number = year.toInt()
    if (number > Calendar.getInstance().get(Calendar.YEAR) + 1) return plain
    return TitleInfo(name, year, imdb.ifBlank { null })
}

/** مثل «قسمت 7 فصل 1»؛ اگر در لینک‌ها نبود، خط اول توضیحات. */
private fun shortDetail(item: ContentItem): String {
    val labels = item.links.map { normalize(it.label) }
    val seasons = item.links.indices.map { i ->
        item.links[i].season.takeIf { it > 0 }
            ?: Regex("فصل\\s*(\\d+)").find(labels[i])?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }
    val season = seasons.maxOrNull() ?: 0
    val episode = labels.indices.filter { seasons[it] == season }
        .mapNotNull { Regex("قسمت\\s*(\\d+)").find(labels[it])?.groupValues?.get(1)?.toIntOrNull() }
        .maxOrNull()
    val parts = listOfNotNull(episode?.let { "قسمت $it" }, season.takeIf { it > 0 }?.let { "فصل $it" })
    return if (parts.isNotEmpty()) parts.joinToString(" ") else item.description.trim().substringBefore('\n')
}

/** صفحه‌ی «مشاهده همه»: شبکه‌ی سه‌تایی، ۳۰ مورد در هر صفحه، با شماره‌ی صفحه. */
class VideoGridPage(
    private val recycler: RecyclerView,
    private val label: String,
    private val onClick: (ContentItem) -> Unit
) {
    private val context = recycler.context
    private var source: List<ContentItem> = emptyList()
    private var pageItems: List<ContentItem> = emptyList()
    private var page = 1
    private var pageCount = 1
    private var sort = 0
    private var lastQuery = ""

    private class Box(val box: LinearLayout) : RecyclerView.ViewHolder(box)

    private class Poster(
        root: View, val image: ImageView, val info: TextView, val badges: LinearLayout,
        val title: TextView, val detail: TextView
    ) : RecyclerView.ViewHolder(root)

    private val adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount(): Int =
            if (pageItems.isEmpty()) 0 else pageItems.size + if (pageCount > 1) 2 else 1

        override fun getItemViewType(position: Int): Int = when {
            position == 0 -> 0
            position <= pageItems.size -> 1
            else -> 2
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            if (viewType == 1) return createPoster()
            val box = LinearLayout(context)
            box.orientation = LinearLayout.VERTICAL
            box.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
            return Box(box)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder is Poster) bindPoster(holder, pageItems[position - 1])
            else if (holder is Box) {
                holder.box.removeAllViews()
                if (position == 0) fillHeader(holder.box) else fillPager(holder.box)
            }
        }
    }

    init {
        val manager = GridLayoutManager(context, 3)
        manager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int =
                if (adapter.getItemViewType(position) == 1) 1 else 3
        }
        recycler.layoutDirection = View.LAYOUT_DIRECTION_RTL
        recycler.setPadding(dp(6), dp(4), dp(6), dp(16))
        recycler.layoutManager = manager
        recycler.adapter = adapter
    }

    fun show(items: List<ContentItem>, query: String) {
        if (query != lastQuery) {
            page = 1
            lastQuery = query
        }
        source = items
        render()
    }

    private fun render() {
        val sorted = when (sort) {
            1 -> source.sortedByDescending {
                parseTitle(it.title).imdb?.toDoubleOrNull() ?: RatingStore.get(it.id)?.average ?: 0.0
            }
            2 -> source.sortedBy { parseTitle(it.title).name.lowercase() }
            else -> source
        }
        pageCount = maxOf(1, (sorted.size + PAGE_SIZE - 1) / PAGE_SIZE)
        page = page.coerceIn(1, pageCount)
        pageItems = sorted.drop((page - 1) * PAGE_SIZE).take(PAGE_SIZE)
        adapter.notifyDataSetChanged()
    }

    private fun goTo(newPage: Int, newSort: Int = sort) {
        page = newPage
        sort = newSort
        render()
        recycler.scrollToPosition(0)
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    private fun color(id: Int) = ContextCompat.getColor(context, id)

    private fun rounded(fill: Int, radius: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
    }

    private fun text(size: Float, colorId: Int) = TextView(context).apply {
        textSize = size
        setTextColor(color(colorId))
        gravity = Gravity.CENTER
    }

    private fun pill(value: String, selected: Boolean, onTap: (() -> Unit)?) =
        text(13f, if (selected) R.color.white else R.color.text_main).apply {
            text = forceEnglishDigits(value)
            background = rounded(color(if (selected) R.color.primary else R.color.white), 12)
            if (onTap != null) setOnClickListener { onTap() }
        }

    private fun fillHeader(box: LinearLayout) {
        val heading = text(20f, R.color.text_main)
        heading.text = forceEnglishDigits("$label - صفحه $page")
        heading.setTypeface(heading.typeface, android.graphics.Typeface.BOLD)
        heading.gravity = Gravity.START
        heading.setPadding(dp(8), dp(12), dp(8), dp(10))
        box.addView(heading, LinearLayout.LayoutParams(MATCH, WRAP))

        val row = LinearLayout(context)
        listOf("جدیدترین", "بیشترین امتیاز", "الفبا").forEachIndexed { index, name ->
            val params = LinearLayout.LayoutParams(0, dp(36), 1f)
            params.setMargins(dp(4), 0, dp(4), dp(6))
            row.addView(pill(name, index == sort) { goTo(1, index) }, params)
        }
        box.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    // مثل: 1 … 64 65 66 … 82 (شماره‌ی 1 سمت راست)
    private fun fillPager(box: LinearLayout) {
        val row = LinearLayout(context)
        val shown = if (pageCount <= 7) (1..pageCount).toList()
        else listOf(1, page - 1, page, page + 1, pageCount).filter { it in 1..pageCount }.distinct().sorted()

        fun cell(value: String, selected: Boolean, onTap: (() -> Unit)?) {
            val params = LinearLayout.LayoutParams(0, dp(44), 1f)
            params.setMargins(dp(3), dp(14), dp(3), dp(8))
            row.addView(pill(value, selected, onTap), params)
        }

        var previous = 0
        for (number in shown) {
            if (number - previous > 1) cell("…", false, null)
            cell(number.toString(), number == page) { goTo(number) }
            previous = number
        }
        box.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    private fun createPoster(): Poster {
        val width = (context.resources.displayMetrics.widthPixels - dp(12)) / 3 - dp(12)

        val root = LinearLayout(context)
        root.orientation = LinearLayout.VERTICAL
        root.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
        root.setPadding(dp(6), dp(6), dp(6), dp(8))

        val frame = FrameLayout(context)
        frame.background = rounded(color(R.color.white), 12)
        frame.clipToOutline = true

        val image = ImageView(context)
        frame.addView(image, FrameLayout.LayoutParams(MATCH, MATCH))

        val info = text(10f, R.color.white)
        info.textDirection = View.TEXT_DIRECTION_LTR
        info.setPadding(dp(4), dp(18), dp(4), dp(6))
        info.background = GradientDrawable(
            GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xE6000000.toInt(), 0)
        )
        frame.addView(info, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))

        val badges = LinearLayout(context)
        badges.orientation = LinearLayout.VERTICAL
        val badgeParams = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.RIGHT)
        badgeParams.setMargins(dp(6), dp(6), dp(6), dp(6))
        frame.addView(badges, badgeParams)

        root.addView(frame, LinearLayout.LayoutParams(MATCH, width * 3 / 2))

        val title = text(13f, R.color.text_main)
        title.setTypeface(title.typeface, android.graphics.Typeface.BOLD)
        title.maxLines = 2
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        root.addView(title, LinearLayout.LayoutParams(MATCH, WRAP))

        val detail = text(11f, R.color.text_muted)
        detail.maxLines = 1
        detail.ellipsize = android.text.TextUtils.TruncateAt.END
        root.addView(detail, LinearLayout.LayoutParams(MATCH, WRAP))

        return Poster(root, image, info, badges, title, detail)
    }

    private fun bindPoster(holder: Poster, item: ContentItem) {
        val parsed = parseTitle(item.title)
        val name = if (item.locked) "🔒 " + parsed.name else parsed.name
        holder.title.text = forceEnglishDigits(name)
        holder.detail.text = forceEnglishDigits(shortDetail(item))

        val rating = parsed.imdb?.let { "IMDb $it/10" }
            ?: RatingStore.get(item.id)?.let { "★ ${it.averageText()}" }
        val info = listOfNotNull(rating, parsed.year).joinToString("   ")
        holder.info.text = forceEnglishDigits(info)
        holder.info.visibility = if (info.isEmpty()) View.GONE else View.VISIBLE

        val all = item.title + " " + item.description + " " + item.links.joinToString(" ") { it.label }
        holder.badges.removeAllViews()
        listOf("دوبله" to "🎙", "زیرنویس" to "CC").filter { all.contains(it.first) }.forEach { (_, icon) ->
            val badge = text(10f, R.color.white)
            badge.text = icon
            badge.background = rounded(color(R.color.primary), 13)
            val params = LinearLayout.LayoutParams(dp(26), dp(26))
            params.bottomMargin = dp(4)
            holder.badges.addView(badge, params)
        }

        Glide.with(holder.image)
            .load(item.images.firstOrNull() ?: item.url)
            .centerCrop()
            .placeholder(R.drawable.ic_video)
            .into(holder.image)

        holder.itemView.setOnClickListener { onClick(item) }
    }
}
