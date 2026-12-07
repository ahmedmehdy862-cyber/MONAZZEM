package com.focusstudy.poc

import android.content.Context
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** الجولة التعريفية: تُعرض مرة واحدة بعد الإعداد، وتُعاد من «الدعم». كل شيء على الجهاز. */
/** حالة «الجولة انتهت أو تُخطّيت» داخل الذاكرة: حوار إذن الإشعارات ينتظرها حتى لا يتراكب فوق الجولة. */
internal object TourGate {
    var seen by androidx.compose.runtime.mutableStateOf(true)
}

internal object GuidedTourPrefs {
    private const val FILE = "guided_tour"
    private const val KEY_SEEN = "seen_v1"

    fun seen(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY_SEEN, false)

    fun markSeen(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY_SEEN, true).apply()
    }
}

/**
 * هدف الإضاءة: "tab:<id>" أيقونة في الشريط السفلي، "fab" زر +، "menu" أيقونة القائمة،
 * "sections" زر «الأقسام»، وnull بلا إضاءة. [route] الشاشة التي تفتحها الجولة قبل الشرح.
 */
internal data class TourStep(val title: String, val body: String, val target: String?, val route: String?)

internal val GUIDED_TOUR_STEPS: List<TourStep> = listOf(
    TourStep(
        "أهلًا بك في مُنظِّم",
        "جولة قصيرة تعرّفك على كل ما في التطبيق: ماذا تضغط ولماذا. تقدر تتخطاها في أي وقت، وتعيدها من «الدعم».",
        null, "today"
    ),
    TourStep(
        "اليوم",
        "هذه نقطة البداية: مهام يومك وهدف التركيز ومساعدك. اضغط «اليوم» كلما أردت أن تعرف ماذا ينتظرك الآن.",
        "tab:today", "today"
    ),
    TourStep(
        "مهامي",
        "اضغط «مهامي» لترى كل مهامك. المس مهمة لتعديلها أو إنجازها، واستخدم البحث والفلاتر لتصل إلى أي مهمة بسرعة.",
        "tab:tasks", "tasks"
    ),
    TourStep(
        "إضافة سريعة",
        "اضغط زر + لإضافة مهمة أو مهارة أو هدف من أي شاشة، فلا تضيع فكرة قبل أن تكتبها.",
        "fab", "tasks"
    ),
    TourStep(
        "التقويم",
        "في «التقويم» ترى مواعيد الشهر. أضف حدثًا واختر له تذكيرًا بيوم ووقت تحددهما، فيصلك التنبيه في موعده.",
        "tab:calendar", "calendar"
    ),
    TourStep(
        "موادي",
        "تابع أهداف المذاكرة ومواعيد الامتحانات، ثم اربط مهامك بكل مادة لتعرف أين تحتاج مزيدًا من الجهد.",
        "tab:subjects", "subjects"
    ),
    TourStep(
        "الأقسام",
        "اضغط «الأقسام» لفتح كل أقسام التطبيق. ثبّت ما تستخدمه كثيرًا ليظهر في الشريط، واسحبه لإعادة الترتيب.",
        "sections", "today"
    ),
    TourStep(
        "مساعدي «منظم»",
        "افتح «مساعدي» من «الأقسام». اسأل «منظم» عن وردك ومهامك والصلاة القادمة ليجيبك فورًا. كل ما يعرفه عنك محفوظ على جهازك فقط.",
        "sections", "assistant"
    ),
    TourStep(
        "الصلاة والأذان",
        "افتح «مواقيت الصلاة» من «الأقسام»، ثم اضغط «استخدم موقعي التقريبي» لتظهر مواقيت صلاة اليوم، ثم يصلك الأذان في وقته. يبقى موقعك على جهازك ولا يُرسل إلى أي خادم. " + PrayerLogSyncText.TOUR_LINE,
        "sections", "prayer_times"
    ),
    TourStep(
        "حياتي",
        "افتح «حياتي» من «الأقسام». ستجد عاداتك اليومية والورد والصحة والمال والمزاج في مكان واحد. في «الصحة» خطة تمارين أسبوعية: ضع علامة على كل مجموعة يبدأ عدّاد الراحة وحده، وتتبع تقدمك من حلقة الأسبوع.",
        "sections", "life"
    ),
    TourStep(
        "إحصاءاتي",
        "افتح «إحصاءاتي» من «الأقسام» لتعرف كم ركّزت هذا الأسبوع، وكم جلسة وكم مهمة أكملت. انظر إليها لتعرف إن كنت تتقدم.",
        "sections", "analytics"
    ),
    TourStep(
        "التخصيص",
        "افتح «التخصيص» من «الأقسام»، ثم اختر الثيم الذي يريحك، أو نزّل ثيمًا جديدًا من «متجر الثيمات»، واضبط اسمك وهدفك اليومي والإشعارات.",
        "sections", "settings"
    ),
    TourStep(
        "صوت منظم",
        "من «التخصيص» تختار لرفيقك صوت ولد أو بنت، أو توقفه. يحييك كل صباح باسمك ويشجعك عند الإنجاز، بصوت هاتفك المدمج بلا تسجيلات ولا اتصال، ولا يتكلم أثناء التركيز أو المكالمة.",
        "sections", "settings"
    ),
    TourStep(
        "المصحف والاستماع",
        "افتح «المصحف» من «الأقسام» لتقرأ صفحة بصفحة بخط واضح، وقلّب الصفحات بإصبعك. ومن «استماع للقرآن» تسمع التلاوة وأنت تتابع.",
        "sections", "quran"
    ),
    TourStep(
        "الأذكار والمسبحة",
        "افتح «الأذكار» واختر ذكرًا، ثم المس الحلقة لتعدّ بضغطة واحدة. تمتلئ الحلقة نقطة نقطة مع صوت نقرة خفيف تقدر تكتمه من زر الصوت. وعند «سبحان الله» مئة مرة يظهر الحديث في فضلها.",
        "sections", "adhkar"
    ),
    TourStep(
        "كورساتي",
        "افتح «كورساتي» لتضيف كورسك وتتابع دروسه، وتعرف كم أنهيت وكم بقي.",
        "sections", "courses"
    ),
    TourStep(
        "مهاراتي",
        "افتح «مهاراتي» لتحدد مهارة تتعلمها وتسجل وقتك فيها، فترى تقدمك يومًا بعد يوم.",
        "sections", "skills"
    ),
    TourStep(
        "أهدافي",
        "افتح «أهدافي» لتكتب هدفك وتقسمه إلى خطوات صغيرة، ثم تتابع نسبة إنجازه.",
        "sections", "goals"
    ),
    TourStep(
        "نوتة",
        "افتح «نوتة» لتدوّن ملاحظاتك وأفكارك بسرعة، وتجدها متى احتجت إليها.",
        "sections", "notes"
    ),
    TourStep(
        "الخطة",
        "افتح «الخطة» لترتب مهامك على أيام الأسبوع وترى ما ينتظرك قبل أن يبدأ اليوم.",
        "sections", "planner"
    ),
    TourStep(
        "جلسات التركيز",
        "ابدأ جلسة تركيز من «اليوم» أو من أي مهمة، فيهدأ التطبيق حتى تنتهي. والجلسة المقفلة لا تُلغى قبل انتهاء وقتها، لتلتزم بما بدأته.",
        null, "today"
    ),
    TourStep(
        "الويدجتس",
        "أضف ويدجت من الشاشة الرئيسية لهاتفك لترى مهامك وصلاتك وورد اليوم دون فتح التطبيق. تظهر الأعداد والأسماء فقط، بلا نص ملاحظاتك ولا أي بيانات مالية. ومن «التخصيص» ثم «مظهر الويدجتس» تختار: مثل الهاتف أو فاتح أو داكن أو مثل التطبيق.",
        null, "today"
    ),
    TourStep(
        "المزامنة والاسم والخصوصية",
        "من «الأقسام» ثم «مزامنة الحساب» تنقل بياناتك بين أجهزتك بكلمة مرور تختارها، وهي اختيارية، وبدونها لا يغادر شيء جهازك. واسمك الذي يناديك به «منظم» تضبطه من «التخصيص».",
        "sections", "sync"
    ),
    TourStep(
        "القائمة الجانبية والدعم",
        "اضغط أيقونة القائمة المضاءة لتصل إلى الإعدادات والدعم. وإن احتجت مساعدة أو أردت إعادة هذه الجولة فاضغط «الدعم».",
        "menu", "today"
    )
)

/** يحمل مواضع الأهداف (بإحداثيات النافذة) لتُرسم حولها بقعة الضوء. */
internal class TourTargets {
    val rects = androidx.compose.runtime.mutableStateMapOf<String, Rect>()
}

internal val LocalTourTargets = androidx.compose.runtime.staticCompositionLocalOf<TourTargets?> { null }

internal fun Modifier.tourAnchor(targets: TourTargets?, key: String): Modifier =
    if (targets == null) this else composed {
        // يُزال الموضع عند خروج العنصر من الشاشة فلا تبقى حلقة على مكان قديم.
        androidx.compose.runtime.DisposableEffect(key) { onDispose { targets.rects.remove(key) } }
        onGloballyPositioned { targets.rects[key] = it.boundsInWindow() }
    }

@Composable
internal fun GuidedTourOverlay(targets: TourTargets, onNavigate: (String) -> Unit, onFinish: () -> Unit, startIndex: Int = 0) {
    var index by remember { mutableIntStateOf(startIndex.coerceIn(0, GUIDED_TOUR_STEPS.lastIndex)) }
    val steps = GUIDED_TOUR_STEPS
    val step = steps[index]
    var origin by remember { mutableStateOf(Offset.Zero) }
    var rootHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    androidx.compose.runtime.LaunchedEffect(index) { step.route?.let(onNavigate) }
    val local: Rect? = step.target?.let { targets.rects[it] }?.translate(-origin)
    val pad = with(density) { 6.dp.toPx() }
    val radius = with(density) { 22.dp.toPx() }
    val ringGrow = with(density) { 8.dp.toPx() }
    val ringStroke = with(density) { 3.dp.toPx() }
    val arrowSize = with(density) { 9.dp.toPx() }
    val pulseAnim = androidx.compose.animation.core.rememberInfiniteTransition(label = "tour-pulse")
    val pulse by pulseAnim.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "tour-pulse-value"
    )

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                origin = it.positionInWindow()
                rootHeight = it.size.height
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
            .semantics { contentDescription = "جولة تعريفية" }
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        ) {
            drawRect(Color(0x99000000))
            if (local != null) {
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = Offset(local.left - pad, local.top - pad),
                    size = Size(local.width + pad * 2, local.height + pad * 2),
                    cornerRadius = CornerRadius(radius, radius),
                    blendMode = BlendMode.Clear
                )
                // حلقة نابضة حول العنصر الحقيقي.
                val k = pulse
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.9f - 0.6f * k),
                    topLeft = Offset(local.left - pad - k * ringGrow, local.top - pad - k * ringGrow),
                    size = Size(local.width + (pad + k * ringGrow) * 2, local.height + (pad + k * ringGrow) * 2),
                    cornerRadius = CornerRadius(radius + k * ringGrow, radius + k * ringGrow),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = ringStroke)
                )
                // سهم يشير إلى العنصر ويتحرك نحوه: فوقه إن كانت البطاقة فوق، وتحته وإلا.
                val bob = k * arrowSize * 0.5f
                val cx = local.center.x.coerceIn(arrowSize * 2, size.width - arrowSize * 2)
                val arrow = androidx.compose.ui.graphics.Path()
                if (local.center.y > size.height / 2f) {
                    val tipY = local.top - pad - arrowSize * 0.4f - bob
                    arrow.moveTo(cx, tipY)
                    arrow.lineTo(cx - arrowSize, tipY - arrowSize * 1.2f)
                    arrow.lineTo(cx + arrowSize, tipY - arrowSize * 1.2f)
                } else {
                    val tipY = local.bottom + pad + arrowSize * 0.4f + bob
                    arrow.moveTo(cx, tipY)
                    arrow.lineTo(cx - arrowSize, tipY + arrowSize * 1.2f)
                    arrow.lineTo(cx + arrowSize, tipY + arrowSize * 1.2f)
                }
                arrow.close()
                drawPath(arrow, Color.White)
            }
        }

        val cardAbove = local != null && local.center.y > rootHeight / 2f
        // البطاقة فوق الهدف إن كان في النصف السفلي (ثبّتناها من الأسفل بدل حساب ارتفاعها)،
        // وفي منتصف الشاشة حين لا هدف.
        val finalModifier = when {
            // بلا إضاءة: الترحيب في المنتصف، وغيره فوق الشريط السفلي ليبقى المشروح ظاهرًا.
            local == null -> if (step.target == null && index == 0) Modifier.align(Alignment.Center)
            else Modifier.align(Alignment.BottomCenter).padding(bottom = 112.dp)
            cardAbove -> Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = with(density) { (rootHeight - (local.top - pad)).coerceAtLeast(0f).toDp() + 34.dp })
            else -> Modifier
                .align(Alignment.TopCenter)
                .padding(top = with(density) { (local.bottom + pad).toDp() + 34.dp })
        }

        Column(
            finalModifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .clip22()
                .background(FocusColors.Surface)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "الخطوة ${QuranData.arabicDigits(index + 1)} من ${QuranData.arabicDigits(steps.size)}",
                style = MaterialTheme.typography.labelMedium,
                color = FocusColors.TextMuted
            )
            Text(
                step.title,
                style = MaterialTheme.typography.titleLarge,
                color = FocusColors.TextPrimary
            )
            Text(
                step.body,
                style = MaterialTheme.typography.bodyMedium,
                color = FocusColors.TextSecondary
            )
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { if (index == steps.lastIndex) { onNavigate("today"); onFinish() } else index++ },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(if (index == steps.lastIndex) "ابدأ الآن" else "التالي", fontWeight = FontWeight.Bold) }
                if (index > 0) {
                    TextButton(
                        onClick = { index-- },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("السابق") }
                }
                Spacer(Modifier.weight(1f))
                if (index < steps.lastIndex) {
                    TextButton(
                        onClick = { onNavigate("today"); onFinish() },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("تخطّي الجولة", color = FocusColors.TextMuted) }
                }
            }
        }
    }
}

private fun Modifier.clip22(): Modifier = this.then(Modifier.clip(RoundedCornerShape(22.dp)))
