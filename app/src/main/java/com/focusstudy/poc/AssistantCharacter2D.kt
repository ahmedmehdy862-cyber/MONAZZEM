package com.focusstudy.poc

import kotlin.math.PI
import kotlin.math.sin

/**
 * البديل ثنائي الأبعاد للرفيق على أندرويد (v36 — احتياطي 3D،
 * «لو المساعد الشخصي بالشكل 3d مش ناجح شوف بديل»، أحمد 2026-11-30).
 *
 * Kotlin نقي بلا Android وبلا شبكة وبلا جدول جديد — نفس نهج ويندوز
 * (المرحلة 6، D-A: AssistantCharacterDesktop.kt):
 * - نفس آلة الحالات [CharacterStateController] ونفس الحالات العشر —
 *   لا آلة حالات ثانية، ولا نسخة من المنطق.
 * - نفس الأشكال الثلاثة (+ الأساسي) كفن ثنائي الأبعاد: الصور هي
 *   رندرات PNG (512×512 RGBA) لنفس الشكل من
 *   app/src/main/assets/companion/fallback/ — لا فن جديد ولا صور
 *   فوتوغرافية ولا صورة مستخدم إطلاقًا.
 * - نفس تحويلات الحركة (تمايل/إمالة/نبض/قفزة/اهتزاز/خفت نوم) بنفس
 *   الأرقام حرفيًا، لتتطابق حركتا أندرويد وويندوز.
 *
 * الفصل الصريح (قرار البوابة):
 * - الشكل (Compact/Orbital/Droid/الأساسي) اختيار المستخدم في
 *   الإعدادات — لا يؤثر في البوابة أبدًا.
 * - العارض (3D مقابل 2D) قرار البوابة [CharacterRendererGate] وحده:
 *   3D حيث يُرسم فعلًا، و2D حيث لا يُرسم (جهاز ضعيف، فشل تحميل/
 *   رندر، تقليل حركة) — تلقائيًا، بلا إعادة بناء وبلا إعداد جديد
 *   من المستخدم. مسار 3D لا يُزال؛ والتبديل لا يعطّل شيئًا.
 * - الحركة نفسها قرار سياسة منفصل [CharacterAnimationPolicy2D]:
 *   إيقاف الحركة / تقليلها → الصورة الثابتة لنفس الشكل (نفس قواعد
 *   المرحلتين 5 و6)، سواء كان العارض 3D أو 2D.
 *
 * حدود صريحة (نفس ويندوز):
 * - لا Lip Sync: التحدث تمايل بصري فقط أثناء عرض الرد، ويُقال كذلك.
 * - لا رمشة عين: الصورة رندر ثابت واحد لكل شكل؛ الحركة تحويلات
 *   (إزاحة/حجم/دوران/شفافية) فقط، بلا طبقات وجه إضافية مختلقة.
 * - النوم (SLEEPING) خمول بعد 5 دقائق بلا نشاط على البطاقة فقط؛
 *   يعرض الصورة ثابتة معتمة قليلًا، ويستيقظ على أي حدث جديد.
 */

/** عارض الشخصية: ثلاثي الأبعاد (SceneView/Filament) أو ثنائي الأبعاد متحرك (Compose + PNG). */
enum class CharacterRenderer(val label: String) {
    THREE_D("ثلاثي الأبعاد"),
    TWO_D("ثنائي الأبعاد متحرك")
}

/**
 * مدخلات قرار البوابة — كلها حقائق عن الجهاز/الإعدادات، لا عن الشكل:
 * الشكل ليس مدخلًا هنا عمدًا (اختيار المستخدم مستقل عن العارض).
 */
data class CharacterRenderEnvironment(
    /** نتيجة فحص قدرة EGL (CompanionCapability) — false على SwiftShader/حد uniforms منخفض. */
    val supported3D: Boolean,
    /** فشل تحميل النموذج أو انتهت مهلته (Companion3DHost.loadFailed) — فشل رندر، لا ضعف جهاز. */
    val renderFailed: Boolean,
    /** إظهار الرفيق أصلًا (preferences.companion3dEnabled). */
    val companionEnabled: Boolean,
    /** تشغيل حركات الرفيق (preferences.companion3dAnimationsEnabled). */
    val animationsEnabled: Boolean,
    val motionLevel: CharacterMotionLevel,
    /** تقليل الحركة من إعدادات التطبيق. */
    val reduceMotion: Boolean,
    /** تقليل الحركة من النظام (مقياس مدة الرسوم المتحركة = صفر). */
    val systemReduceMotion: Boolean
)

/**
 * بوابة العارض: 3D فقط عندما يكون العرض ثلاثي الأبعاد ممكنًا
 * وفعليًا متحركًا؛ أي سبب واحد يكفي للبديل ثنائي الأبعاد:
 * - جهاز لا يدعم 3D (فحص القدرة فشل) → 2D.
 * - تحميل/رندر النموذج فشل → 2D (يُبدَّل تلقائيًا عند الفشل، بلا إعادة بناء).
 * - الرفيق متوقف، أو حركاته متوقفة، أو مستوى الحركة «إيقاف» → 2D
 *   (والعرض حينها صورة ثابتة بقرار سياسة الحركة — نفس البكسلات).
 * - تقليل الحركة (من التطبيق أو النظام) → 2D (والعرض صورة ثابتة).
 * النوم والإيقاف المؤقت حالتان عابرتان، لا قرارا عارض — لا يدخلان
 * هنا؛ سياسة الحركة توقف التحريك حينها دون تغيير العارض.
 */
object CharacterRendererGate {

    fun decide(env: CharacterRenderEnvironment): CharacterRenderer {
        if (!env.supported3D) return CharacterRenderer.TWO_D
        if (env.renderFailed) return CharacterRenderer.TWO_D
        if (!env.companionEnabled) return CharacterRenderer.TWO_D
        if (!env.animationsEnabled) return CharacterRenderer.TWO_D
        if (env.motionLevel == CharacterMotionLevel.OFF) return CharacterRenderer.TWO_D
        if (env.reduceMotion || env.systemReduceMotion) return CharacterRenderer.TWO_D
        return CharacterRenderer.THREE_D
    }

    fun is3D(env: CharacterRenderEnvironment): Boolean =
        decide(env) == CharacterRenderer.THREE_D
}

/**
 * سياسة تحريك الرفيق ثنائي الأبعاد — نفس ويندوز حرفيًا
 * (DesktopCharacterDisplayPolicy): متى تُعرض الصورة ثابتة بلا حركة؟
 * أي سبب واحد يكفي. «الثابت» هنا صورة نفس الشكل، لا الشكل الأساسي.
 */
object CharacterAnimationPolicy2D {

    fun shouldAnimate(
        companionEnabled: Boolean,
        animationsEnabled: Boolean,
        motionLevel: CharacterMotionLevel,
        reduceMotion: Boolean,
        systemReduceMotion: Boolean,
        sleeping: Boolean,
        userPaused: Boolean
    ): Boolean {
        if (!companionEnabled) return false
        if (!animationsEnabled) return false
        if (motionLevel == CharacterMotionLevel.OFF) return false
        if (reduceMotion) return false
        if (systemReduceMotion) return false
        if (sleeping) return false
        if (userPaused) return false
        return true
    }

    /** حركات المرة الواحدة مسموحة فقط في المستوى المتوسط وبلا تقليل حركة. */
    fun oneShotsAllowed(
        motionLevel: CharacterMotionLevel,
        reduceMotion: Boolean,
        systemReduceMotion: Boolean
    ): Boolean =
        motionLevel == CharacterMotionLevel.MEDIUM && !reduceMotion && !systemReduceMotion
}

// ------------------------------------------------------------ تحويل الحركة

/**
 * تحويل Compose للرفيق في لحظة معينة — خالص وقابل للاختبار، منقول
 * من ويندوز (companionTransform) بنفس الأرقام حرفيًا:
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
 *   استدعاء [CharacterStateController.onReturnedToIdle].
 */
data class CompanionTransform2D(
    val offsetXDp: Float = 0f,
    val offsetYDp: Float = 0f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val alpha: Float = 1f
) {
    companion object {
        val IDENTITY = CompanionTransform2D()
    }
}

/** دورة الحركة المتكررة بالمللي ثانية لكل حالة (للتمايل). */
fun loopPeriodMillis2D(state: CharacterState): Int = when (state) {
    CharacterState.IDLE, CharacterState.LISTENING -> 2400
    CharacterState.THINKING, CharacterState.EXECUTING -> 1200
    CharacterState.SPEAKING -> 800
    else -> 2400
}

/** مدة حركة المرة الواحدة بالمللي ثانية لكل حالة (0 = بلا حركة مرة واحدة). */
fun oneShotDurationMillis2D(state: CharacterState): Int = when (state) {
    CharacterState.SUCCESS, CharacterState.CELEBRATING -> 900
    CharacterState.ENCOURAGING -> 600
    CharacterState.ERROR -> 600
    else -> 0
}

fun characterTransform2D(
    state: CharacterState,
    motionLevel: CharacterMotionLevel,
    elapsedMillis: Long,
    oneShotElapsedMillis: Long? = null
): CompanionTransform2D {
    if (motionLevel == CharacterMotionLevel.OFF) return CompanionTransform2D.IDENTITY
    val amplitude = if (motionLevel == CharacterMotionLevel.LOW) 0.5f else 1f
    val loop = { periodMillis: Long, ampDp: Float ->
        (sin(2.0 * PI * (elapsedMillis % periodMillis).toDouble() / periodMillis) * ampDp * amplitude).toFloat()
    }
    return when (state) {
        CharacterState.IDLE ->
            CompanionTransform2D(offsetYDp = loop(2400L, 4f))
        CharacterState.LISTENING ->
            CompanionTransform2D(offsetYDp = loop(2400L, 2f), scale = 1.02f)
        CharacterState.THINKING, CharacterState.EXECUTING ->
            CompanionTransform2D(
                offsetYDp = loop(1200L, 3f),
                rotationDeg = (sin(2.0 * PI * (elapsedMillis % 1200L).toDouble() / 1200L) * 2.0 * amplitude).toFloat()
            )
        CharacterState.SPEAKING ->
            CompanionTransform2D(
                offsetYDp = loop(800L, 3f),
                scale = 1f + (sin(2.0 * PI * (elapsedMillis % 800L).toDouble() / 800L) * 0.02 * amplitude).toFloat()
            )
        CharacterState.SUCCESS, CharacterState.CELEBRATING -> {
            if (motionLevel == CharacterMotionLevel.LOW) {
                CompanionTransform2D(offsetYDp = loop(2400L, 4f))
            } else {
                val p = ((oneShotElapsedMillis ?: 0L).coerceIn(0L, 900L)) / 900.0
                val bounce = sin(PI * p).toFloat()
                CompanionTransform2D(offsetYDp = -14f * bounce, scale = 1f + 0.10f * bounce)
            }
        }
        CharacterState.ENCOURAGING -> {
            if (motionLevel == CharacterMotionLevel.LOW) {
                CompanionTransform2D(offsetYDp = loop(2400L, 4f))
            } else {
                val p = ((oneShotElapsedMillis ?: 0L).coerceIn(0L, 600L)) / 600.0
                val bounce = sin(PI * p).toFloat()
                CompanionTransform2D(offsetYDp = -8f * bounce, scale = 1f + 0.05f * bounce)
            }
        }
        CharacterState.ERROR -> {
            // اهتزاز أفقي قصير (600ms من دخول الخطأ) ثم ثبات — بلا احتفال أبدًا.
            val t = oneShotElapsedMillis ?: elapsedMillis
            if (t < 600L) {
                CompanionTransform2D(offsetXDp = (sin(2.0 * PI * t.toDouble() / 150.0) * 4.0 * amplitude).toFloat())
            } else {
                CompanionTransform2D.IDENTITY
            }
        }
        CharacterState.SLEEPING ->
            CompanionTransform2D(alpha = 0.7f)
    }
}
