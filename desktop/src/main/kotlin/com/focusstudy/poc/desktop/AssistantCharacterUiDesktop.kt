package com.focusstudy.poc.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * واجهة الرفيق ثنائي الأبعاد المتحرك على ويندوز (المرحلة 6، v36).
 *
 * - [AnimatedCompanion]: الصورة (رندر PNG لنفس الشكل) مع تحويل Compose
 *   من [companionTransform]: تمايل متكرر + قفزة نجاح لمرة واحدة +
 *   اهتزاز خطأ. عند إيقاف الحركة / تقليلها / النوم / الإيقاف المؤقت
 *   تُعرض الصورة ثابتة — بلا كسر وبلا ادعاء 3D.
 * - [CharacterMiniViewDesktop]: الرفيق المصغّر في رأس المحادثة (52dp،
 *   خارج منطقة الإدخال، مع زر إيقاف/تشغيل مؤقت) — نفس موضع أندرويد.
 * - [AssistantCompanionCard]: بطاقة الرفيق على شاشة «اليوم» (البيت
 *   على ويندوز) بالحجم والسمة المختارين، مع النوم بعد 5 دقائق خمول.
 * - [CharacterSettingsScreenDesktop]: صفحة «شخصية المساعد»: معاينة
 *   حية + تجربة حالات + شكل + لون + حركة + حجم + استعادة افتراضي.
 *
 * الألوان: خلفيات وبطاقات من MaterialTheme (فاتح/داكن صحيحان)؛ لون
 * السمة المختار يُستخدم فقط لحلقة الرفيق وخلفية المعاينة — نفس قاعدة
 * أندرويد (اللون وحده ليس وسيلة التعبير عن الحالة أبدًا؛ الحالة لها
 * نص دائمًا تحت الصورة أو بجانبها).
 */

private class NoOpPoseSink : DesktopCharacterAnimationSink {
    override val isEnabled: Boolean = true
    override fun play(pose: DesktopCompanionPose) {}
}

/** دورة الحركة المتكررة بالمللي ثانية لكل حالة (للتمايل). */
private fun loopPeriodMillis(state: DesktopCharacterState): Int = when (state) {
    DesktopCharacterState.IDLE, DesktopCharacterState.LISTENING -> 2400
    DesktopCharacterState.THINKING, DesktopCharacterState.EXECUTING -> 1200
    DesktopCharacterState.SPEAKING -> 800
    else -> 2400
}

private fun oneShotDurationMillis(state: DesktopCharacterState): Int = when (state) {
    DesktopCharacterState.SUCCESS, DesktopCharacterState.CELEBRATING -> 900
    DesktopCharacterState.ENCOURAGING -> 600
    DesktopCharacterState.ERROR -> 600
    else -> 0
}

/**
 * الرفيق المتحرك: صورة PNG للشكل + تحويل Compose حسب الحالة.
 * [paused] إيقاف مؤقت من المستخدم (زر الرأس) — يعرض الصورة ثابتة.
 * [onReturnedToIdle] يُستدعى بعد انتهاء حركة المرة الواحدة.
 */
@Composable
fun AnimatedCompanion(
    settings: DesktopCharacterSettings,
    characterState: DesktopCharacterState,
    sizeDp: Dp,
    modifier: Modifier = Modifier,
    paused: Boolean = false,
    showStateLabel: Boolean = false,
    onReturnedToIdle: (() -> Unit)? = null
) {
    val sleeping = characterState == DesktopCharacterState.SLEEPING
    val animate = DesktopCharacterDisplayPolicy.shouldAnimate(
        companionEnabled = settings.companionEnabled,
        motionLevel = settings.motionLevel,
        reduceMotion = settings.reduceMotion,
        sleeping = sleeping,
        userPaused = paused
    )
    val bitmap = remember(settings.form) { loadCompanionBitmap(settings.form) }
    val accent = Color(settings.colorTheme.accentArgb)

    // التمايل المتكرر: طور 0..1 يعيد نفسه بدورة الحالة.
    val period = loopPeriodMillis(characterState)
    val infinite = rememberInfiniteTransition()
    val loopPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(period, easing = LinearEasing))
    )
    val loopElapsed = (loopPhase * period).toLong()

    // حركة المرة الواحدة (نجاح/تشجيع/خطأ): تقدّم 0..1 مرة واحدة،
    // ثم تُبلَّغ العودة للخمول.
    val oneShotDuration = oneShotDurationMillis(characterState)
    val oneShotProgress = remember { Animatable(0f) }
    val oneShotAllowed = animate &&
        settings.motionLevel == DesktopCharacterMotionLevel.MEDIUM &&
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
        companionTransform(characterState, settings.motionLevel, loopElapsed, oneShotElapsed)
    } else {
        CompanionTransform.IDENTITY.copy(
            alpha = if (sleeping) 0.7f else 1f
        )
    }
    val density = LocalDensity.current

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(sizeDp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.12f))
                .border(
                    width = if (characterState == DesktopCharacterState.IDLE) 1.dp else 2.dp,
                    color = if (characterState == DesktopCharacterState.IDLE) {
                        MaterialTheme.colorScheme.outline
                    } else {
                        accent
                    },
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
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
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        if (showStateLabel) {
            Text(
                characterState.label,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** الرفيق المصغّر في رأس المحادثة — 52dp خارج منطقة الإدخال، مع إيقاف مؤقت. */
@Composable
fun CharacterMiniViewDesktop(
    settings: DesktopCharacterSettings,
    characterState: DesktopCharacterState,
    modifier: Modifier = Modifier,
    onReturnedToIdle: (() -> Unit)? = null
) {
    var paused by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedCompanion(
            settings = settings,
            characterState = characterState,
            sizeDp = 52.dp,
            paused = paused,
            onReturnedToIdle = onReturnedToIdle
        )
        Spacer(Modifier.width(4.dp))
        TextButton(onClick = { paused = !paused }) {
            Text(if (paused) "تشغيل الحركة" else "إيقاف مؤقت")
        }
    }
}

/**
 * بطاقة الرفيق على شاشة «اليوم» (البيت على ويندوز): الحجم والسمة
 * المختاران، الحالة الحية، والنوم بعد 5 دقائق خمول (فحص كل 30 ثانية).
 * الضغطة على البطاقة توقظ الرفيق النائم وتفتح المحادثة.
 */
@Composable
fun AssistantCompanionCard(state: DesktopAppState) {
    val settings = state.characterSettings
    val controller = remember {
        DesktopCharacterStateController(NoOpPoseSink(), motionLevel = settings.motionLevel)
    }
    controller.motionLevel = settings.motionLevel
    var characterState by remember { mutableStateOf(controller.current) }
    fun applyCharacter(next: DesktopCharacterState) {
        controller.apply(next)
        characterState = controller.current
    }
    // فحص النوم الدوري — على البطاقة فقط (نفس أندرويد).
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            controller.tick()
            characterState = controller.current
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("منظم — رفيقك", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Text("رفيق ثنائي الأبعاد متحرك", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!settings.companionEnabled) {
                Text("الرفيق متوقف — فعّله من «شخصية المساعد» ليظهر هنا.", fontSize = 13.sp)
                OutlinedButton(onClick = { state.screen = Screen.Character }) { Text("شخصية المساعد") }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier.clickable {
                            controller.wake()
                            characterState = controller.current
                            state.screen = Screen.Assistant
                        }
                    ) {
                        AnimatedCompanion(
                            settings = settings,
                            characterState = characterState,
                            sizeDp = settings.size.homeDp.dp,
                            showStateLabel = true,
                            onReturnedToIdle = {
                                controller.onReturnedToIdle()
                                characterState = controller.current
                            }
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                        Text(
                            "الحالة الآن: ${characterState.label}",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(characterState.description, fontSize = 13.sp)
                        if (characterState == DesktopCharacterState.SLEEPING) {
                            Text("اضغط على الرفيق لإيقاظه.", fontSize = 12.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { state.screen = Screen.Assistant }) { Text("افتح المحادثة") }
                            OutlinedButton(onClick = { state.screen = Screen.Character }) { Text("شخصية المساعد") }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- صفحة الإعدادات

/** صفحة «شخصية المساعد»: معاينة حية + تجربة حالات + شكل + لون + حركة + حجم + استعادة افتراضي. */
@Composable
fun CharacterSettingsScreenDesktop(state: DesktopAppState) {
    val saved = state.characterSettings
    var draft by remember { mutableStateOf(saved) }
    val controller = remember {
        DesktopCharacterStateController(NoOpPoseSink(), motionLevel = draft.motionLevel)
    }
    controller.motionLevel = draft.motionLevel
    val accent = Color(draft.colorTheme.accentArgb)
    val motionOff = draft.motionLevel == DesktopCharacterMotionLevel.OFF
    var previewState by remember { mutableStateOf(controller.current) }
    fun applyPreview(next: DesktopCharacterState) {
        controller.apply(next)
        previewState = controller.current
    }

    // مغادرة الصفحة تعيد الشخصية للخمول — حالات التجربة لا تتسرب للرئيسية.
    DisposableEffect(Unit) {
        onDispose { controller.apply(DesktopCharacterState.IDLE) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { state.screen = Screen.Assistant }) { Text("رجوع") }
            Spacer(Modifier.width(8.dp))
            Text("شخصية المساعد", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("معاينة حية", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "شكل «${draft.form.label}» — ${draft.form.description}",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "رفيق ثنائي الأبعاد متحرك — ويندوز لا يعرض نموذجًا ثلاثي الأبعاد؛ " +
                                "الصور رندرات مرسومة من النموذج نفسه.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier.fillMaxWidth().height(200.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedCompanion(
                                settings = draft,
                                characterState = previewState,
                                sizeDp = 180.dp,
                                showStateLabel = true,
                                onReturnedToIdle = {
                                    controller.onReturnedToIdle()
                                    previewState = controller.current
                                }
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "الحالة الآن: ${previewState.label}",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!DesktopCharacterDisplayPolicy.shouldAnimate(
                                companionEnabled = draft.companionEnabled,
                                motionLevel = draft.motionLevel,
                                reduceMotion = draft.reduceMotion,
                                sleeping = false,
                                userPaused = false
                            )
                        ) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "المعاينة ثابتة — " + when {
                                    !draft.companionEnabled -> "الرفيق متوقف من الإعدادات."
                                    draft.reduceMotion -> "تقليل الحركة مفعّل، فتظهر الصورة الثابتة بدل الحركة."
                                    else -> "الحركة متوقفة من الإعدادات، فتظهر الصورة الثابتة."
                                },
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("جرّب الحالة:", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                DesktopCharacterState.IDLE to "خمول",
                                DesktopCharacterState.LISTENING to "استماع",
                                DesktopCharacterState.THINKING to "تفكير",
                                DesktopCharacterState.SUCCESS to "نجاح",
                                DesktopCharacterState.ENCOURAGING to "تشجيع"
                            ).forEach { (characterState, label) ->
                                FilterChip(
                                    selected = previewState == characterState,
                                    onClick = { applyPreview(characterState) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("إظهار الرفيق", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "إيقافه يخفي البطاقة والرأس المصغّر معًا.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = draft.companionEnabled,
                                onCheckedChange = { draft = draft.copy(companionEnabled = it) }
                            )
                        }
                    }
                }
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("شكل الروبوت", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "أربعة أشكال مختلفة فعلًا — نفس الحركات، سلويت مختلف.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        DesktopCharacterForm.ALL.forEach { form ->
                            val selected = draft.form == form
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { draft = draft.copy(form = form) }
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) accent else MaterialTheme.colorScheme.outline,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(form.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        form.description,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (selected) {
                                    Text("✓ محدد", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("السمة اللونية", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "تلوّن خلفية الشخصية وحلقة المؤشر — لا تغيّر الصورة نفسها.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            DesktopCharacterColorTheme.ALL.forEach { theme ->
                                val selected = draft.colorTheme == theme
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        modifier = Modifier.size(42.dp)
                                            .clip(CircleShape)
                                            .background(Color(theme.accentArgb))
                                            .border(
                                                width = if (selected) 3.dp else 0.dp,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                shape = CircleShape
                                            )
                                            .clickable { draft = draft.copy(colorTheme = theme) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) {
                                            Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        theme.label,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("الحركة", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "تشغيل الحركة — إيقافها يعرض الصورة الثابتة بدل الحركة.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = !motionOff,
                                onCheckedChange = { on ->
                                    draft = draft.copy(
                                        motionLevel = if (on) DesktopCharacterMotionLevel.MEDIUM
                                        else DesktopCharacterMotionLevel.OFF
                                    )
                                }
                            )
                        }
                        if (!motionOff) {
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    DesktopCharacterMotionLevel.LOW,
                                    DesktopCharacterMotionLevel.MEDIUM
                                ).forEach { level ->
                                    FilterChip(
                                        selected = draft.motionLevel == level,
                                        onClick = { draft = draft.copy(motionLevel = level) },
                                        label = { Text(level.label) }
                                    )
                                }
                            }
                            Text(
                                "منخفض: حركات هادئة متكررة فقط، بلا قفزات مفاجئة. متوسط: كل الحركات.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "تقليل الحركة — الصورة ثابتة دائمًا حتى مع تشغيل الحركة هنا.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = draft.reduceMotion,
                                onCheckedChange = { draft = draft.copy(reduceMotion = it) }
                            )
                        }
                    }
                }
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("حجم الشخصية", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "حجمها على بطاقة «اليوم» — لا يؤثر على المحادثة.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DesktopCharacterSize.ALL.forEach { size ->
                                FilterChip(
                                    selected = draft.size == size,
                                    onClick = { draft = draft.copy(size = size) },
                                    label = { Text(size.label) }
                                )
                            }
                        }
                    }
                }
            }
            item {
                TextButton(
                    onClick = { draft = DesktopCharacterSettings.DEFAULT },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("استعادة الإعدادات الافتراضية") }
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                state.saveCharacterSettings(draft)
                state.screen = Screen.Assistant
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) { Text("حفظ شخصية المساعد") }
    }
}
