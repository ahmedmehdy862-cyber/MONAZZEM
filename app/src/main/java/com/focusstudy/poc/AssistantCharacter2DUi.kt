package com.focusstudy.poc

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * واجهة البديل ثنائي الأبعاد للرفيق على أندرويد (v36 — احتياطي 3D).
 * منقول من ويندوز (المرحلة 6، AssistantCharacterUiDesktop.kt) بنفس
 * البنية والتحويلات، مع تكييف أندرويد فقط (Bitmap من assets عبر
 * CompanionNotificationIcon، وألوان FocusColors):
 *
 * - [AnimatedCompanion2D]: الصورة (رندر PNG لنفس الشكل) مع تحويل
 *   Compose من [characterTransform2D]: تمايل متكرر + قفزة نجاح لمرة
 *   واحدة + اهتزاز خطأ. عند إيقاف الحركة / تقليلها / النوم / الإيقاف
 *   المؤقت تُعرض الصورة ثابتة — بلا كسر وبلا ادعاء 3D.
 * - [CharacterMiniView2D]: الرفيق المصغّر في رأس المحادثة (52dp،
 *   خارج منطقة الإدخال، مع زر إيقاف/تشغيل مؤقت) — نفس موضع 3D.
 * - [CompanionCharacterView]: نقطة التبديل الوحيدة: البوابة
 *   [CharacterRendererGate] تقرر العارض (3D أو 2D)، ونفس متحكم
 *   الحالة [CharacterStateController] يقود الاثنين — فلا عرضان
 *   مختلفان للحالة أبدًا.
 *
 * الألوان: خلفية دائرية بلون السمة المختارة (12% شفافية) + حلقة
 * بلون السمة عند أي حالة غير الخمول؛ اللون وحده ليس وسيلة التعبير
 * عن الحالة أبدًا — الحالة لها نص دائمًا تحت الصورة أو بجانبها.
 * فاتح/داكن صحيحان عبر FocusColors (بلا ألوان مكتوبة يدويًا).
 */

/**
 * الرفيق المتحرك ثنائي الأبعاد: صورة PNG للشكل + تحويل Compose حسب الحالة.
 * [paused] إيقاف مؤقت من المستخدم (زر الرأس) — يعرض الصورة ثابتة.
 * [onReturnedToIdle] يُستدعى بعد انتهاء حركة المرة الواحدة.
 */
@Composable
internal fun AnimatedCompanion2D(
    settings: CharacterSettings,
    characterState: CharacterState,
    sizeDp: Dp,
    modifier: Modifier = Modifier,
    paused: Boolean = false,
    showStateLabel: Boolean = false,
    /** تقليل الحركة من إعدادات التطبيق (FocusPreferences.reduceMotion) — يعرض الصورة ثابتة. */
    reduceMotion: Boolean = false,
    onReturnedToIdle: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val systemReduceMotion = remember { isSystemReduceMotion(context) }
    val sleeping = characterState == CharacterState.SLEEPING
    val animate = CharacterAnimationPolicy2D.shouldAnimate(
        companionEnabled = true,
        animationsEnabled = true,
        motionLevel = settings.motionLevel,
        reduceMotion = reduceMotion,
        systemReduceMotion = systemReduceMotion,
        sleeping = sleeping,
        userPaused = paused
    )
    val bitmap = remember(settings.form) {
        CompanionNotificationIcon.decode(context, settings.form.fallbackAssetPath, maxPx = 512)
    }
    val accent = Color(settings.colorTheme.accentArgb)

    // التمايل المتكرر: طور 0..1 يعيد نفسه بدورة الحالة.
    val period = loopPeriodMillis2D(characterState)
    val infinite = rememberInfiniteTransition()
    val loopPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(period, easing = LinearEasing))
    )
    val loopElapsed = (loopPhase * period).toLong()

    // حركة المرة الواحدة (نجاح/تشجيع/خطأ): تقدّم 0..1 مرة واحدة،
    // ثم تُبلَّغ العودة للخمول.
    val oneShotDuration = oneShotDurationMillis2D(characterState)
    val oneShotProgress = remember { Animatable(0f) }
    val oneShotAllowed = animate &&
        settings.motionLevel == CharacterMotionLevel.MEDIUM &&
        oneShotDuration > 0
    LaunchedEffect(characterState, settings.motionLevel) {
        if (oneShotAllowed) {
            oneShotProgress.snapTo(0f)
            oneShotProgress.animateTo(1f, tween(oneShotDuration, easing = LinearEasing))
            onReturnedToIdle?.invoke()
        } else {
            oneShotProgress.snapTo(0f)
        }
    }
    val oneShotElapsed = if (oneShotDuration > 0) {
        (oneShotProgress.value * oneShotDuration).toLong()
    } else {
        null
    }

    val transform = if (animate) {
        characterTransform2D(characterState, settings.motionLevel, loopElapsed, oneShotElapsed)
    } else {
        CompanionTransform2D.IDENTITY.copy(
            alpha = if (sleeping) 0.7f else 1f
        )
    }
    val density = LocalDensity.current

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(sizeDp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.12f))
                .border(
                    width = if (characterState == CharacterState.IDLE) 1.dp else 2.dp,
                    color = if (characterState == CharacterState.IDLE) {
                        FocusColors.Outline
                    } else {
                        accent
                    },
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "الرفيق منظم — ${settings.form.label} — ${characterState.label}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(sizeDp)
                        .offset {
                            with(density) {
                                IntOffset(
                                    transform.offsetXDp.dp.roundToPx(),
                                    transform.offsetYDp.dp.roundToPx()
                                )
                            }
                        }
                        .graphicsLayer(
                            scaleX = transform.scale,
                            scaleY = transform.scale,
                            rotationZ = transform.rotationDeg,
                            alpha = transform.alpha
                        )
                )
            } else {
                Text(
                    "منظم",
                    style = MaterialTheme.typography.bodyMedium,
                    color = FocusColors.TextPrimary
                )
            }
        }
        if (showStateLabel) {
            Spacer(Modifier.size(4.dp))
            Text(
                characterState.label,
                style = MaterialTheme.typography.bodySmall,
                color = FocusColors.TextSecondary
            )
        }
    }
}

/** الرفيق المصغّر ثنائي الأبعاد في رأس المحادثة — 52dp خارج منطقة الإدخال، مع إيقاف مؤقت. */
@Composable
internal fun CharacterMiniView2D(
    characterSettings: CharacterSettings,
    characterState: CharacterState,
    modifier: Modifier = Modifier,
    onReturnedToIdle: (() -> Unit)? = null
) {
    var paused by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedCompanion2D(
            settings = characterSettings,
            characterState = characterState,
            sizeDp = 52.dp,
            paused = paused,
            onReturnedToIdle = onReturnedToIdle
        )
        IconButton(
            onClick = { paused = !paused },
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                contentDescription = if (paused) "تشغيل حركة الشخصية" else "إيقاف حركة الشخصية مؤقتًا",
                tint = FocusColors.TextSecondary
            )
        }
    }
}

/**
 * العارض الموحّد للرفيق — نقطة التبديل الوحيدة بين 3D و2D.
 *
 * - البوابة [CharacterRendererGate] تقرر العارض من قدرة الجهاز +
 *   فشل الرندر + إعدادات الحركة — تلقائيًا، بلا إعادة بناء.
 * - 3D: يُركَّب [MONAZZEMCompanionView] كما كان تمامًا (نفس المعاملات
 *   والسلوك) — لا يُمسّ مسار 3D.
 * - 2D: يُركَّب [AnimatedCompanion2D] لنفس الشكل المختار، ويقوده
 *   نفس [CharacterStateController] (عبر [CharacterStateController.stateFlow])
 *   — فالحالة المعروضة واحدة في العارضين.
 * - لا يُركَّب SceneView أصلًا عندما تقرر البوابة 2D: على جهاز لا
 *   يستطيع ربط شيدر Filament لا يُنشأ سطح 3D من الأساس.
 * - تقليل الحركة / إيقافها / النوم / الإيقاف المؤقت → الصورة الثابتة
 *   لنفس الشكل في العارضين معًا (العارض 3D يفعل ذلك داخليًا، والعارض
 *   2D عبر [CharacterAnimationPolicy2D]).
 *
 * ملاحظة عن `reduceMotion` هنا: العارض 2D يحسب shouldAnimate كاملًا
 * من المعاملات (بما فيها reduceMotion من التطبيق وتقليل حركة النظام)؛
 * فتُمرَّر `reduceMotion` من التطبيق، ويُقرأ تقليل حركة النظام داخليًا.
 */
@Composable
internal fun CompanionCharacterView(
    controller: CompanionController?,
    host: Companion3DHost?,
    characterController: CharacterStateController?,
    settings: CharacterSettings,
    enabled: Boolean,
    animationsEnabled: Boolean,
    reduceMotion: Boolean,
    sizeDp: Dp,
    modifier: Modifier = Modifier,
    showStateLabel: Boolean = false,
    paused: Boolean = false,
    onReturnedToIdle: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val systemReduceMotion = remember { isSystemReduceMotion(context) }
    val characterState by (characterController?.stateFlow
        ?: remember { MutableStateFlow(CharacterState.IDLE) }).collectAsState()

    val env = CharacterRenderEnvironment(
        supported3D = host?.supported ?: false,
        renderFailed = host?.loadFailed ?: false,
        companionEnabled = enabled,
        animationsEnabled = animationsEnabled,
        motionLevel = settings.motionLevel,
        reduceMotion = reduceMotion,
        systemReduceMotion = systemReduceMotion
    )
    val renderer = CharacterRendererGate.decide(env)

    if (renderer == CharacterRenderer.THREE_D && controller != null && host != null) {
        MONAZZEMCompanionView(
            controller = controller,
            host = host,
            modifier = modifier.then(Modifier.size(sizeDp)),
            enabled = enabled,
            animationsEnabled = animationsEnabled &&
                settings.motionLevel != CharacterMotionLevel.OFF &&
                !reduceMotion && !systemReduceMotion,
            form = settings.form,
            theme = settings.colorTheme,
            paused = paused,
            onReturnedToIdle = onReturnedToIdle
        )
    } else {
        // البديل 2D: نفس المكوّن يعرض الصورة الثابتة عند إيقاف الحركة
        // من أي سبب (تحويل هوية) — بلا مسار عرض ثالث.
        AnimatedCompanion2D(
            settings = settings,
            characterState = characterState,
            sizeDp = sizeDp,
            modifier = modifier,
            paused = paused,
            showStateLabel = showStateLabel,
            reduceMotion = reduceMotion,
            onReturnedToIdle = onReturnedToIdle
        )
    }
}
