package com.kafinet.asannet

import org.json.JSONArray
import org.json.JSONObject

enum class ContentType(val key: String) {
    IMAGE("image"),
    VIDEO("video"),
    BANNER("banner"),
    LINK("link"),
    FILE("file"),
    TEST("test"),
    POLL("poll"),
    SOFTWARE("software"),
    MUSIC("music"),
    RADIO("radio"),
    TV("tv"),
    FUN("fun"),
    DOCS("docs"),
    POWER_OUTAGE("power_outage"),
    NEWSPAPER("newspaper"),
    PRICE("price"),
    SERVICES("services"),
    WEATHER("weather"),
    HOME_BANNER("home_banner");

    companion object {
        fun fromKey(key: String?): ContentType =
            values().firstOrNull { it.key.equals(key, ignoreCase = true) } ?: LINK
    }
}

/** یک لینک دانلود (یا یک قسمت از سریال). season: شماره‌ی فصل؛ صفر یعنی ثبت نشده. */
data class DownloadLink(val label: String, val url: String, val season: Int = 0)

data class ContentItem(
    val id: String,
    val type: ContentType,
    val title: String,
    val description: String,
    val url: String,
    val section: String? = null,
    val images: List<String> = emptyList(),
    val links: List<DownloadLink> = emptyList(),
    /** true یعنی لینک/عکس واقعی در content.json نیست و فقط با توکن از سرور گرفته می‌شود. */
    val locked: Boolean = false,
    /** اگر آیتم عضو یک پوشه‌ی قفل‌شده باشد، شناسه‌ی پوشه (برای توکن پوشه). */
    val lockGroup: String? = null,
    /** false یعنی دکمه‌ی «باز کردن در مرورگر بیرونی» برای این مورد مخفی بماند. */
    val allowExternalBrowser: Boolean = true,
    /** false یعنی این لینک با نسخه‌ی موبایل (نه دسکتاپ) نمایش داده شود. */
    val desktopMode: Boolean = true,
    /** false یعنی دکمه‌ی «دانلود عکس» برای این مورد مخفی بماند (فقط برای روزنامه، دلار/طلا و آب‌وهوا اثر داره). */
    val allowImageDownload: Boolean = true,
    /** true یعنی این مورد (یا پوشه‌ای که عضوشه) از پنل مدیریت پین شده و باید بالای لیست بیاد. */
    val pinned: Boolean = false,
    /** زمان اضافه‌شدن مورد (میلی‌ثانیه، از پنل مدیریت ثبت می‌شه). صفر یعنی ثبت نشده (مورد قدیمی). */
    val addedAt: Long = 0L,
    /** آخرین باری که برای این سریال قسمت جدید اضافه شده (میلی‌ثانیه). صفر یعنی هیچ‌وقت. */
    val episodeAt: Long = 0L,
    /** true یعنی دکمه‌ی دانلودِ بالای صفحه‌ی وب برای این مورد نمایش داده شود. پیش‌فرض خاموش است و از پنل مدیریت برای هر مورد روشن می‌شود. */
    val allowWebDownload: Boolean = false,
    /** true/false یعنی تیک «دوبله فارسی» پنل (روشن/خاموش)؛ null یعنی مورد قدیمی و تشخیص خودکار از متن. */
    val dubbed: Boolean? = null,
    /** true/false یعنی تیک «زیرنویس» پنل؛ null یعنی مورد قدیمی و تشخیص خودکار از متن. */
    val subtitled: Boolean? = null
) {
    companion object {
        fun listFromJson(jsonText: String): List<ContentItem> {
            val array = JSONArray(jsonText)
            val result = mutableListOf<ContentItem>()
            for (i in 0 until array.length()) {
                val obj: JSONObject = array.getJSONObject(i)
                // آیتمی که از پنل مدیریت «خاموش» شده، در برنامه اصلاً نمایش داده نمی‌شود
                // (بدون اینکه از content.json حذف شود تا هر وقت خواستی دوباره روشنش کنی).
                if (obj.optBoolean("disabled", false)) continue
                val sectionValue = FolderPath.normalize(obj.optString("section", "")).orEmpty()
                val imagesArray = obj.optJSONArray("images")
                val images = mutableListOf<String>()
                if (imagesArray != null) {
                    for (j in 0 until imagesArray.length()) {
                        val imgUrl = imagesArray.optString(j, "").trim()
                        if (imgUrl.isNotBlank()) images.add(imgUrl)
                    }
                }
                val linksArray = obj.optJSONArray("links")
                val links = mutableListOf<DownloadLink>()
                if (linksArray != null) {
                    for (k in 0 until linksArray.length()) {
                        val linkObj = linksArray.optJSONObject(k) ?: continue
                        val linkUrl = linkObj.optString("url", "").trim()
                        if (linkUrl.isBlank()) continue
                        val linkLabel = linkObj.optString("label", "").trim()
                        links.add(DownloadLink(linkLabel, linkUrl, linkObj.optInt("season", 0).coerceAtLeast(0)))
                    }
                }
                val parsedItem =
                    ContentItem(
                        id = obj.optString("id", "item_$i"),
                        type = ContentType.fromKey(obj.optString("type")),
                        title = obj.optString("title", ""),
                        description = obj.optString("description", ""),
                        url = obj.optString("url", ""),
                        section = if (sectionValue.isBlank()) null else sectionValue,
                        images = images,
                        links = links,
                        locked = obj.optBoolean("locked", false),
                        lockGroup = obj.optString("lockGroup", "").trim().ifBlank { null },
                        allowExternalBrowser = obj.optBoolean("allowExternalBrowser", true),
                        desktopMode = obj.optBoolean("desktopMode", true),
                        allowImageDownload = obj.optBoolean("allowImageDownload", true),
                        pinned = obj.optBoolean("pinned", false),
                        addedAt = obj.optLong("addedAt", 0L).takeIf { it > 0L } ?: timestampFromId(obj.optString("id", "")),
                        episodeAt = obj.optLong("episodeAt", 0L),
                        allowWebDownload = obj.optBoolean("allowWebDownload", false),
                        dubbed = if (obj.has("dubbed")) obj.optBoolean("dubbed") else null,
                        subtitled = if (obj.has("subtitled")) obj.optBoolean("subtitled") else null
                    )

                // مورد با چند لینک (مثلاً یک خواننده با ۳۶ آهنگ، یا چند فایل PDF): هر لینک تبدیل
                // می‌شود به یک کارتِ جدا در همان پوشه، دقیقاً مثل وقتی که جدا جدا اضافه شده بودند.
                // هر کارت بعداً بر اساس پسوند لینکش باز می‌شود (mp3 پخش، pdf نمایش، عکس، apk و...).
                // فیلم/سریال، تلویزیون و رادیو و بنرها مثل قبل از links خودشان استفاده می‌کنند.
                val splitTypes = setOf(ContentType.VIDEO, ContentType.TV, ContentType.RADIO, ContentType.BANNER, ContentType.HOME_BANNER)
                if (parsedItem.type !in splitTypes && !parsedItem.locked && parsedItem.links.isNotEmpty()) {
                    if (parsedItem.url.isNotBlank()) {
                        result.add(parsedItem.copy(links = emptyList()))
                    }
                    parsedItem.links.forEachIndexed { idx, link ->
                        result.add(
                            parsedItem.copy(
                                id = parsedItem.id + "__" + idx,
                                // عنوان = اسم خواننده (همان عنوان مورد)، زیرعنوان = اسم آهنگ
                                description = link.label.ifBlank { parsedItem.title + " " + (idx + 1) },
                                url = link.url,
                                links = emptyList()
                            )
                        )
                    }
                } else {
                    result.add(parsedItem)
                }
            }
            return result
        }
    }
}

// پنل مدیریت شناسه‌ی هر مورد جدید رو به شکل item_<زمان به میلی‌ثانیه> می‌سازه؛ اگه فیلدِ
// addedAt ثبت نشده بود (مثلاً با نسخه‌ی قدیمی پنل اضافه شده)، زمان رو از همین شناسه درمیاریم.
private val ITEM_ID_TIMESTAMP = Regex("^item_(\\d{13})$")

private fun timestampFromId(id: String): Long =
    ITEM_ID_TIMESTAMP.find(id)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
