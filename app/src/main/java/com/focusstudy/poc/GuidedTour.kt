package com.focusstudy.poc

import android.content.Context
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
internal object GuidedTourPrefs {
    private const val FILE = "guided_tour"
    private const val KEY_SEEN = "seen_v1"

    fun seen(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY_SEEN, false)

    fun markSeen(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY_SEEN, true).apply()
    }
}

internal enum class TourTarget { NONE, DOCK, FAB }

internal data class TourStep(val title: String, val body: String, val target: TourTarget)

internal val GUIDED_TOUR_STEPS: List<TourStep> = listOf(
    TourStep(
        "أهلًا بك في مُنظِّم",
        "جولة قصيرة تعرّفك على أهم الأماكن. تقدر تتخطاها في أي وقت، وتجدها دائمًا في «الدعم».",
        TourTarget.NONE
    ),
    TourStep(
        "شريطك السفلي",
        "من هنا تنتقل بين اليوم والمهام والتقويم والمواد. اضغط المقبض الصغير أعلاه لفتح كل الأقسام.",
        TourTarget.DOCK
    ),
    TourStep(
        "إضافة سريعة",
        "اضغط زر + لإضافة مهمة أو مهارة أو هدف من أي شاشة.",
        TourTarget.FAB
    ),
    TourStep(
        "القائمة الجانبية",
        "اضغط أيقونة القائمة أعلى شاشة «اليوم» أو اسحب من الحافة اليمنى لتجد الإعدادات والدعم. ومن «الدعم» تعيد هذه الجولة متى شئت.",
        TourTarget.NONE
    )
)

/** يحمل مواضع الأهداف (بإحداثيات النافذة) لتُرسم حولها بقعة الضوء. */
internal class TourTargets {
    var dock by mutableStateOf<Rect?>(null)
    var fab by mutableStateOf<Rect?>(null)
}

internal fun Modifier.tourAnchor(onRect: (Rect) -> Unit): Modifier =
    onGloballyPositioned { onRect(it.boundsInWindow()) }

@Composable
internal fun GuidedTourOverlay(targets: TourTargets, onFinish: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    val steps = GUIDED_TOUR_STEPS
    val step = steps[index]
    var origin by remember { mutableStateOf(Offset.Zero) }
    var rootHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val local: Rect? = when (step.target) {
        TourTarget.DOCK -> targets.dock
        TourTarget.FAB -> targets.fab
        TourTarget.NONE -> null
    }?.translate(-origin)
    val pad = with(density) { 6.dp.toPx() }
    val radius = with(density) { 22.dp.toPx() }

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
            drawRect(Color(0xCC000000))
            if (local != null) {
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = Offset(local.left - pad, local.top - pad),
                    size = Size(local.width + pad * 2, local.height + pad * 2),
                    cornerRadius = CornerRadius(radius, radius),
                    blendMode = BlendMode.Clear
                )
            }
        }

        val cardAbove = local != null && local.center.y > rootHeight / 2f
        // البطاقة فوق الهدف إن كان في النصف السفلي (ثبّتناها من الأسفل بدل حساب ارتفاعها)،
        // وفي منتصف الشاشة حين لا هدف.
        val finalModifier = when {
            local == null -> Modifier.align(Alignment.Center)
            cardAbove -> Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = with(density) { (rootHeight - (local.top - pad)).coerceAtLeast(0f).toDp() + 14.dp })
            else -> Modifier
                .align(Alignment.TopCenter)
                .padding(top = with(density) { (local.bottom + pad).toDp() + 14.dp })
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
                "الخطوة ${index + 1} من ${steps.size}",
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
                    onClick = { if (index == steps.lastIndex) onFinish() else index++ },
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
                        onClick = onFinish,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("تخطّي الجولة", color = FocusColors.TextMuted) }
                }
            }
        }
    }
}

private fun Modifier.clip22(): Modifier = this.then(Modifier.clip(RoundedCornerShape(22.dp)))
