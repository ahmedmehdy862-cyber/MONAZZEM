package com.focusstudy.poc.desktop

/**
 * جمل منظم المنطوقة: عربية فصحى مبسطة قصيرة (قرار أحمد)، تُقرأ بصوت الجهاز المدمج.
 * منطق خالص بلا أندرويد، فيُختبر وحده وتُنسخ نسخته إلى ويندوز (الحزمة فقط).
 */
enum class CompanionMoment { GREETING_MORNING, GREETING_EVENING, ENCOURAGE, ACHIEVE, REMIND, ADHKAR, FOCUS_INVITE }

/** نبرة الصوت: ولد أو بنت. تُحقَّق بدرجة الصوت (pitch) على صوت الجهاز نفسه، بلا ملفات صوت. */
enum class CompanionVoiceStyle(val key: String, val label: String, val pitch: Float, val rate: Float) {
    BOY("boy", "ولد", 0.8f, 0.95f),
    GIRL("girl", "بنت", 1.3f, 0.95f);

    companion object {
        fun fromKey(key: String?): CompanionVoiceStyle? = entries.firstOrNull { it.key == key }
    }
}

object CompanionPhrases {
    // العامية المصرية (قرار أحمد) في التحيات وتذكير المهام عبر MessagePool؛ البقية فصحى مبسطة حتى يراجعها.
    private val morning get() = MessagePool.morning
    private val evening get() = MessagePool.evening
    private val encourage = listOf(
        "أحسنت. استمر على هذا الإيقاع.",
        "خطوة بعد خطوة، وأنت تتقدم.",
        "لا بأس بالتعثر، المهم أن تواصل."
    )
    private val achieve = listOf(
        "أحسنت، أنجزت مهمة جديدة.",
        "عمل رائع. تابع هكذا.",
        "بارك الله فيك، مهمة أخرى تمت."
    )
    private val remind get() = MessagePool.reminders
    private val adhkar = listOf("حان وقت أذكار اليوم.")
    private val focus = listOf(
        "هل نبدأ جلسة تركيز قصيرة الآن؟",
        "جلسة قصيرة الآن قد تغيّر يومك."
    )

    fun options(moment: CompanionMoment): List<String> = when (moment) {
        CompanionMoment.GREETING_MORNING -> morning
        CompanionMoment.GREETING_EVENING -> evening
        CompanionMoment.ENCOURAGE -> encourage
        CompanionMoment.ACHIEVE -> achieve
        CompanionMoment.REMIND -> remind
        CompanionMoment.ADHKAR -> adhkar
        CompanionMoment.FOCUS_INVITE -> focus
    }

    /** التحية الصباحية قبل الظهر تقريبًا (من 5 إلى 15)، وبعدها مسائية. */
    fun greetingFor(hour: Int): CompanionMoment =
        if (hour in 5..15) CompanionMoment.GREETING_MORNING else CompanionMoment.GREETING_EVENING

    /** يملأ الاسم «يا أحمد». بلا اسم تُحذف العبارة كلها فلا يبقى فراغ ولا رمز غريب. */
    fun render(template: String, name: String?): String {
        val clean = name?.trim()?.take(30).orEmpty()
        return MessagePool.render(template.replace("{name}", if (clean.isEmpty()) "" else " يا $clean"), clean)
    }

    /** التحية وتذكير المهام بمسار اليوم (بلا تكرار)؛ غيرها عشوائي. */
    fun indexFor(moment: CompanionMoment, epochDay: Int): Int = when (moment) {
        CompanionMoment.GREETING_MORNING, CompanionMoment.GREETING_EVENING, CompanionMoment.REMIND -> epochDay
        else -> kotlin.random.Random.nextInt(1000)
    }

    fun pick(moment: CompanionMoment, name: String?, index: Int): String {
        val list = options(moment)
        // خطوة 7 على الفهرس (مع رقم اليوم): لا تكرار قبل أن تمرّ القائمة كلها.
        return render(list[Math.floorMod(index * 7, list.size)], name)
    }
}
