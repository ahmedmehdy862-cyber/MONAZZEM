package com.focusstudy.poc.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image as SkiaImage
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/**
 * المرحلة 6 من مساعد مُنظِّم (v36) — الرفيق ثنائي الأبعاد المتحرك على ويندوز.
 *
 * قرار D-A كما نُفّذ: ويندوز يعرض رفيقًا **ثنائي الأبعاد متحركًا**، لا
 * ثلاثي الأبعاد — SceneView/Filament أندرويد فقط، ولا يوجد محرك JVM
 * مجاني موثوق لعرض GLB على سطح المكتب، فلا يُحاوَل محرك 3D هنا إطلاقًا.
 * تُقال هذه الحقيقة صراحةً في الواجهة («رفيق ثنائي الأبعاد متحرك»)،
 * ولا يُقدَّم أي عرض ثابت أو متحرك على أنه 3D أبدًا.
 *
 * الصور الأساسية: رندرات PNG (512×512 RGBA) لنفس الأشكال الثلاثة من
 * فرع الأندرويد (منقولة حرفيًا من
 * app/src/main/assets/companion/fallback/) + الصورة الأصلية
 * (1024×1024) للشكل الأساسي — رندرات مرسومة من النموذج، لا صور
 * فوتوغرافية. الحركة Compose خالصة: تمايل (bobbing) + نبض حجم +
 * إمالة + قفزة نجاح لمرة واحدة، تُحسب كلها من [companionTransform]
 * الخالص القابل للاختبار.
 *
 * المنطق هنا منقول من أندرويد (AssistantCharacter.kt في المرحلة 5):
 * نفس الحالات العشر، ونفس مطابقة المحادثة، ونفس قواعد المتحكم
 * (LOW يمنع حركات المرة الواحدة، OFF يقطع الجارية، النوم بعد 5
 * دقائق خمول، عودة متأخرة للخمول لا تلغي خطأً أحدث)، ونفس سياسة
 * العرض — مع فارق واحد موثّق: على ويندوز لا يوجد 3D أصلًا، فـ
 * «الثابت» هنا يعني الصورة بلا حركة، و«المتحرك» يعني تحريك Compose
 * للصورة نفسها. لا مزامنة ولا رفع في هذا الملف إطلاقًا؛ وصورة
 * المستخدم لا تظهر هنا ولا في أي مكان في هذا العمل (قاعدة الصورة
 * المحلية فقط).
 *
 * حدود صريحة:
 * - لا Lip Sync: حالة التحدث (SPEAKING) تمايل بصري فقط أثناء عرض
 *   الرد، بلا مزامنة شفاه — لكن النطق الصوتي نفسه حقيقي منذ v36
 *   (VOICE-REPLIES: محرك SAPI 5 المدمج في ويندوز بصوت عربي، انظر
 *   AssistantVoiceDesktop.kt؛ حالة SPEAKING تُقاد من نطق فعلي لا
 *   من قيمة ثابتة).
 * - لا رمشة عين: الصورة رندر ثابت واحد لكل شكل؛ الحركة تحويلات
 *   (إزاحة/حجم/دوران/شفافية) فقط، بلا طبقات وجه إضافية مختلقة.
 * - النوم (SLEEPING) خمول بعد 5 دقائق بلا نشاط على بطاقة «اليوم»
 *   فقط؛ يعرض الصورة ثابتة معتمة قليلًا، ويستيقظ على أي حدث جديد.
 */

// ------------------------------------------------------------------ الأشكال

/** شكل الروبوت: 4 سلويتات — الأساسي + 3 من المرحلة 5، بأبعاد مقاسة من الـ GLB. */
enum class DesktopCharacterForm(
    val key: String,
    val label: String,
    val description: String,
    /** مسار الـ PNG داخل desktop/src/main/resources/companion/. */
    val resourcePath: String,
    /** أبعاد السلويت المقاسة من الـ GLB (عرض × ارتفاع × عمق، بالمتر) — للاختبار. */
    val measuredDims: Triple<Double, Double, Double>
) {
    DEFAULT(
        key = "default", label = "الأساسي",
        description = "الشخصية الأصلية — إنسان آلي ودود بطول 1.75م.",
        resourcePath = "companion/companion_static.png",
        measuredDims = Triple(0.784, 1.747, 0.327)
    ),
    COMPACT(
        key = "compact", label = "بوت مدمج",
        description = "صغير وبسيط — أقصر وأعرض، بطول 1.31م.",
        resourcePath = "companion/companion_compact.png",
        measuredDims = Triple(0.847, 1.310, 0.353)
    ),
    ORBITAL(
        key = "orbital", label = "بوت مداري",
        description = "دائري وعائم — جسم أعرض ورأس أكبر وحلقة مدارية، يطفو فوق الأرض.",
        resourcePath = "companion/companion_orbital.png",
        measuredDims = Triple(0.990, 1.457, 0.932)
    ),
    DROID(
        key = "droid", label = "درويد المساعد",
        description = "روبوت أكثر تفصيلًا — هوائي وأقراص أذن ووسائد كتف ولوحة صدر وحقيبة ظهر.",
        resourcePath = "companion/companion_droid.png",
        measuredDims = Triple(0.784, 1.934, 0.390)
    );

    companion object {
        val ALL: List<DesktopCharacterForm> = entries.toList()
        fun fromKey(key: String?): DesktopCharacterForm =
            ALL.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/** السمة اللونية للشخصية — سمة عرض (خلفية + حلقة)، لا إعادة تلوين للصورة. */
enum class DesktopCharacterColorTheme(val key: String, val label: String, val accentArgb: Long) {
    DEFAULT("default", "تركوازي", 0xFF16B8A6),
    BLUE("blue", "أزرق", 0xFF2563EB),
    VIOLET("violet", "بنفسجي", 0xFF7C3AED),
    AMBER("amber", "ذهبي", 0xFFF59E0B),
    GREEN("green", "أخضر", 0xFF22C55E),
    ROSE("rose", "وردي", 0xFFF43F5E);

    companion object {
        val ALL: List<DesktopCharacterColorTheme> = entries.toList()
        fun fromKey(key: String?): DesktopCharacterColorTheme =
            ALL.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/**
 * مستوى الحركة: إيقاف = صورة ثابتة؛ منخفض = حركات متكررة هادئة فقط
 * (بلا حركات مرة واحدة) وبسعة نصف؛ متوسط = كامل.
 */
enum class DesktopCharacterMotionLevel(val key: String, val label: String) {
    OFF("off", "إيقاف"),
    LOW("low", "منخفض"),
    MEDIUM("medium", "متوسط");

    companion object {
        val ALL: List<DesktopCharacterMotionLevel> = entries.toList()
        fun fromKey(key: String?): DesktopCharacterMotionLevel =
            ALL.firstOrNull { it.key == key } ?: MEDIUM
    }
}

/** حجم الشخصية على بطاقة «اليوم» (بالـ dp) — نفس مقاسات أندرويد. */
enum class DesktopCharacterSize(val key: String, val label: String, val homeDp: Int) {
    SMALL("small", "صغير", 72),
    MEDIUM("medium", "متوسط", 96),
    LARGE("large", "كبير", 128);

    companion object {
        val ALL: List<DesktopCharacterSize> = entries.toList()
        fun fromKey(key: String?): DesktopCharacterSize =
            ALL.firstOrNull { it.key == key } ?: MEDIUM
    }
}

/** إعدادات الشخصية كاملة — تُحفَظ محليًا في ملف properties، بلا جدول جديد وبلا مزامنة. */
data class DesktopCharacterSettings(
    val form: DesktopCharacterForm = DesktopCharacterForm.DEFAULT,
    val colorTheme: DesktopCharacterColorTheme = DesktopCharacterColorTheme.DEFAULT,
    val motionLevel: DesktopCharacterMotionLevel = DesktopCharacterMotionLevel.MEDIUM,
    val size: DesktopCharacterSize = DesktopCharacterSize.MEDIUM,
    /** إظهار الرفيق أصلًا (إيقافه يخفي البطاقة والرأس المصغّر معًا). */
    val companionEnabled: Boolean = true,
    /** تقليل الحركة من إعدادات التطبيق — يعرض الصورة الثابتة دائمًا. */
    val reduceMotion: Boolean = false
) {
    companion object {
        val DEFAULT = DesktopCharacterSettings()

        fun fromKeys(
            formKey: String?,
            colorKey: String?,
            motionKey: String?,
            sizeKey: String?,
            companionEnabled: Boolean = true,
            reduceMotion: Boolean = false
        ): DesktopCharacterSettings = DesktopCharacterSettings(
            form = DesktopCharacterForm.fromKey(formKey),
            colorTheme = DesktopCharacterColorTheme.fromKey(colorKey),
            motionLevel = DesktopCharacterMotionLevel.fromKey(motionKey),
            size = DesktopCharacterSize.fromKey(sizeKey),
            companionEnabled = companionEnabled,
            reduceMotion = reduceMotion
        )
    }
}

/** مخزن إعدادات الشخصية فوق [DesktopPropsStore] — ملف assistant-character.properties. */
class DesktopCharacterSettingsStore(private val store: DesktopPropsStore) {
    fun load(): DesktopCharacterSettings = DesktopCharacterSettings.fromKeys(
        formKey = store.get("character.form"),
        colorKey = store.get("character.color"),
        motionKey = store.get("character.motion"),
        sizeKey = store.get("character.size"),
        companionEnabled = store.getBoolean("character.enabled", true),
        reduceMotion = store.getBoolean("character.reduce_motion", false)
    )

    fun save(settings: DesktopCharacterSettings) {
        store.putAll(
            mapOf(
                "character.form" to settings.form.key,
                "character.color" to settings.colorTheme.key,
                "character.motion" to settings.motionLevel.key,
                "character.size" to settings.size.key,
                "character.enabled" to settings.companionEnabled.toString(),
                "character.reduce_motion" to settings.reduceMotion.toString()
            )
        )
    }

    fun reset() = save(DesktopCharacterSettings.DEFAULT)

    companion object {
        fun default(dataDir: File): DesktopCharacterSettingsStore =
            DesktopCharacterSettingsStore(DesktopPropsStore(File(dataDir, "assistant-character.properties")))
    }
}

// ------------------------------------------------------------------ الحالات

/** حالات الشخصية العشر — نفس أندرويد (المرحلة 5)، تُقاد من حالة المحادثة الحقيقية فقط. */
enum class DesktopCharacterState(val label: String, val description: String) {
    IDLE("خامل", "تنفس خفيف بانتظارك."),
    LISTENING("بستمع…", "منتبه لك — بستنى ردك."),
    THINKING("بفكر…", "بحمّل بياناتك وبجهّز الرد."),
    SPEAKING("بيتكلم", "بينطق الرد بصوت عربي — تمايل بصري مع النطق الفعلي."),
    EXECUTING("بينفذ…", "بينفذ الإجراء اللي طلبته."),
    SUCCESS("تم بنجاح", "اتنفذ الإجراء وتأكدت نتيجته."),
    ENCOURAGING("بيشجعك", "تشجيع هادئ."),
    ERROR("حصلت مشكلة", "ما اتنفذش الإجراء — جرّب تاني من الشاشة نفسها."),
    SLEEPING("نايم", "مفيش نشاط من فترة — واقف مؤقتًا."),
    CELEBRATING("بيحتفل", "احتفال محدود بإنجازك.")
}

/**
 * وضعية الرفيق ثنائي الأبعاد — بديل وضعيات الـ GLB الخمس على أندرويد.
 * كل وضعية تُترجم في [companionTransform] إلى تحويل Compose (إزاحة/
 * حجم/دوران)، لا إلى حركة GLB — فلا حركة مختلقة باسم غير موجود.
 */
enum class DesktopCompanionPose(
    val gltfName: String?,
    val durationMillis: Long,
    val loop: Boolean
) {
    IDLE("IDLE", 5_000L, true),
    ENCOURAGEMENT("ENCOURAGEMENT", 2_500L, false),
    ACHIEVEMENT("ACHIEVEMENT", 3_000L, false),
    THINKING("THINKING", 4_000L, true),
    DISABLED(null, 0L, false)
}

/**
 * مطابقة حالة الشخصية لأقرب وضعية — نفس قواعد أندرويد حرفيًا:
 * الاستماع والتحدث والخطأ والنوم بلا وضعية خاصة: خمول + مؤشر واجهة
 * نصي — لا حركة مختلقة. التنفيذ يُطابَق للتفكير، والنجاح والاحتفال
 * للإنجاز، والتشجيع للتشجيع.
 */
fun DesktopCharacterState.toCompanionPose(): DesktopCompanionPose = when (this) {
    DesktopCharacterState.IDLE -> DesktopCompanionPose.IDLE
    DesktopCharacterState.LISTENING -> DesktopCompanionPose.IDLE
    DesktopCharacterState.THINKING -> DesktopCompanionPose.THINKING
    DesktopCharacterState.SPEAKING -> DesktopCompanionPose.IDLE
    DesktopCharacterState.EXECUTING -> DesktopCompanionPose.THINKING
    DesktopCharacterState.SUCCESS -> DesktopCompanionPose.ACHIEVEMENT
    DesktopCharacterState.ENCOURAGING -> DesktopCompanionPose.ENCOURAGEMENT
    DesktopCharacterState.ERROR -> DesktopCompanionPose.IDLE
    DesktopCharacterState.SLEEPING -> DesktopCompanionPose.IDLE
    DesktopCharacterState.CELEBRATING -> DesktopCompanionPose.ACHIEVEMENT
}

/** حالة المحادثة على ويندوز — مشتقة من الرد الحقيقي للمحرك، لا من حدس. */
enum class DesktopConversationState { IDLE, THINKING, SUCCESS, ERROR, NEEDS_CONFIRMATION }

/**
 * مطابقة الرد الحقيقي إلى حالة محادثة:
 * - تأكيد معلّق → NEEDS_CONFIRMATION (بانتظار رد المستخدم).
 * - إجراءات منفذة (إضافة/إكمال/حذف/تسجيل/تركيز/فتح قسم) → SUCCESS.
 * - نص فشل صريح من المحرك («لم أجد…»، «تعذّر…») → ERROR.
 * - الباقي (قراءات، تحيات، «لم أفهم») → IDLE — ليست أخطاء.
 */
fun AssistantDesktopReply.toConversationState(): DesktopConversationState = when {
    pendingConfirmation != null -> DesktopConversationState.NEEDS_CONFIRMATION
    actions.isNotEmpty() -> DesktopConversationState.SUCCESS
    text.contains("لم أجد") || text.contains("تعذّر") -> DesktopConversationState.ERROR
    else -> DesktopConversationState.IDLE
}

/**
 * مطابقة حالة المحادثة إلى حالة الشخصية — نفس أندرويد:
 * التحدث (speaking حقيقي من متحكم الصوت منذ VOICE-REPLIES — true
 * فقط أثناء نطق فعلي، فلا يقطع نجاحًا ولا خطأً) يغلّب الخمول فقط؛
 * NEEDS_CONFIRMATION بانتظار رد المستخدم →
 * LISTENING؛ والخطأ يبقى خطأ حتى أثناء عرضه.
 */
fun DesktopConversationState.toCharacterState(speaking: Boolean = false): DesktopCharacterState = when (this) {
    DesktopConversationState.IDLE ->
        if (speaking) DesktopCharacterState.SPEAKING else DesktopCharacterState.IDLE
    DesktopConversationState.THINKING -> DesktopCharacterState.THINKING
    DesktopConversationState.SUCCESS -> DesktopCharacterState.SUCCESS
    DesktopConversationState.NEEDS_CONFIRMATION -> DesktopCharacterState.LISTENING
    DesktopConversationState.ERROR -> DesktopCharacterState.ERROR
}

// ------------------------------------------------------- متحكم حالة الشخصية

/** وجهة حركة الشخصية: طبقة رقيقة فوق المتحكم الخالص، تُختبَر ببديل يسجل الوضعيات. */
interface DesktopCharacterAnimationSink {
    val isEnabled: Boolean
    fun play(pose: DesktopCompanionPose)
}

/**
 * متحكم حالة الشخصية (خالص، بلا Compose): منقول من أندرويد
 * (CharacterStateController) بنفس القواعد حرفيًا — انظر تعليق الملف
 * الأندرويدي. الفرق الوحيد: الـ sink يستقبل [DesktopCompanionPose]
 * بدل حالة الـ GLB.
 */
class DesktopCharacterStateController(
    private val sink: DesktopCharacterAnimationSink,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
    motionLevel: DesktopCharacterMotionLevel = DesktopCharacterMotionLevel.MEDIUM
) {
    companion object {
        /** خمول 5 دقائق بلا حدث → نوم (على البطاقة فقط). */
        const val SLEEP_AFTER_MILLIS = 5 * 60 * 1_000L

        /** حركات المرة الواحدة — تُمنع في مستوى LOW. */
        val ONE_SHOT_STATES: Set<DesktopCharacterState> = setOf(
            DesktopCharacterState.SUCCESS,
            DesktopCharacterState.ENCOURAGING,
            DesktopCharacterState.CELEBRATING
        )
    }

    var motionLevel: DesktopCharacterMotionLevel = motionLevel
        set(value) {
            field = value
            // إيقاف الحركة أثناء حركة مرة واحدة: تُقطع الحركة فورًا وتعود للخمول.
            if (value == DesktopCharacterMotionLevel.OFF && current in ONE_SHOT_STATES) {
                current = DesktopCharacterState.IDLE
                lastActivityMillis = nowMillis()
                requestPose(DesktopCharacterState.IDLE)
            }
        }

    var current: DesktopCharacterState = DesktopCharacterState.IDLE
        private set

    var lastActivityMillis: Long = nowMillis()
        private set

    /** يطبّق حالة شخصية جديدة — بلا إعادة تشغيل لنفس الحالة، وبلا نجاح وهمي. */
    fun apply(state: DesktopCharacterState) {
        if (state == current) return
        lastActivityMillis = nowMillis()
        current = state
        requestPose(state)
    }

    /** يحوّل حالة المحادثة الحقيقية إلى حالة شخصية ويطبّقها. */
    fun applyConversationState(
        conversationState: DesktopConversationState,
        speaking: Boolean = false
    ) {
        apply(conversationState.toCharacterState(speaking))
    }

    /** فحص النوم الدوري — يستدعيه العارض كل ~30 ثانية أثناء ظهور الشخصية. */
    fun tick() {
        if (current == DesktopCharacterState.IDLE &&
            nowMillis() - lastActivityMillis >= SLEEP_AFTER_MILLIS
        ) {
            current = DesktopCharacterState.SLEEPING
            requestPose(DesktopCharacterState.SLEEPING)
        }
    }

    /** إيقاظ صريح (مثلًا عند ضغطة المستخدم على الشخصية النائمة). */
    fun wake() {
        if (current == DesktopCharacterState.SLEEPING) apply(DesktopCharacterState.IDLE)
    }

    /**
     * يبلّغها العارض بعد انتهاء حركة المرة الواحدة: الحالة المنطقية
     * تعود IDLE فقط إن كانت ما زالت هي تلك الحركة — فحدث أحدث (مثلًا
     * خطأ بعد نجاح) لا يُلغى بعودة متأخرة.
     */
    fun onReturnedToIdle() {
        if (current in ONE_SHOT_STATES) {
            current = DesktopCharacterState.IDLE
            lastActivityMillis = nowMillis()
        }
    }

    private fun requestPose(state: DesktopCharacterState) {
        if (!sink.isEnabled) return
        val target = state.toCompanionPose()
        val gated = if (motionLevel == DesktopCharacterMotionLevel.LOW && state in ONE_SHOT_STATES) {
            DesktopCompanionPose.IDLE
        } else {
            target
        }
        sink.play(gated)
    }
}

// ------------------------------------------------------------ سياسة العرض

/**
 * سياسة عرض الرفيق على ويندوز: متى تُعرض الصورة ثابتة بلا حركة؟
 * أي سبب واحد يكفي. لا يوجد 3D هنا أصلًا — فـ supported3D ليست
 * معاملًا: الرفيق ثنائي الأبعاد دائمًا، والسؤال الوحيد هو الحركة.
 */
object DesktopCharacterDisplayPolicy {

    fun shouldAnimate(
        companionEnabled: Boolean,
        motionLevel: DesktopCharacterMotionLevel,
        reduceMotion: Boolean,
        sleeping: Boolean,
        userPaused: Boolean
    ): Boolean {
        if (!companionEnabled) return false
        if (motionLevel == DesktopCharacterMotionLevel.OFF) return false
        if (reduceMotion) return false
        if (sleeping) return false
        if (userPaused) return false
        return true
    }

    /** الصورة الثابتة هي عكس المتحركة — نفس الشروط، بلا استثناء صامت. */
    fun shouldShowStatic(
        companionEnabled: Boolean,
        motionLevel: DesktopCharacterMotionLevel,
        reduceMotion: Boolean,
        sleeping: Boolean,
        userPaused: Boolean
    ): Boolean = !shouldAnimate(companionEnabled, motionLevel, reduceMotion, sleeping, userPaused)

    /** حركات المرة الواحدة مسموحة فقط في المستوى المتوسط وبلا تقليل حركة. */
    fun oneShotsAllowed(motionLevel: DesktopCharacterMotionLevel, reduceMotion: Boolean): Boolean =
        motionLevel == DesktopCharacterMotionLevel.MEDIUM && !reduceMotion
}

// ------------------------------------------------------------ تحويل الحركة

/**
 * تحويل Compose للرفيق في لحظة معينة — خالص وقابل للاختبار:
 * - [offsetXDp]/[offsetYDp]: إزاحة بالـ dp (التمايل والاهتزاز).
 * - [scale]: نبض الحجم (قفزة النجاح).
 * - [rotationDeg]: إمالة خفيفة أثناء التفكير.
 * - [alpha]: النوم يعتم الصورة قليلًا.
 *
 * القواعد:
 * - OFF → تحويل هوية (ثابت) مهما كانت الحالة.
 * - LOW → سعة الحركات المتكررة نصف، وحركات المرة الواحدة تُعامل
 *   كخمول (بلا قفزة مفاجئة).
 * - الحركات المتكررة دورية في [elapsedMillis] (التمايل جيب sin).
 * - حركات المرة الواحدة تُقاس بـ [oneShotElapsedMillis] من بدايتها
 *   (0..مدة الحركة)؛ بعد انتهائها يعود التحويل للخمول وعلى العارض
 *   استدعاء [DesktopCharacterStateController.onReturnedToIdle].
 */
data class CompanionTransform(
    val offsetXDp: Float = 0f,
    val offsetYDp: Float = 0f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val alpha: Float = 1f
) {
    companion object {
        val IDENTITY = CompanionTransform()
    }
}

fun companionTransform(
    state: DesktopCharacterState,
    motionLevel: DesktopCharacterMotionLevel,
    elapsedMillis: Long,
    oneShotElapsedMillis: Long? = null
): CompanionTransform {
    if (motionLevel == DesktopCharacterMotionLevel.OFF) return CompanionTransform.IDENTITY
    val amplitude = if (motionLevel == DesktopCharacterMotionLevel.LOW) 0.5f else 1f
    val loop = { periodMillis: Long, ampDp: Float ->
        (sin(2.0 * PI * (elapsedMillis % periodMillis).toDouble() / periodMillis) * ampDp * amplitude).toFloat()
    }
    return when (state) {
        DesktopCharacterState.IDLE ->
            CompanionTransform(offsetYDp = loop(2400L, 4f))
        DesktopCharacterState.LISTENING ->
            CompanionTransform(offsetYDp = loop(2400L, 2f), scale = 1.02f)
        DesktopCharacterState.THINKING, DesktopCharacterState.EXECUTING ->
            CompanionTransform(
                offsetYDp = loop(1200L, 3f),
                rotationDeg = (sin(2.0 * PI * (elapsedMillis % 1200L).toDouble() / 1200L) * 2.0 * amplitude).toFloat()
            )
        DesktopCharacterState.SPEAKING ->
            CompanionTransform(
                offsetYDp = loop(800L, 3f),
                scale = 1f + (sin(2.0 * PI * (elapsedMillis % 800L).toDouble() / 800L) * 0.02 * amplitude).toFloat()
            )
        DesktopCharacterState.SUCCESS, DesktopCharacterState.CELEBRATING -> {
            if (motionLevel == DesktopCharacterMotionLevel.LOW) {
                CompanionTransform(offsetYDp = loop(2400L, 4f))
            } else {
                val p = ((oneShotElapsedMillis ?: 0L).coerceIn(0L, 900L)) / 900.0
                val bounce = sin(PI * p).toFloat()
                CompanionTransform(offsetYDp = -14f * bounce, scale = 1f + 0.10f * bounce)
            }
        }
        DesktopCharacterState.ENCOURAGING -> {
            if (motionLevel == DesktopCharacterMotionLevel.LOW) {
                CompanionTransform(offsetYDp = loop(2400L, 4f))
            } else {
                val p = ((oneShotElapsedMillis ?: 0L).coerceIn(0L, 600L)) / 600.0
                val bounce = sin(PI * p).toFloat()
                CompanionTransform(offsetYDp = -8f * bounce, scale = 1f + 0.05f * bounce)
            }
        }
        DesktopCharacterState.ERROR -> {
            // اهتزاز أفقي قصير (600ms من دخول الخطأ) ثم ثبات — بلا احتفال أبدًا.
            val t = oneShotElapsedMillis ?: elapsedMillis
            if (t < 600L) {
                CompanionTransform(offsetXDp = (sin(2.0 * PI * t.toDouble() / 150.0) * 4.0 * amplitude).toFloat())
            } else {
                CompanionTransform.IDENTITY
            }
        }
        DesktopCharacterState.SLEEPING ->
            CompanionTransform(alpha = 0.7f)
    }
}

// ------------------------------------------------------------ تحميل الصور

private val companionBitmapCache = mutableMapOf<String, ImageBitmap?>()

/**
 * يحمّل PNG الرفيق من موارد سطح المكتب (classpath) ويحوّله إلى
 * ImageBitmap لـ Compose. يُخزَّن مؤقتًا لكل شكل. يعيد null إن غاب
 * الملف — وعلى الواجهة عرض نص بديل، لا كسر الشاشة.
 * الصور نفسها رندرات مرسومة من النموذج (لا صور فوتوغرافية ولا صورة
 * مستخدم إطلاقًا).
 */
fun loadCompanionBitmap(form: DesktopCharacterForm): ImageBitmap? {
    return companionBitmapCache.getOrPut(form.key) {
        runCatching {
            val stream = object {}.javaClass.classLoader
                ?.getResourceAsStream(form.resourcePath)
                ?: return@runCatching null
            val bytes = stream.use { it.readBytes() }
            SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
        }.getOrNull()
    }
}
