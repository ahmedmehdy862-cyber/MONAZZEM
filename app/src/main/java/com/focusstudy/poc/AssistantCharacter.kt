package com.focusstudy.poc

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * المرحلة 5 من مساعد مُنظِّم (v36) — نظام الشخصية الروبوت ثلاثية الأبعاد.
 *
 * Kotlin نقي بلا Android وبلا شبكة وبلا جدول جديد في قاعدة البيانات
 * (الفرع على DB v18؛ أي جدول جديد كان سيتصادم مع v19 على مسار آخر):
 * - ثلاثة أشكال حقيقية من الـ GLB (نفس الـ rig، نفس الحركات الخمس،
 *   سلويتات مختلفة مقاسة — ليست تلوينًا فقط)، مع سمات لونية ومستوى
 *   حركة وحجم، تُحفَظ في [AssistantSettings] الحالية (حقول المرحلة 1).
 * - متحكم حالة الشخصية [CharacterStateController]: يربط حالة المحادثة
 *   الحقيقية (من آلة حالات المرحلتين 2+4) بحركة الشخصية — بلا نجاح
 *   وهمي أبدًا: الخطأ لا يُحرّك احتفالًا، والنجاح لا يُعرَض إلا بعد
 *   تحقق المنسّق من النتيجة فعلًا.
 * - سياسة العرض [CharacterDisplayPolicy]: الأجهزة الضعيفة، وتقليل
 *   الحركة (داخل التطبيق أو من النظام)، وإيقاف الحركة، والنوم،
 *   والإيقاف اليدوي — كلها تعرض الصورة الثابتة، ولا تعطل شيئًا.
 *
 * حدود صريحة:
 * - لا ادعاء Lip Sync: لا صوت متزامن مع حركة شفاه؛ حالة التحدث
 *   (SPEAKING) تمايل بصري فقط أثناء نطق الرد، وتُقال كذلك في الواجهة.
 * - الـ GLB يحمل 5 حركات فقط (IDLE/GREETING/ENCOURAGEMENT/ACHIEVEMENT/
 *   THINKING). حالات الشخصية العشر تُطابَق لأقرب حركة موجودة، وما لا
 *   حركة له (الاستماع، الخطأ، النوم) يُعبَّر عنه بحركة خمول + مؤشر
 *   نصي/حلقة في الواجهة — لا حركة مختلقة باسم غير موجود في الملف.
 * - النوم (SLEEPING) خمول بعد 5 دقائق بلا نشاط على البطاقة فقط؛
 *   يعرض الصورة الثابتة بدل استمرار الرندر، ويستيقظ على أي حدث جديد.
 * - السمة اللونية سمة عرض (خلفية التدرج + حلقة المؤشر + ألوان
 *   الواجهة حول الشخصية)، لا إعادة تلوين لخامات الـ GLB — الخامات
 *   ثابتة في الملف، واللون وحده ليس وسيلة التعبير عن الحالة أبدًا.
 */

/**
 * حالات الرفيق في الـ GLB (نُقلت هنا من Companion3D.kt لتكون خالصة
 * قابلة للاختبار JVM). كل حالة تحمل اسم حركتها في الـ GLB كما هو مكتوب
 * في جدول animations (مُتحقَّق منه من الملف نفسه)، ومدتها بالمللي ثانية،
 * وما إذا كانت loop.
 *
 * - IDLE ‏(5.0ث) وTHINKING ‏(4.0ث): loop حتى يطلب شيء آخر.
 * - GREETING ‏(2.5ث) وENCOURAGEMENT ‏(2.5ث) وACHIEVEMENT ‏(3.0ث): مرة واحدة
 *   ثم عودة تلقائية إلى IDLE.
 * - DISABLED: لا رندر ولا حركات؛ يفرضه [CompanionController.setEnabled].
 *
 * ملاحظة: عامة لا داخلية — تمر عبر [CharacterAnimationSink] العامة،
 * فتقييدها كان سيكسر تجميع الواجهة («public exposes internal type»).
 */
enum class CompanionState(
    val gltfName: String?,
    val durationMillis: Long,
    val loop: Boolean
) {
    IDLE("IDLE", 5_000L, true),
    GREETING("GREETING", 2_500L, false),
    ENCOURAGEMENT("ENCOURAGEMENT", 2_500L, false),
    ACHIEVEMENT("ACHIEVEMENT", 3_000L, false),
    THINKING("THINKING", 4_000L, true),
    DISABLED(null, 0L, false)
}

/** شكل الروبوت: 3 سلويتات مختلفة مقاسة من الـ GLB، لا تلوين فقط. */
enum class CharacterForm(
    val key: String,
    val label: String,
    val description: String,
    /** مسار الـ GLB داخل assets/ — كما يقرأه SceneView. */
    val glbAssetPath: String,
    /** الصورة الثابتة (رندر أمامي 512×512 شفاف) لنفس الشكل. */
    val fallbackAssetPath: String,
    /** أبعاد السلويت المقاسة من الـ GLB (عرض × ارتفاع × عمق، بالمتر) — للاختبار. */
    val measuredDims: Triple<Double, Double, Double>
) {
    DEFAULT(
        key = "default", label = "الأساسي",
        description = "الشخصية الأصلية — إنسان آلي ودود بطول 1.75م.",
        glbAssetPath = "companion/model/MONAZZEM_Companion.glb",
        fallbackAssetPath = "companion/fallback/companion_static.png",
        measuredDims = Triple(0.784, 1.747, 0.327)
    ),
    COMPACT(
        key = "compact", label = "بوت مدمج",
        description = "صغير وبسيط — أقصر وأعرض، بطول 1.31م.",
        glbAssetPath = "companion/model/MONAZZEM_Companion_Compact.glb",
        fallbackAssetPath = "companion/fallback/companion_compact.png",
        measuredDims = Triple(0.847, 1.310, 0.353)
    ),
    ORBITAL(
        key = "orbital", label = "بوت مداري",
        description = "دائري وعائم — جسم أعرض ورأس أكبر وحلقة مدارية، يطفو فوق الأرض.",
        glbAssetPath = "companion/model/MONAZZEM_Companion_Orbital.glb",
        fallbackAssetPath = "companion/fallback/companion_orbital.png",
        measuredDims = Triple(0.990, 1.457, 0.932)
    ),
    DROID(
        key = "droid", label = "درويد المساعد",
        description = "روبوت أكثر تفصيلًا — هوائي وأقراص أذن ووسائد كتف ولوحة صدر وحقيبة ظهر.",
        glbAssetPath = "companion/model/MONAZZEM_Companion_Droid.glb",
        fallbackAssetPath = "companion/fallback/companion_droid.png",
        measuredDims = Triple(0.784, 1.934, 0.390)
    );

    companion object {
        val ALL: List<CharacterForm> = entries.toList()
        fun fromKey(key: String?): CharacterForm =
            ALL.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/** السمة اللونية للشخصية — سمة عرض (خلفية + حلقة)، لا إعادة تلوين للـ GLB. */
enum class CharacterColorTheme(val key: String, val label: String, val accentArgb: Long) {
    DEFAULT("default", "تركوازي", 0xFF16B8A6),
    BLUE("blue", "أزرق", 0xFF2563EB),
    VIOLET("violet", "بنفسجي", 0xFF2F6F9E),
    AMBER("amber", "ذهبي", 0xFFF59E0B),
    GREEN("green", "أخضر", 0xFF22C55E),
    ROSE("rose", "وردي", 0xFFF43F5E);

    companion object {
        val ALL: List<CharacterColorTheme> = entries.toList()
        fun fromKey(key: String?): CharacterColorTheme =
            ALL.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/** مستوى الحركة: إيقاف = صورة ثابتة؛ منخفض = loops فقط بلا حركات مرة واحدة؛ متوسط = كامل. */
enum class CharacterMotionLevel(val key: String, val label: String) {
    OFF("off", "إيقاف"),
    LOW("low", "منخفض"),
    MEDIUM("medium", "متوسط");

    companion object {
        val ALL: List<CharacterMotionLevel> = entries.toList()
        fun fromKey(key: String?): CharacterMotionLevel =
            ALL.firstOrNull { it.key == key } ?: MEDIUM
    }
}

/** حجم الشخصية على بطاقة الرئيسية (بالـ dp). */
enum class CharacterSize(val key: String, val label: String, val homeDp: Int) {
    SMALL("small", "صغير", 72),
    MEDIUM("medium", "متوسط", 96),
    LARGE("large", "كبير", 128);

    companion object {
        val ALL: List<CharacterSize> = entries.toList()
        fun fromKey(key: String?): CharacterSize =
            ALL.firstOrNull { it.key == key } ?: MEDIUM
    }
}

/** إعدادات الشخصية كاملة — تُحفَظ داخل [AssistantSettings] الحالية، بلا جدول جديد. */
data class CharacterSettings(
    val form: CharacterForm = CharacterForm.DEFAULT,
    val colorTheme: CharacterColorTheme = CharacterColorTheme.DEFAULT,
    val motionLevel: CharacterMotionLevel = CharacterMotionLevel.MEDIUM,
    val size: CharacterSize = CharacterSize.MEDIUM
) {
    companion object {
        val DEFAULT = CharacterSettings()

        /** يبني الإعدادات من مفاتيح نصية محفوظة؛ أي مفتاح مجهول يعود للافتراضي. */
        fun fromKeys(formKey: String?, colorKey: String?, motionKey: String?, sizeKey: String?): CharacterSettings =
            CharacterSettings(
                form = CharacterForm.fromKey(formKey),
                colorTheme = CharacterColorTheme.fromKey(colorKey),
                motionLevel = CharacterMotionLevel.fromKey(motionKey),
                size = CharacterSize.fromKey(sizeKey)
            )
    }
}

/** حالات الشخصية العشر (مواصفة المرحلة 5) — تُقاد من حالة المحادثة الحقيقية فقط. */
enum class CharacterState(val label: String, val description: String) {
    IDLE("خامل", "تنفس خفيف بانتظارك."),
    LISTENING("بستمع…", "منتبه لك — الميكروفون شغال أو بستنى ردك."),
    THINKING("بفكر…", "بحمّل بياناتك وبجهّز الرد."),
    SPEAKING("بيتكلم", "بينطق الرد — تمايل بصري فقط، بلا مزامنة شفاه."),
    EXECUTING("بينفذ…", "بينفذ الإجراء اللي طلبته."),
    SUCCESS("تم بنجاح", "اتنفذ الإجراء وتأكدت نتيجته."),
    ENCOURAGING("بيشجعك", "تشجيع هادئ."),
    ERROR("حصلت مشكلة", "ما اتنفذش الإجراء — جرّب تاني من الشاشة نفسها."),
    SLEEPING("نايم", "مفيش نشاط من فترة — واقف مؤقتًا لتوفير البطارية."),
    CELEBRATING("بيحتفل", "احتفال محدود بإنجازك.")
}

/**
 * مطابقة حالة الشخصية لأقرب حركة موجودة في الـ GLB (5 حركات فقط).
 * ما لا حركة له يُطابَق للخمول مع مؤشر واجهة نصي — لا حركة مختلقة:
 * - LISTENING: خمول + حلقة استماع في الواجهة (لا حركة «استماع» في الملف).
 * - SPEAKING: خمول (تمايل بصري فقط — لا Lip Sync، ولا ندّعيه).
 * - ERROR: خمول + نص الخطأ في شريط الحالة (غير مخيف، وبلا احتفال أبدًا).
 * - SLEEPING: خمول — والعارض نفسه يُستبدل بالصورة الثابتة.
 */
fun CharacterState.toCompanionState(): CompanionState = when (this) {
    CharacterState.IDLE -> CompanionState.IDLE
    CharacterState.LISTENING -> CompanionState.IDLE
    CharacterState.THINKING -> CompanionState.THINKING
    CharacterState.SPEAKING -> CompanionState.IDLE
    CharacterState.EXECUTING -> CompanionState.THINKING
    CharacterState.SUCCESS -> CompanionState.ACHIEVEMENT
    CharacterState.ENCOURAGING -> CompanionState.ENCOURAGEMENT
    CharacterState.ERROR -> CompanionState.IDLE
    CharacterState.SLEEPING -> CompanionState.IDLE
    CharacterState.CELEBRATING -> CompanionState.ACHIEVEMENT
}

/**
 * وجهة حركة الشخصية: طبقة رقيقة فوق [CompanionController] — المتحكم
 * الخالص لا يعرف عن المتحكم الأندرويدي شيئًا، فيُختبَر ببديل وهمي يسجل
 * الحركات المطلوبة. التطبيق يمرّر المتحكم الحقيقي عبر
 * `CompanionController.asCharacterSink()`.
 */
interface CharacterAnimationSink {
    val isEnabled: Boolean
    fun play(state: CompanionState)
}

/**
 * متحكم حالة الشخصية (خالص، بلا Android): يربط حالة المحادثة الحقيقية
 * بحركة الشخصية، ويمنع التعارض، ويوقظ/ينوّم بعد الخمول.
 *
 * قواعدها:
 * - الحدث الجديد يستبدل الحالي؛ لا قوائم حركات.
 * - طلب الحالة نفسها لا يعيد تشغيلها (لا احتفال مكرر بنفس النجاح).
 * - مستوى LOW يمنع حركات المرة الواحدة (نجاح/تشجيع/احتفال/تحية):
 *   الحالة المنطقية تبقى SUCCESS مثلًا، لكن الحركة المعروضة خمول —
 *   فلا وميض مفاجئ في وضع الحركة المنخفضة.
 * - مستوى OFF لا يوقف المتحكم — العرض الثابت قرار سياسة العرض
 *   ([CharacterDisplayPolicy])، والمتحكم يبقى متتبعًا للحالة.
 * - DISABLED يمنع كل الطلبات (عبر الـ sink).
 * - النوم: خمول بلا حدث لـ [SLEEP_AFTER_MILLIS] يحوّلها SLEEPING عند
 *   استدعاء [tick]؛ أي حدث جديد يوقظها فورًا.
 * - عودة الحركة ذات المرة الواحدة إلى الخمول يبلّغها العارض عبر
 *   [onReturnedToIdle]، فتبقى الحالة المنطقية متسقة مع المعروض.
 */
class CharacterStateController(
    private val sink: CharacterAnimationSink,
    /** ساعة قابلة للحقن — في الإنتاج وقت النظام، وفي الاختبارات ساعة وهمية. */
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
    motionLevel: CharacterMotionLevel = CharacterMotionLevel.MEDIUM
) {
    companion object {
        /** خمول 5 دقائق بلا حدث → نوم (على البطاقة فقط). */
        const val SLEEP_AFTER_MILLIS = 5 * 60 * 1_000L

        /** حركات المرة الواحدة في الـ GLB — تُمنع في مستوى LOW. */
        val ONE_SHOT_STATES: Set<CharacterState> = setOf(
            CharacterState.SUCCESS, CharacterState.ENCOURAGING, CharacterState.CELEBRATING
        )
    }

    var motionLevel: CharacterMotionLevel = motionLevel
        set(value) {
            field = value
            // إيقاف الحركة أثناء حركة مرة واحدة: تُقطع الحركة فورًا وتعود للخمول.
            if (value == CharacterMotionLevel.OFF && current in ONE_SHOT_STATES) {
                updateCurrent(CharacterState.IDLE)
                lastActivityMillis = nowMillis()
                requestAnimation(CharacterState.IDLE)
            }
        }

    var current: CharacterState = CharacterState.IDLE
        private set

    /**
     * مرآة Compose للحالة المنطقية (v36 — البديل 2D): العارض ثنائي
     * الأبعاد يراقبها فيُعيد الرسم عند كل انتقال، بلا حاجة لمتحكم
     * ثانٍ. العارض ثلاثي الأبعاد لا يستخدمها (له تدفق المتحكم الخاص
     * به)؛ والمصدر الوحيد للحقيقة يبقى [current] — هذه مرآة فقط.
     */
    private val _stateFlow = MutableStateFlow(CharacterState.IDLE)
    val stateFlow: StateFlow<CharacterState> = _stateFlow.asStateFlow()

    /** يحدّث الحالة المنطقية ومرآتها معًا — كل تعيين لـ [current] يمر من هنا. */
    private fun updateCurrent(next: CharacterState) {
        current = next
        _stateFlow.value = next
    }

    var lastActivityMillis: Long = nowMillis()
        private set

    /** يطبّق حالة شخصية جديدة — بلا إعادة تشغيل لنفس الحالة، وبلا نجاح وهمي. */
    fun apply(state: CharacterState) {
        if (state == current) return
        lastActivityMillis = nowMillis()
        updateCurrent(state)
        requestAnimation(state)
    }

    /** يحوّل حالة المحادثة الحقيقية إلى حالة شخصية ويطبّقها. */
    fun applyConversationState(
        conversationState: AssistantConversationState,
        speaking: Boolean
    ) {
        apply(conversationState.toCharacterState(speaking))
    }

    /** فحص النوم الدوري — يستدعيه العارض كل ~30 ثانية أثناء ظهور الشخصية. */
    fun tick() {
        if (current == CharacterState.IDLE &&
            nowMillis() - lastActivityMillis >= SLEEP_AFTER_MILLIS
        ) {
            updateCurrent(CharacterState.SLEEPING)
            requestAnimation(CharacterState.SLEEPING)
        }
    }

    /** إيقاظ صريح (مثلًا عند ضغطة المستخدم على الشخصية النائمة). */
    fun wake() {
        if (current == CharacterState.SLEEPING) apply(CharacterState.IDLE)
    }

    /**
     * يبلّغها العارض بعد عودة حركة المرة الواحدة إلى الخمول: الحالة
     * المنطقية تعود IDLE فقط إن كانت ما زالت هي تلك الحركة — فحدث أحدث
     * (مثلًا خطأ بعد نجاح) لا يُلغى بعودة متأخرة.
     */
    fun onReturnedToIdle() {
        if (current in ONE_SHOT_STATES) {
            updateCurrent(CharacterState.IDLE)
            lastActivityMillis = nowMillis()
        }
    }

    private fun requestAnimation(state: CharacterState) {
        if (!sink.isEnabled) return
        val target = state.toCompanionState()
        val gated = if (motionLevel == CharacterMotionLevel.LOW && state in ONE_SHOT_STATES) {
            CompanionState.IDLE
        } else {
            target
        }
        sink.play(gated)
    }
}

/**
 * سياسة العرض: متى تُستبدل الشخصية ثلاثية الأبعاد بالصورة الثابتة؟
 * أي سبب واحد يكفي — والبديل الثابت هو دائمًا صورة نفس الشكل المختار،
 * لا الشكل الأساسي. القرار خالص ليُختبَر JVM.
 */
object CharacterDisplayPolicy {

    fun shouldShowStatic(
        supported3D: Boolean,
        companionEnabled: Boolean,
        animationsEnabled: Boolean,
        motionLevel: CharacterMotionLevel,
        reduceMotion: Boolean,
        systemReduceMotion: Boolean,
        sleeping: Boolean,
        userPaused: Boolean
    ): Boolean {
        if (!supported3D) return true
        if (!companionEnabled) return true
        if (!animationsEnabled) return true
        if (motionLevel == CharacterMotionLevel.OFF) return true
        if (reduceMotion) return true
        if (systemReduceMotion) return true
        if (sleeping) return true
        if (userPaused) return true
        return false
    }

    /** حركات المرة الواحدة مسموحة فقط في المستوى المتوسط وبلا تقليل حركة. */
    fun oneShotsAllowed(motionLevel: CharacterMotionLevel, reduceMotion: Boolean, systemReduceMotion: Boolean): Boolean =
        motionLevel == CharacterMotionLevel.MEDIUM && !reduceMotion && !systemReduceMotion
}
