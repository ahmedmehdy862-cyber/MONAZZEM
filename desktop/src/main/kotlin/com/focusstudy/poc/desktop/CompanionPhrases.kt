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
    private val morning = listOf(
        "صباح الخير{name}. أسأل الله أن يكون يومك مباركًا.",
        "صباح الخير{name}. نبدأ يومنا على بركة الله."
    )
    private val evening = listOf(
        "مساء الخير{name}. أتمنى أن يكون يومك قد مضى على خير.",
        "مساء الخير{name}. ما أجمل أن نختم اليوم بهدوء."
    )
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
    private val remind = listOf(
        "لديك مهام متأخرة. ابدأ بأصغرها.",
        "مهمة صغيرة الآن تخفف عنك الكثير."
    )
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
        return template.replace("{name}", if (clean.isEmpty()) "" else " يا $clean")
    }

    fun pick(moment: CompanionMoment, name: String?, index: Int): String {
        val list = options(moment)
        return render(list[Math.floorMod(index, list.size)], name)
    }
}
