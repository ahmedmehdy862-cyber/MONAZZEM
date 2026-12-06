package com.focusstudy.poc

/**
 * Closed list of Quran audio. Nothing outside this list can be played or downloaded: no user URLs,
 * only https, only the three hosts below. Every item can be switched off remotely through
 * [QuranAudioCatalog.killed] (fed by the content feed), without an app update.
 *
 * Sources (checked Dec 2026): MP3Quran.net API v3 (reciters, radios). The site states that any
 * visitor or developer may copy its material or use any link (https://www.mp3quran.net/privacy-en.html).
 * Files are fetched straight from the source host; we do not mirror them.
 */
data class QuranReciter(val id: String, val nameAr: String, val riwaya: String, val base: String)

data class QuranStation(val id: String, val nameAr: String, val url: String, val note: String)

object QuranAudioCatalog {
    const val SURAH_COUNT = 114
    val allowedHosts = setOf("cdn.mp3quran.net", "backup.qurango.net", "stream.radiojar.com")

    /** Hafs 'an 'Asim, murattal, full 114 surahs each. */
    val builtInReciters: List<QuranReciter> = listOf(
        QuranReciter("alafasy", "مشاري العفاسي", "حفص عن عاصم - مرتل", "https://cdn.mp3quran.net/audio/mishary-alafasy/r1/"),
        QuranReciter("husary", "محمود خليل الحصري", "حفص عن عاصم - مرتل", "https://cdn.mp3quran.net/audio/mahmoud-husary/r1/"),
        QuranReciter("minshawi", "محمد صديق المنشاوي", "حفص عن عاصم - مرتل", "https://cdn.mp3quran.net/audio/muhammad-minshawi/r1/"),
        QuranReciter("tablawi", "محمد الطبلاوي", "حفص عن عاصم - مرتل", "https://cdn.mp3quran.net/audio/muhammad-tablawi/r1/"),
        QuranReciter("banna", "محمود علي البنا", "حفص عن عاصم - مرتل", "https://cdn.mp3quran.net/audio/mahmoud-banna/r1/"),
        QuranReciter("muaiqly", "ماهر المعيقلي", "حفص عن عاصم - مرتل", "https://cdn.mp3quran.net/audio/maher-muaiqly/r1/"),
        QuranReciter("sudais", "عبدالرحمن السديس", "حفص عن عاصم - مرتل", "https://cdn.mp3quran.net/audio/abdulrahman-sudais/r1/"),
        QuranReciter("shuraim", "سعود الشريم", "حفص عن عاصم - مرتل", "https://cdn.mp3quran.net/audio/saud-shuraim/r1/"),
        QuranReciter("ghamdi", "سعد الغامدي", "حفص عن عاصم - مرتل", "https://cdn.mp3quran.net/audio/saad-ghamdi/r1/"),
    )

    /** Live Quran-only radios. Each plays one reciter (or a mix of reciters) and nothing else. */
    val builtInStations: List<QuranStation> = listOf(
        QuranStation("r_alafasy", "إذاعة مشاري العفاسي", "https://backup.qurango.net/radio/mishary_alafasi", "تلاوة متواصلة"),
        QuranStation("r_basit", "إذاعة عبدالباسط عبدالصمد", "https://backup.qurango.net/radio/abdulbasit_abdulsamad", "تلاوة متواصلة"),
        QuranStation("r_husary", "إذاعة الحصري", "https://backup.qurango.net/radio/mahmoud_khalil_alhussary", "تلاوة متواصلة"),
        QuranStation("r_minshawi", "إذاعة المنشاوي", "https://backup.qurango.net/radio/mohammed_siddiq_alminshawi", "تلاوة متواصلة"),
        QuranStation("r_tablawi", "إذاعة الطبلاوي", "https://backup.qurango.net/radio/mohammad_altablaway", "تلاوة متواصلة"),
        QuranStation("r_naeina", "إذاعة أحمد نعينع", "https://backup.qurango.net/radio/ahmad_nauina", "تلاوة متواصلة"),
        QuranStation("r_muaiqly", "إذاعة ماهر المعيقلي", "https://backup.qurango.net/radio/maher", "تلاوة متواصلة"),
        QuranStation("r_khashi", "تلاوات خاشعة", "https://backup.qurango.net/radio/salma", "تلاوات مختارة لقراء متنوعين"),
        QuranStation("r_mix", "إذاعة القراء المتنوعة", "https://backup.qurango.net/radio/mix", "مزيج من القراء"),
        QuranStation("r_ksa", "إذاعة القرآن الكريم - السعودية", "https://stream.radiojar.com/0tpy1h0kxtzuv", "إذاعة رسمية"),
    )

    /** Ids switched off remotely. Replaced as a whole when the content feed says so. */
    @Volatile var killed: Set<String> = emptySet()

    /** Reciters, stations and kill list from the remote content file (validated, https and allowed hosts only). */
    @Volatile var remoteReciters: List<QuranReciter> = emptyList()
    @Volatile var remoteStations: List<QuranStation> = emptyList()
    @Volatile var remoteKilled: Set<String> = emptySet()

    /** Built-in list first; a remote entry with the same id replaces it (fixes a moved URL), a new id is added. */
    val reciters: List<QuranReciter>
        get() = builtInReciters.map { b -> remoteReciters.firstOrNull { it.id == b.id } ?: b } +
            remoteReciters.filter { r -> builtInReciters.none { it.id == r.id } }
    val stations: List<QuranStation>
        get() = builtInStations.map { b -> remoteStations.firstOrNull { it.id == b.id } ?: b } +
            remoteStations.filter { r -> builtInStations.none { it.id == r.id } }

    /** True when the item is hidden or the whole Quran audio section is switched off remotely. */
    private fun off(id: String): Boolean = !RemoteSwitches.enabled("quranAudio") || id in killed || id in remoteKilled

    fun reciter(id: String): QuranReciter? = reciters.firstOrNull { it.id == id && !off(id) }
    fun station(id: String): QuranStation? = stations.firstOrNull { it.id == id && !off(id) }
    fun activeReciters(): List<QuranReciter> = reciters.filter { !off(it.id) }
    fun activeStations(): List<QuranStation> = stations.filter { !off(it.id) }

    /** `.../001.mp3` for surah 1; null for anything outside 1..114 or a switched-off reciter. */
    fun surahUrl(reciterId: String, surah: Int): String? {
        if (surah !in 1..SURAH_COUNT) return null
        val r = reciter(reciterId) ?: return null
        return r.base + surah.toString().padStart(3, '0') + ".mp3"
    }

    /** True only for https URLs on an allowed host. Used before every download or play. */
    fun isAllowedUrl(url: String): Boolean {
        if (!url.startsWith("https://")) return false
        val host = url.removePrefix("https://").substringBefore('/').substringBefore(':').lowercase()
        return host in allowedHosts && !url.contains('@')
    }

    /** Human size, Arabic digits not forced: "12.4 MB". */
    fun sizeLabel(bytes: Long): String = when {
        bytes < 0 -> "؟"
        bytes < 1024 * 1024 -> "${(bytes + 1023) / 1024} KB"
        else -> "%.1f MB".format(java.util.Locale.US, bytes / 1048576.0)
    }
}
