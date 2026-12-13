package com.kafinet.asannet

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.kafinet.asannet.databinding.ActivityCategoryListBinding
import kotlinx.coroutines.launch

class CategoryListActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_TYPE = "extra_type"
        const val EXTRA_LABEL = "extra_label"
        // صفحه‌ی «مشاهده همه»: کدام ردیف فیلم/سریال
        private const val EXTRA_GRID = "extra_grid"
        private const val ROW_LIMIT = 20
        // بخش‌هایی که جدیدترین آپلودشان اول میاد (رادیو و تلویزیون عمداً نیستند)
        private val NEWEST_FIRST_TYPES = setOf(ContentType.MUSIC, ContentType.FILE, ContentType.SOFTWARE)
        private const val SECTION_MISC = "__misc__"
        // فیلم/سریال/قسمتی که تو این تعداد روز اخیر اضافه شده، تو بنر «جدیدها» میاد
        private const val NEW_ARRIVAL_DAYS = 10L
        private const val MAX_NEW_ARRIVALS = 10
        private const val ARRIVALS_SCROLL_MS = 4000L
    }

    private lateinit var binding: ActivityCategoryListBinding
    private var gridKey: String? = null
    private var grid: VideoGridPage? = null
    private val seeAllButtons = mutableMapOf<String, TextView>()
    private lateinit var adapter: ContentAdapter
    private lateinit var sectionAdapter: SectionFolderAdapter
    // پوشه‌ی داخل پوشه: بالا زیرپوشه‌ها، زیرشان آیتم‌هایی که مستقیم داخل همین پوشه‌اند
    private val levelAdapter by lazy { ConcatAdapter(sectionAdapter, adapter) }
    private lateinit var moviesAdapter: PosterCarouselAdapter
    private lateinit var seriesAdapter: PosterCarouselAdapter
    private lateinit var moviesIrAdapter: PosterCarouselAdapter
    private lateinit var seriesIrAdapter: PosterCarouselAdapter
    private lateinit var newArrivalsAdapter: NewArrivalsAdapter
    private val arrivalsSnapHelper = PagerSnapHelper()
    private val arrivalsHandler = Handler(Looper.getMainLooper())
    private var arrivalsIndex = 0
    private val arrivalsRunnable = object : Runnable {
        override fun run() {
            val count = newArrivalsAdapter.itemCount
            if (count > 1) {
                arrivalsIndex = (arrivalsIndex + 1) % count
                binding.recyclerNewArrivals.smoothScrollToPosition(arrivalsIndex)
            }
            arrivalsHandler.postDelayed(this, ARRIVALS_SCROLL_MS)
        }
    }

    private var allItems: List<ContentItem> = emptyList()
    private var typeFilter: ContentType? = null
    private var currentQuery: String = ""
    private var categoryLabel: String = ""

    // آیتم‌هایی که همین الان تو لیست نمایش داده می‌شن (برای ساختن صف پخش موزیک)
    private var displayedItems: List<ContentItem> = emptyList()

    // دسته‌ی «فیلم» به‌جای لیست معمولی، با دو ردیف افقی (فیلم/سریال) نمایش داده می‌شه
    private var isVideoGalleryMode: Boolean = false

    // اگه این دسته حداقل یک آیتم با «بخش» مشخص داشته باشه، حالت پوشه‌ای فعال می‌شه
    private var hasSections: Boolean = false
    // مسیر پوشه‌ای که الان توش هستیم (مثل «آزمون‌ها/غربالگری»)؛ null یعنی سطح اول (یا حالت تخت قدیمی)
    private var currentSection: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCategoryListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val typeKey = intent.getStringExtra(EXTRA_TYPE)
        typeFilter = if (typeKey != null) ContentType.fromKey(typeKey) else null
        gridKey = intent.getStringExtra(EXTRA_GRID)
        isVideoGalleryMode = typeFilter == ContentType.VIDEO && gridKey == null
        categoryLabel = intent.getStringExtra(EXTRA_LABEL).orEmpty()
        binding.txtTitle.text = categoryLabel
        lifecycleScope.launch { SupabaseClient.logVisit(this@CategoryListActivity, categoryLabel) }

        binding.btnBack.setOnClickListener { handleBackPress() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { handleBackPress() }
        })

        adapter = ContentAdapter(emptyList()) { item -> openItem(item) }
        sectionAdapter = SectionFolderAdapter(emptyList()) { folder -> openSection(folder) }
        moviesAdapter = PosterCarouselAdapter(emptyList()) { item -> openVideoDetail(item) }
        seriesAdapter = PosterCarouselAdapter(emptyList()) { item -> openVideoDetail(item) }
        moviesIrAdapter = PosterCarouselAdapter(emptyList()) { item -> openVideoDetail(item) }
        seriesIrAdapter = PosterCarouselAdapter(emptyList()) { item -> openVideoDetail(item) }
        newArrivalsAdapter = NewArrivalsAdapter(emptyList()) { item -> openVideoDetail(item) }

        binding.recyclerContent.layoutManager = LinearLayoutManager(this)
        binding.recyclerContent.adapter = adapter
        if (gridKey != null) {
            grid = VideoGridPage(binding.recyclerContent, categoryLabel) { item -> openVideoDetail(item) }
        }

        if (isVideoGalleryMode) {
            binding.layoutListMode.visibility = android.view.View.GONE
            binding.scrollVideoGallery.visibility = android.view.View.VISIBLE
            addSeeAllButton(binding.sectionMovies, binding.txtMoviesHeader, "movies")
            addSeeAllButton(binding.sectionSeries, binding.txtSeriesHeader, "series")
            addSeeAllButton(binding.sectionMoviesIr, binding.txtMoviesIrHeader, "movies_ir")
            addSeeAllButton(binding.sectionSeriesIr, binding.txtSeriesIrHeader, "series_ir")
            binding.recyclerMovies.layoutManager =
                LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
            binding.recyclerMovies.adapter = moviesAdapter
            binding.recyclerSeries.layoutManager =
                LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
            binding.recyclerSeries.adapter = seriesAdapter
            binding.recyclerMoviesIr.layoutManager =
                LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
            binding.recyclerMoviesIr.adapter = moviesIrAdapter
            binding.recyclerSeriesIr.layoutManager =
                LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
            binding.recyclerSeriesIr.adapter = seriesIrAdapter

            binding.recyclerNewArrivals.layoutManager =
                LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
            binding.recyclerNewArrivals.adapter = newArrivalsAdapter
            arrivalsSnapHelper.attachToRecyclerView(binding.recyclerNewArrivals)
            binding.recyclerNewArrivals.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        val lm = recyclerView.layoutManager as? LinearLayoutManager ?: return
                        val snapView = arrivalsSnapHelper.findSnapView(lm) ?: return
                        arrivalsIndex = lm.getPosition(snapView)
                    }
                }
            })
        }

        binding.swipeRefresh.setOnRefreshListener { loadContent() }

        binding.editSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                currentQuery = s?.toString().orEmpty()
                applyFilters()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        loadContent()
    }

    private fun handleBackPress() {
        if (isVideoGalleryMode) {
            finish()
        } else if (hasSections && currentSection != null) {
            // یک سطح بالا (برای پوشه‌ی سطح اول یا «سایر» می‌شود صفحه‌ی اصلی دسته)
            val current = currentSection!!
            val parent = if (current == SECTION_MISC) null else FolderPath.parent(current)
            currentSection = parent
            binding.txtTitle.text = if (parent == null) categoryLabel else FolderPath.leaf(parent)
            binding.editSearch.text?.clear()
            applyFilters()
        } else {
            finish()
        }
    }

    private fun loadContent() {
        lifecycleScope.launch {
            val result = ContentRepository.load(this@CategoryListActivity)
            allItems = result.items
            // اطمینان از این‌که محتوای قدیمیِ از قبل موجود، یهو «جدید» حساب نشه
            // (فقط لازمه یه بار تو کل عمر نصب انجام بشه؛ اگه قبلاً تو صفحه‌ی اصلی
            // انجام شده باشه، اینجا کاری نمی‌کنه)
            SeenStore.ensureBaseline(this@CategoryListActivity, result.items.map { it.id })
            if (isVideoGalleryMode) RatingStore.refresh(this@CategoryListActivity)
            applyFilters()
            binding.swipeRefresh.isRefreshing = false
            if (result.error) {
                Toast.makeText(this@CategoryListActivity, R.string.error_loading, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun applyFilters() {
        if (isVideoGalleryMode) {
            applyVideoFilters()
            return
        }
        gridKey?.let { showGrid(it); return }

        var typeFiltered = allItems
        typeFilter?.let { type -> typeFiltered = typeFiltered.filter { it.type == type } }
        if (typeFilter in NEWEST_FIRST_TYPES) typeFiltered = typeFiltered.newestFirst()

        hasSections = typeFiltered.any { !it.section.isNullOrBlank() }

        if (hasSections) {
            showFolderLevel(typeFiltered)
        } else {
            showItemList(typeFiltered)
        }
    }

    /** دسته‌ی «فیلم» رو به دو ردیف افقی فیلم و سریال تقسیم می‌کنه (بر اساس فیلد «بخش»؛
     *  section == "سریال" میره تو ردیف سریال، بقیه (فیلم یا خالی) میرن تو ردیف فیلم)،
     *  و جستجو رو رو عنوان/توضیحات هر دو ردیف همزمان اعمال می‌کنه. */
    private fun applyVideoFilters() {
        var videos = allItems.filter { it.type == ContentType.VIDEO }.newestFirst()
        if (currentQuery.isNotBlank()) videos = videos.filter { matchesQuery(it) }

        val series = videoGroup(videos, "series")
        val seriesIr = videoGroup(videos, "series_ir")
        val moviesIr = videoGroup(videos, "movies_ir")
        val movies = videoGroup(videos, "movies")

        // موقع جستجو همه‌ی نتیجه‌ها؛ وگرنه فقط ۲۰ تای آخر
        val limit = if (currentQuery.isBlank()) ROW_LIMIT else Int.MAX_VALUE
        moviesAdapter.updateItems(movies.take(limit))
        seriesAdapter.updateItems(series.take(limit))
        moviesIrAdapter.updateItems(moviesIr.take(limit))
        seriesIrAdapter.updateItems(seriesIr.take(limit))

        mapOf("movies" to movies, "series" to series, "movies_ir" to moviesIr, "series_ir" to seriesIr)
            .forEach { (key, list) ->
                seeAllButtons[key]?.text = forceEnglishDigits("مشاهده همه (${list.size})")
            }

        binding.sectionMovies.visibility = if (movies.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        binding.sectionSeries.visibility = if (series.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        binding.sectionMoviesIr.visibility = if (moviesIr.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        binding.sectionSeriesIr.visibility = if (seriesIr.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        binding.layoutVideoEmpty.visibility = if (videos.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE

        updateNewArrivals()
    }

    private fun matchesQuery(item: ContentItem): Boolean {
        val q = currentQuery.trim()
        return item.title.contains(q, ignoreCase = true) || item.description.contains(q, ignoreCase = true)
    }

    private fun videoGroup(items: List<ContentItem>, key: String): List<ContentItem> = items.filter {
        val s = it.section?.trim()
        when (key) {
            "series" -> s == "سریال"
            "series_ir" -> s == "سریال ایرانی"
            "movies_ir" -> s == "فیلم ایرانی"
            else -> s != "سریال" && s != "سریال ایرانی" && s != "فیلم ایرانی"
        }
    }

    private fun showGrid(key: String) {
        var items = videoGroup(allItems.filter { it.type == ContentType.VIDEO }, key).newestFirst()
        if (currentQuery.isNotBlank()) items = items.filter { matchesQuery(it) }
        grid?.show(items, currentQuery.trim())
        binding.layoutEmpty.visibility = if (items.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
    }

    /** عنوان ردیف (سمت راست) + دکمه‌ی «مشاهده همه» (سمت چپ)؛ ردیف هم از راست شروع می‌شه. */
    private fun addSeeAllButton(section: LinearLayout, header: TextView, key: String) {
        val side = (16 * resources.displayMetrics.density).toInt()
        section.layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        section.removeView(header)
        val row = LinearLayout(this)
        row.gravity = android.view.Gravity.CENTER_VERTICAL
        val headerParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        headerParams.marginStart = side
        row.addView(header, headerParams)

        val button = TextView(this)
        button.textSize = 14f
        button.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.primary))
        button.setPadding(side, side / 3, side, side / 3)
        button.setOnClickListener {
            val next = Intent(this, CategoryListActivity::class.java)
            next.putExtra(EXTRA_TYPE, ContentType.VIDEO.key)
            next.putExtra(EXTRA_LABEL, header.text.toString())
            next.putExtra(EXTRA_GRID, key)
            startActivity(next)
        }
        row.addView(button)
        section.addView(row, 0)
        seeAllButtons[key] = button
    }

    /** بنر «جدیدها» رو می‌سازه؛ وقتی کاربر داره جستجو می‌کنه یا چیزی تازه نیست، مخفی می‌شه. */
    private fun updateNewArrivals() {
        val arrivals = if (currentQuery.isBlank()) buildNewArrivals(allItems) else emptyList()
        newArrivalsAdapter.updateItems(arrivals)
        binding.recyclerNewArrivals.visibility =
            if (arrivals.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        arrivalsIndex = 0
        if (arrivals.isNotEmpty()) binding.recyclerNewArrivals.scrollToPosition(0)
    }

    private fun buildNewArrivals(items: List<ContentItem>): List<NewArrival> {
        val now = System.currentTimeMillis()
        val windowMs = NEW_ARRIVAL_DAYS * 24L * 60L * 60L * 1000L
        return items
            .filter { it.type == ContentType.VIDEO }
            .mapNotNull { item ->
                val ts = maxOf(item.addedAt, item.episodeAt)
                if (ts <= 0L || now - ts > windowMs) return@mapNotNull null
                val section = item.section?.trim()
                val isSeries = section == "سریال" || section == "سریال ایرانی"
                val kind = when {
                    item.episodeAt > item.addedAt -> ArrivalKind.NEW_EPISODE
                    isSeries -> ArrivalKind.NEW_SERIES
                    else -> ArrivalKind.NEW_MOVIE
                }
                NewArrival(item, kind, ts)
            }
            .sortedByDescending { it.timestamp }
            .take(MAX_NEW_ARRIVALS)
    }

    override fun onResume() {
        super.onResume()
        if (isVideoGalleryMode) {
            arrivalsHandler.removeCallbacks(arrivalsRunnable)
            arrivalsHandler.postDelayed(arrivalsRunnable, ARRIVALS_SCROLL_MS)
            // امتیازها ممکنه بعد از برگشت از صفحه‌ی فیلم عوض شده باشن
            lifecycleScope.launch {
                if (RatingStore.refresh(this@CategoryListActivity)) applyVideoFilters()
            }
        } else if (allItems.isNotEmpty()) {
            // بعد از برگشت از دیدن یه آیتم، دایره‌های «جدید» (پوشه‌ها و خودِ آیتم‌ها) رو دوباره حساب کن
            applyFilters()
        }
    }

    override fun onPause() {
        super.onPause()
        arrivalsHandler.removeCallbacks(arrivalsRunnable)
    }

    /** یک سطح از درخت پوشه‌ها را نشان می‌دهد: زیرپوشه‌های مستقیم + آیتم‌های مستقیمِ همین پوشه. */
    private fun showFolderLevel(items: List<ContentItem>) {
        val path = currentSection

        // پوشه‌ی «سایر» فقط آیتم‌های بدون پوشه را نشان می‌دهد
        if (path == SECTION_MISC) {
            showItemList(items.filter { it.section.isNullOrBlank() })
            return
        }

        binding.recyclerContent.adapter = levelAdapter
        binding.recyclerContent.layoutManager = LinearLayoutManager(this)

        val grouped = LinkedHashMap<String, MutableList<ContentItem>>()
        val direct = mutableListOf<ContentItem>()
        for (item in items) {
            val sec = item.section
            if (sec.isNullOrBlank()) {
                // آیتم بدون پوشه فقط در سطح اول و زیر «سایر» می‌آید
                if (path == null) grouped.getOrPut(SECTION_MISC) { mutableListOf() }.add(item)
                continue
            }
            if (path == null) {
                grouped.getOrPut(FolderPath.first(sec)) { mutableListOf() }.add(item)
            } else if (sec == path) {
                direct.add(item)
            } else if (FolderPath.isUnder(sec, path)) {
                val rest = sec.substring(path.length + 1)
                val child = path + FolderPath.SEP + FolderPath.first(rest)
                grouped.getOrPut(child) { mutableListOf() }.add(item)
            }
        }

        // «سایر» همیشه آخرین پوشه نشون داده می‌شه؛ قبل از اون، پوشه‌هایی که از پنل
        // مدیریت پین شدن (حداقل یکی از آیتم‌های زیرمجموعه‌شون pinned=true باشه) اول میان
        val nonMisc = grouped.keys.filter { it != SECTION_MISC }
        val pinnedKeys = nonMisc.filter { key -> grouped[key].orEmpty().any { it.pinned } }
        val unpinnedKeys = nonMisc.filter { key -> grouped[key].orEmpty().none { it.pinned } }
        val orderedKeys = pinnedKeys + unpinnedKeys + grouped.keys.filter { it == SECTION_MISC }

        var folders = orderedKeys.map { key ->
            val displayName = if (key == SECTION_MISC) getString(R.string.section_misc) else FolderPath.leaf(key)
            val members = grouped[key].orEmpty()
            val lockedFolder = members.isNotEmpty() && members.all { it.locked && it.lockGroup != null }
            val hasNew = SeenStore.hasUnseen(this, members.map { it.id })
            SectionFolder(key, displayName, members.size, lockedFolder, members.firstOrNull(), hasNew)
        }

        var directItems: List<ContentItem> = direct
        if (currentQuery.isNotBlank()) {
            val q = currentQuery.trim()
            folders = folders.filter { it.displayName.contains(q, ignoreCase = true) }
            directItems = directItems.filter {
                it.title.contains(q, ignoreCase = true) || it.description.contains(q, ignoreCase = true)
            }
        }
        directItems = directItems.sortedByDescending { it.pinned }

        displayedItems = directItems
        sectionAdapter.updateFolders(folders)
        val directNewIds = directItems.filter { !SeenStore.isItemSeen(this, it.id) }.map { it.id }.toSet()
        adapter.updateItems(directItems, directNewIds)
        binding.layoutEmpty.visibility =
            if (folders.isEmpty() && directItems.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
    }

    private fun openSection(folder: SectionFolder) {
        val probe = folder.probe
        if (folder.locked && probe != null) {
            // پوشه‌ی قفل‌شده: اول توکن (یا دسترسی قبلی) چک می‌شود
            LockManager.withAccess(this, probe) { enterSection(folder) }
        } else {
            enterSection(folder)
        }
    }

    private fun enterSection(folder: SectionFolder) {
        currentSection = folder.name
        binding.txtTitle.text = folder.displayName
        binding.editSearch.text?.clear()
        applyFilters()
    }

    private fun showItemList(items: List<ContentItem>) {
        binding.recyclerContent.adapter = adapter
        binding.recyclerContent.layoutManager = LinearLayoutManager(this)

        var filtered = items
        if (currentQuery.isNotBlank()) {
            val q = currentQuery.trim()
            filtered = filtered.filter {
                it.title.contains(q, ignoreCase = true) || it.description.contains(q, ignoreCase = true)
            }
        }
        // موارد پین‌شده از پنل مدیریت بالای لیست می‌آیند (ترتیب نسبی بقیه دست‌نخورده می‌ماند)
        filtered = filtered.sortedByDescending { it.pinned }
        displayedItems = filtered
        val newIds = filtered.filter { !SeenStore.isItemSeen(this, it.id) }.map { it.id }.toSet()
        adapter.updateItems(filtered, newIds)
        binding.layoutEmpty.visibility = if (filtered.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
    }

    /** با تپ روی پوستر فیلم/سریال، صفحه‌ی جزئیات (پوستر بزرگ + توضیحات + دکمه‌ی
     *  دانلود فیلم) باز می‌شه — به‌جای پخش مستقیم. */
    private fun openVideoDetail(item: ContentItem) {
        SeenStore.markItemSeen(this, item.id)
        LockManager.withAccess(this, item) { openVideoDetailUnlocked(it) }
    }

    private fun openVideoDetailUnlocked(item: ContentItem) {
        val posterUrl = item.images.firstOrNull().orEmpty()
        val intent = Intent(this, VideoDetailActivity::class.java)
        intent.putExtra(VideoDetailActivity.EXTRA_ITEM_ID, item.id)
        intent.putExtra(VideoDetailActivity.EXTRA_TITLE, item.title)
        intent.putExtra(VideoDetailActivity.EXTRA_DESCRIPTION, item.description)
        intent.putExtra(VideoDetailActivity.EXTRA_POSTER_URL, posterUrl)
        intent.putExtra(VideoDetailActivity.EXTRA_VIDEO_URL, item.url)
        intent.putStringArrayListExtra(
            VideoDetailActivity.EXTRA_LINK_LABELS,
            ArrayList(item.links.map { it.label })
        )
        intent.putStringArrayListExtra(
            VideoDetailActivity.EXTRA_LINK_URLS,
            ArrayList(item.links.map { it.url })
        )
        intent.putIntegerArrayListExtra(
            VideoDetailActivity.EXTRA_LINK_SEASONS,
            ArrayList(item.links.map { it.season })
        )
        startActivity(intent)
    }

    /** دکمه‌ی «دانلود عکس» فقط برای روزنامه، دلار/طلا و آب‌وهوا (تا وقتی از پنل مدیریت خاموش نشده) نشون داده می‌شه. */
    private fun canDownloadImages(item: ContentItem): Boolean =
        item.allowImageDownload &&
            (item.type == ContentType.NEWSPAPER || item.type == ContentType.PRICE || item.type == ContentType.WEATHER)

    private fun openItem(item: ContentItem) {
        // همین که کاربر روش می‌زنه، یعنی دیدتش؛ دایره‌ی قرمزش (و اگه این آخرین مورد
        // ندیده‌ی پوشه/دسته‌اش بود، دایره‌ی خودِ پوشه/دسته هم) از این به بعد محو می‌مونه.
        SeenStore.markItemSeen(this, item.id)
        LockManager.withAccess(this, item) { openItemUnlocked(it) }
    }

    private fun openItemUnlocked(item: ContentItem) {
        // برای دسته‌ی ویدیو و موزیک، تصویر (پوستر/کاور) فقط برای نمایش تو کارته؛
        // نباید بره تو گالری عکس فقط چون عکس کاور داره.
        if (item.images.isNotEmpty() && item.type != ContentType.VIDEO && item.type != ContentType.MUSIC) {
            val intent = Intent(this, GalleryDetailActivity::class.java)
            intent.putExtra(GalleryDetailActivity.EXTRA_TITLE, item.title)
            intent.putExtra(GalleryDetailActivity.EXTRA_DESCRIPTION, item.description)
            intent.putStringArrayListExtra(GalleryDetailActivity.EXTRA_IMAGES, ArrayList(item.images))
            intent.putExtra(GalleryDetailActivity.EXTRA_URL, item.url)
            intent.putExtra(GalleryDetailActivity.EXTRA_IS_FILE, item.type == ContentType.FILE)
            intent.putExtra(GalleryDetailActivity.EXTRA_ALLOW_EXTERNAL_BROWSER, item.allowExternalBrowser)
            intent.putExtra(GalleryDetailActivity.EXTRA_DESKTOP_MODE, item.desktopMode)
            intent.putExtra(GalleryDetailActivity.EXTRA_SHOW_DOWNLOAD, canDownloadImages(item))
            intent.putExtra(GalleryDetailActivity.EXTRA_HIDE_WEB_DOWNLOAD, item.type == ContentType.FUN)
            intent.putExtra(GalleryDetailActivity.EXTRA_ALLOW_WEB_DOWNLOAD, item.allowWebDownload)
            startActivity(intent)
            return
        }

        // رادیو همیشه از پخش‌کننده‌ی پس‌زمینه‌ای استفاده می‌کنه، چون معمولاً یه استریم
        // پیوسته‌ست و ممکنه لینکش پسوند مشخصی نداشته باشه که تشخیص خودکار بشناسدش
        if (item.type == ContentType.RADIO) {
            val intent = Intent(this, RadioPlayerActivity::class.java)
            intent.putExtra(RadioPlayerActivity.EXTRA_URL, resolveUrl(item.url))
            intent.putExtra(RadioPlayerActivity.EXTRA_TITLE, item.title)
            startActivity(intent)
            return
        }

        // موزیک با اپ پخش موزیکِ نصب‌شده‌ی خودِ گوشی باز می‌شه (نه پخش‌کننده‌ی داخلی
        // ما) — اول دانلودش می‌کنیم (که مشکل نوع فایل اشتباهِ گیت‌هاب رو دور بزنیم)
        // و بعد با اپ مناسب گوشی بازش می‌کنیم.
        if (item.type == ContentType.MUSIC) {
            showMusicOptions(item)
            return
        }

        // برای همه‌ی بقیه‌ی دسته‌ها، بر اساس پسوند فایل تصمیم گرفته می‌شه که چطور باز بشه —
        // نه بر اساس این‌که تو کدوم دسته قرار داره
        ContentOpener.open(this, resolveUrl(item.url), item.title, item.allowExternalBrowser, item.desktopMode, canDownloadImages(item), item.type == ContentType.TV, hideWebDownload = item.type == ContentType.FUN, allowWebDownload = item.allowWebDownload)
    }

    /**
     * با لمس یک آهنگ، سه انتخاب نشون داده می‌شه:
     *  ۱) پخش همه با پلیر خود برنامه (از همین آهنگ به بعد، پشت‌سرهم تا آخر لیست همین پوشه)
     *  ۲) فقط همین آهنگ با پلیر خود برنامه
     *  ۳) روش قبلی: دانلود و باز کردن با برنامه‌ی پخش موزیکِ دیگه‌ی گوشی
     */
    private fun showMusicOptions(item: ContentItem) {
        // اگر این مورد چند آهنگ (لینک با برچسب) دارد، اول لیست آهنگ‌هایش نشان داده می‌شود
        if (item.links.isNotEmpty()) {
            showMusicSongList(item)
            return
        }
        val labels = arrayOf(
            "پخش همه به ترتیب",
            "پخش فقط همین آهنگ",
            "پخش با پلیر بیرونی"
        )
        showButtonDialog(item.title, labels.toList()) { which ->
            when (which) {
                0 -> startInAppMusic(item, playAll = true)
                1 -> startInAppMusic(item, playAll = false)
                else -> DownloadHelper.downloadAndOpenExternally(
                    this, resolveUrl(item.url), item.title, "audio/*", showProgress = true
                )
            }
        }
    }

    /** پنجره‌ای که گزینه‌هایش دکمه‌های جدا (هرکدام در یک کادر) هستند. */
    private fun showButtonDialog(title: String, labels: List<String>, onPick: (Int) -> Unit) {
        StyledDialog.Builder(this)
            .setTitle(title)
            .setItems(labels.toTypedArray()) { _, which -> onPick(which) }
            .show()
    }

    /** آهنگ‌های یک مورد: آدرس خودِ مورد (اگر باشد) + همه‌ی لینک‌های برچسب‌دارش. */
    private fun musicSongsOf(item: ContentItem): List<Pair<String, String>> {
        val songs = mutableListOf<Pair<String, String>>()
        if (item.url.isNotBlank()) songs.add(item.title to resolveUrl(item.url))
        item.links.forEachIndexed { i, l ->
            songs.add(l.label.ifBlank { "${item.title} ${i + 1}" } to resolveUrl(l.url))
        }
        return songs
    }

    /** لیست آهنگ‌های یک مورد: «پخش همه» + هر آهنگ جدا. */
    private fun showMusicSongList(item: ContentItem) {
        val songs = musicSongsOf(item)
        val titles = songs.map { it.first }
        val urls = songs.map { it.second }
        val entries = (listOf("▶ پخش همه (${songs.size} آهنگ)") + titles).toTypedArray()
        StyledDialog.Builder(this)
            .setTitle(item.title)
            .setItems(entries) { _, which ->
                if (which == 0) {
                    MusicPlayerActivity.launch(this, titles, urls, 0, true)
                } else {
                    showSongOptions(titles, urls, which - 1)
                }
            }
            .show()
    }

    private fun showSongOptions(titles: List<String>, urls: List<String>, index: Int) {
        val labels = arrayOf(
            "پخش همه به ترتیب",
            "پخش فقط همین آهنگ",
            "پخش با پلیر بیرونی"
        )
        showButtonDialog(titles[index], labels.toList()) { which ->
            when (which) {
                0 -> MusicPlayerActivity.launch(this, titles, urls, index, true)
                1 -> MusicPlayerActivity.launch(this, titles, urls, index, false)
                else -> DownloadHelper.downloadAndOpenExternally(
                    this, urls[index], titles[index], "audio/*", showProgress = true
                )
            }
        }
    }

    /** اسم نمایشی آهنگ در پخش‌کننده: «خواننده – اسم آهنگ» (اگر زیرعنوان کوتاه و متفاوت باشد). */
    private fun musicDisplayName(item: ContentItem): String {
        val song = item.description.trim()
        return if (song.isNotBlank() && song.length <= 60 && !song.contains('\n') && song != item.title) {
            item.title + " – " + song
        } else {
            item.title
        }
    }

    private fun startInAppMusic(item: ContentItem, playAll: Boolean) {
        // صف = همه‌ی آهنگ‌های همین لیست (پوشه) به ترتیب نمایش؛ آهنگ‌های قفل‌شده‌ی دیگه
        // (که لینک واقعی‌شون هنوز باز نشده) از صف کنار گذاشته می‌شن.
        val queue = displayedItems
            .filter { it.type == ContentType.MUSIC }
            .map { if (it.id == item.id) item else it }
            .filter { it.id == item.id || (!it.locked && it.url.isNotBlank()) }
        val startIndex = queue.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
        val finalQueue = if (queue.isEmpty()) listOf(item) else queue
        MusicPlayerActivity.launch(
            this,
            finalQueue.map { musicDisplayName(it) },
            finalQueue.map { resolveUrl(it.url) },
            startIndex,
            playAll
        )
    }

    private fun resolveUrl(url: String): String {
        return if (url.startsWith("http://") || url.startsWith("https://")) {
            url
        } else {
            "file:///android_asset/${url.removePrefix("/")}"
        }
    }
}
