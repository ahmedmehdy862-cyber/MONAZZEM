package com.focusstudy.poc

import android.content.Context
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * المرحلة 5 (v36) — صفحة «شخصية المساعد» + جسور الإعدادات والحالات.
 *
 * الجسور هنا (تحويلات الإعدادات، مطابقة حالة المحادثة، تقليل حركة
 * النظام) خالصة منطقيًا؛ الواجهة نفسها Compose عادي فوق نظام الإعدادات
 * الحالي (AssistantStore — تفضيلات مشفّرة، بلا جدول جديد).
 *
 * قواعد الصفحة:
 * - المعاينة حية: اختيار شكل يبدأ تحميل الـ GLB الخاص به في المالك
 *   المشترك فورًا (ملف محلي < ثانية عادةً)؛ أثناء التحميل تظهر الصورة
 *   الثابتة لنفس الشكل. الحفظ فقط هو ما يكتب الاختيار في الإعدادات.
 * - الرجوع بلا حفظ لا يغيّر شيئًا محفوظًا: الجذر يعيد تحميل الشكل
 *   المحفوظ عند تغيير المسار (الحارس في AppRoot يقارن الشكل المحمَّل
 *   بالمحفوظ فلا إعادة تحميل بلا داعٍ).
 * - تجربة الحالات أزرار عرض حقيقية تقود المتحكم نفسه؛ مغادرة الصفحة
 *   تعيد الشخصية للخمول فلا تتسرب حالة تجريبية إلى الرئيسية.
 * - لا أصوات تلقائية أبدًا؛ ولا حركة عند تقليل الحركة أو إيقافها.
 */

/** يقرأ إعدادات الشخصية من حقول المرحلة 1 في [AssistantSettings] (بلا جدول جديد). */
fun AssistantSettings.toCharacterSettings(): CharacterSettings =
    CharacterSettings.fromKeys(characterForm, characterColor, characterMotionLevel, characterSize)

/** يكتب إعدادات الشخصية في نسخة جديدة من [AssistantSettings] — باقي الحقول بلا تغيير. */
fun CharacterSettings.toAssistantSettings(base: AssistantSettings): AssistantSettings =
    base.copy(
        characterForm = form.key,
        characterColor = colorTheme.key,
        characterMotionLevel = motionLevel.key,
        characterSize = size.key
    )

/**
 * مطابقة حالة المحادثة الحقيقية إلى حالة الشخصية.
 * - التحدث يغلّب الخمول فقط (والحالة دون اتصال): الرد المنطوق بعد نجاح
 *   لا يقطع حركة الاحتفال، والخطأ يبقى خطأ أثناء نطقه.
 * - NEEDS_CONFIRMATION بانتظار رد المستخدم → LISTENING.
 * - OFFLINE ليست خطأ: المحرك محلي ويعمل → IDLE.
 */
fun AssistantConversationState.toCharacterState(speaking: Boolean): CharacterState = when (this) {
    AssistantConversationState.IDLE ->
        if (speaking) CharacterState.SPEAKING else CharacterState.IDLE
    AssistantConversationState.LISTENING -> CharacterState.LISTENING
    AssistantConversationState.THINKING -> CharacterState.THINKING
    AssistantConversationState.EXECUTING -> CharacterState.EXECUTING
    AssistantConversationState.SUCCESS -> CharacterState.SUCCESS
    AssistantConversationState.NEEDS_CONFIRMATION -> CharacterState.LISTENING
    AssistantConversationState.ERROR -> CharacterState.ERROR
    AssistantConversationState.OFFLINE ->
        if (speaking) CharacterState.SPEAKING else CharacterState.IDLE
}

/**
 * تقليل الحركة من نظام أندرويد: مقياس مدة الرسوم المتحركة = صفر (إعداد
 * «إزالة الرسوم المتحركة» في خيارات المطوّر) يعني بلا حركة. وكيل عن
 * إعداد تقليل الحركة في النظام، لا إشارة مثالية — يُوثَّق كذلك.
 */
fun isSystemReduceMotion(context: Context): Boolean = runCatching {
    android.provider.Settings.Global.getFloat(
        context.contentResolver,
        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
    ) == 0f
}.getOrDefault(false)

/** صفحة «شخصية المساعد»: معاينة حية + شكل + لون + حركة + حجم + استعادة افتراضي. */
@Composable
internal fun CharacterSettingsScreen(
    initial: AssistantSettings,
    onBack: () -> Unit,
    onSave: (AssistantSettings) -> Unit,
    companionController: CompanionController? = null,
    companion3DHost: Companion3DHost? = null,
    characterController: CharacterStateController? = null,
    companionEnabled: Boolean = true,
    animationsEnabled: Boolean = true,
    reduceMotion: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf(initial.toCharacterSettings()) }
    val systemReduceMotion = remember { isSystemReduceMotion(context) }
    // v36 — البديل 2D: العارض الفعلي للمعاينة تقرره البوابة من مسودة
    // الإعدادات (قدرة الجهاز + فشل الرندر + إعدادات الحركة)؛ والنص
    // تحت المعاينة يقول العارض صراحة (3D / 2D متحرك / ثابت).
    val previewEnv = CharacterRenderEnvironment(
        supported3D = companion3DHost?.supported ?: false,
        renderFailed = companion3DHost?.loadFailed ?: false,
        companionEnabled = companionEnabled,
        animationsEnabled = animationsEnabled,
        motionLevel = draft.motionLevel,
        reduceMotion = reduceMotion,
        systemReduceMotion = systemReduceMotion
    )
    val previewRenderer = CharacterRendererGate.decide(previewEnv)
    val previewAnimate = CharacterAnimationPolicy2D.shouldAnimate(
        companionEnabled = companionEnabled,
        animationsEnabled = animationsEnabled,
        motionLevel = draft.motionLevel,
        reduceMotion = reduceMotion,
        systemReduceMotion = systemReduceMotion,
        sleeping = false,
        userPaused = false
    )
    val showStatic = previewRenderer == CharacterRenderer.TWO_D && !previewAnimate
    // الحالة المعروضة في المعاينة — تُراقَب فتتحدث التسمية وأزرار
    // التجربة لحظيًا عند كل انتقال (بلا انتظار إعادة رسم أخرى).
    val previewCharacterState by (characterController?.stateFlow
        ?: remember { MutableStateFlow(CharacterState.IDLE) }).collectAsState()
    val motionOff = draft.motionLevel == CharacterMotionLevel.OFF

    /** اختيار شكل: يحدّث المسودة ويبدأ تحميل الـ GLB للمعاينة الحية فورًا. */
    fun pickForm(form: CharacterForm) {
        if (draft.form == form) return
        draft = draft.copy(form = form)
        val host = companion3DHost
        // v36 — البديل 2D: لا تحميل GLB عندما تقرر البوابة 2D (جهاز
        // ضعيف / تقليل حركة / حركة متوقفة)؛ المعاينة تستخدم PNG الشكل.
        // عند إعادة تفعيل الحركة يحمّل الجذر الشكل المحفوظ (الحارس في
        // AppRoot) — فلا نموذج مفقود عند العودة إلى 3D.
        if (host != null && host.supported && companionEnabled && animationsEnabled &&
            draft.motionLevel != CharacterMotionLevel.OFF &&
            !reduceMotion && !systemReduceMotion
        ) {
            scope.launch { host.loadModel(form) }
        }
    }

    // مغادرة الصفحة تعيد الشخصية للخمول — حالات التجربة لا تتسرب للرئيسية.
    DisposableEffect(Unit) {
        onDispose { characterController?.apply(CharacterState.IDLE) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("رجوع") }
            Spacer(Modifier.width(8.dp))
            Text(
                "شخصية المساعد",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
                    shape = RoundedCornerShape(FocusSpacing.radiusCard)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            "معاينة حية",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = FocusColors.TextPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "شكل «${draft.form.label}» — ${draft.form.description}",
                            style = MaterialTheme.typography.bodySmall,
                            color = FocusColors.TextSecondary
                        )
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier.fillMaxWidth().height(200.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (companionController != null && companion3DHost != null) {
                                // v36 — البديل 2D: نفس العارض الموحّد في
                                // الرئيسية والمحادثة — البوابة تقرر 3D أو 2D.
                                CompanionCharacterView(
                                    controller = companionController,
                                    host = companion3DHost,
                                    characterController = characterController,
                                    settings = draft,
                                    enabled = companionEnabled,
                                    animationsEnabled = animationsEnabled,
                                    reduceMotion = reduceMotion,
                                    sizeDp = 180.dp,
                                    showStateLabel = true,
                                    onReturnedToIdle = characterController?.let { { it.onReturnedToIdle() } }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "الحالة الآن: ${previewCharacterState.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = FocusColors.TextSecondary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "العرض الآن: " + when {
                                previewRenderer == CharacterRenderer.THREE_D -> "ثلاثي الأبعاد"
                                previewAnimate -> "ثنائي الأبعاد متحرك — " + if (companion3DHost?.loadFailed == true) {
                                    "تعذّر تحميل النموذج ثلاثي الأبعاد، فتظهر الشخصية ثنائية الأبعاد المتحركة لنفس الشكل."
                                } else {
                                    "الجهاز لا يدعم العرض ثلاثي الأبعاد، فتظهر الشخصية ثنائية الأبعاد المتحركة لنفس الشكل."
                                }
                                else -> "صورة ثابتة"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = FocusColors.TextSecondary
                        )
                        if (showStatic) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "المعاينة ثابتة على هذا الجهاز — " +
                                    if (companion3DHost?.supported == false) {
                                        "الجهاز لا يدعم العرض ثلاثي الأبعاد، فتظهر الصورة الثابتة لنفس الشكل."
                                    } else if (reduceMotion || systemReduceMotion) {
                                        "تقليل الحركة مفعّل، فتظهر الصورة الثابتة بدل الحركة."
                                    } else {
                                        "الحركة متوقفة من الإعدادات، فتظهر الصورة الثابتة."
                                    },
                                style = MaterialTheme.typography.bodySmall,
                                color = FocusColors.TextSecondary
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "جرّب الحالة:",
                            style = MaterialTheme.typography.labelMedium,
                            color = FocusColors.TextSecondary
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                CharacterState.IDLE to "خمول",
                                CharacterState.LISTENING to "استماع",
                                CharacterState.THINKING to "تفكير",
                                CharacterState.SUCCESS to "نجاح",
                                CharacterState.ENCOURAGING to "تشجيع"
                            ).forEach { (state, label) ->
                                FilterChip(
                                    selected = previewCharacterState == state,
                                    onClick = { characterController?.apply(state) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
                    shape = RoundedCornerShape(FocusSpacing.radiusCard)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            "شكل الروبوت",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = FocusColors.TextPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "ثلاثة أشكال مختلفة فعلًا — نفس الحركات، سلويت مختلف.",
                            style = MaterialTheme.typography.bodySmall,
                            color = FocusColors.TextSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        CharacterForm.ALL.forEach { form ->
                            val selected = draft.form == form
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { pickForm(form) }
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) Color(draft.colorTheme.accentArgb)
                                        else FocusColors.Outline,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        form.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = FocusColors.TextPrimary
                                    )
                                    Text(
                                        form.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FocusColors.TextSecondary
                                    )
                                }
                                if (selected) {
                                    Text(
                                        "✓ محدد",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(draft.colorTheme.accentArgb)
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
                    shape = RoundedCornerShape(FocusSpacing.radiusCard)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            "السمة اللونية",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = FocusColors.TextPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "تلوّن خلفية الشخصية وحلقة المؤشر — لا تغيّر خامات النموذج نفسه.",
                            style = MaterialTheme.typography.bodySmall,
                            color = FocusColors.TextSecondary
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CharacterColorTheme.ALL.forEach { theme ->
                                val selected = draft.colorTheme == theme
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        modifier = Modifier.size(42.dp)
                                            .clip(CircleShape)
                                            .background(Color(theme.accentArgb))
                                            .border(
                                                width = if (selected) 3.dp else 0.dp,
                                                color = FocusColors.TextPrimary,
                                                shape = CircleShape
                                            )
                                            .clickable { draft = draft.copy(colorTheme = theme) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) {
                                            Text(
                                                "✓",
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        theme.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = FocusColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
                    shape = RoundedCornerShape(FocusSpacing.radiusCard)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            "الحركة",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = FocusColors.TextPrimary
                        )
                        Spacer(Modifier.height(8.dp))
                        PreferenceSwitchRow(
                            "تشغيل الحركة",
                            "إيقافها يعرض الصورة الثابتة بدل الحركة.",
                            !motionOff
                        ) { on ->
                            draft = draft.copy(
                                motionLevel = if (on) CharacterMotionLevel.MEDIUM
                                else CharacterMotionLevel.OFF
                            )
                        }
                        if (!motionOff) {
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(CharacterMotionLevel.LOW, CharacterMotionLevel.MEDIUM).forEach { level ->
                                    FilterChip(
                                        selected = draft.motionLevel == level,
                                        onClick = { draft = draft.copy(motionLevel = level) },
                                        label = { Text(level.label) }
                                    )
                                }
                            }
                            Text(
                                "منخفض: حركات هادئة متكررة فقط، بلا قفزات مفاجئة. متوسط: كل الحركات.",
                                style = MaterialTheme.typography.bodySmall,
                                color = FocusColors.TextSecondary
                            )
                        }
                        if (reduceMotion || systemReduceMotion) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "تقليل الحركة مفعّل من الإعدادات أو النظام — الشخصية تظهر ثابتة حتى مع تشغيل الحركة هنا.",
                                style = MaterialTheme.typography.bodySmall,
                                color = FocusColors.TextSecondary
                            )
                        }
                    }
                }
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
                    shape = RoundedCornerShape(FocusSpacing.radiusCard)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            "حجم الشخصية",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = FocusColors.TextPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "حجمها على بطاقة الرئيسية — لا يؤثر على المحادثة.",
                            style = MaterialTheme.typography.bodySmall,
                            color = FocusColors.TextSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CharacterSize.ALL.forEach { size ->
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
                    onClick = {
                        draft = CharacterSettings.DEFAULT
                        pickForm(CharacterForm.DEFAULT)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("استعادة الإعدادات الافتراضية") }
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                onSave(draft.toAssistantSettings(initial))
                onBack()
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) { Text("حفظ شخصية المساعد") }
    }
}

/**
 * الشخصية المصغرة في رأس المحادثة (المرحلة 5): تعكس حالة المساعد الحية
 * بلا حجب للكتابة أو القراءة — 52dp في الترويسة، خارج منطقة الإدخال،
 * مع زر إيقاف/تشغيل مؤقت للحركة. عند مغادرة الشاشة يغادر العارض
 * التركيب فيتوقف الرندر؛ وعند إيقاف الشاشة (Lifecycle STOP) تُستبدل
 * بالصورة الثابتة من العارض نفسه.
 */
@Composable
internal fun CharacterMiniView(
    characterSettings: CharacterSettings,
    companionController: CompanionController?,
    companion3DHost: Companion3DHost?,
    characterController: CharacterStateController?,
    enabled: Boolean,
    animationsEnabled: Boolean,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier
) {
    var paused by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // v36 — البديل 2D: نفس العارض الموحّد — البوابة تقرر 3D أو 2D
        // لنفس الشكل ونفس الحالة؛ زر الإيقاف المؤقت كما كان.
        if (companionController != null && companion3DHost != null) {
            CompanionCharacterView(
                controller = companionController,
                host = companion3DHost,
                characterController = characterController,
                settings = characterSettings,
                enabled = enabled,
                animationsEnabled = animationsEnabled,
                reduceMotion = reduceMotion,
                sizeDp = 52.dp,
                paused = paused,
                onReturnedToIdle = characterController?.let { { it.onReturnedToIdle() } }
            )
        } else {
            Box(modifier = Modifier.size(52.dp))
        }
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
