package com.focusstudy.poc.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * منطق خالص لعدّاد المسبحة الدائري (يُختبر وحده): عدد النقاط، النقاط المضيئة، الحسنات، العبارة المرافقة.
 * الحسنات وبطاقة الحديث تظهر فقط لتسبيح المئة (حديث مسلم 2698)، ولا تُنسب لغيره من الأذكار.
 */
internal object TasbeehMath {
    const val HASANAT_PER_TAP = 10

    fun dots(total: Int): Int = when {
        total <= 1 -> 24
        total <= 100 -> total
        else -> 100
    }

    fun filledDots(done: Int, total: Int): Int {
        if (total <= 0) return 0
        return (done.coerceIn(0, total).toLong() * dots(total) / total).toInt()
    }

    /** تسبيح المئة: ذكر فيه «سبحان الله» ويتكرر مئة مرة. */
    fun isHundredTasbeeh(text: String, repeat: Int): Boolean =
        repeat == 100 && stripMarks(text).contains("سبحان الله")

    /** يحذف التشكيل والتطويل ليطابق «سُبْحَانَ اللَّهِ» نص «سبحان الله». */
    fun stripMarks(text: String): String =
        text.filter { it.code !in 0x064B..0x065F && it.code != 0x0670 && it.code != 0x0640 }

    fun hasanat(done: Int): Int = done * HASANAT_PER_TAP

    /** كل كم ضغطة تتغير عبارة التشجيع: ١٠ لمئة، ١١ لثلاثة وثلاثين، وأقل للأهداف الأصغر. صفر = بلا عبارات وسطية. */
    fun captionStep(total: Int): Int = when {
        total >= 100 -> 10
        total >= 30 -> 11
        total >= 12 -> 6
        total >= 5 -> 3
        else -> 0
    }

    /** عبارات تشجيع بعامية منظم (قرار أحمد: «يا بطل»). عددها عشرة والقفزة ٣، فلا تتكرر عبارتان متتاليتان. */
    val ENCOURAGE_LINES: List<String> = listOf(
        "كمّل يا بطل، إنت ماشي صح",
        "حلو أوي الإيقاع ده",
        "شوية شوية وهتوصل يا بطل",
        "ربنا يتقبّل منك",
        "كده تمام، متقفش",
        "إنت أقوى مما تتخيل يا بطل",
        "عاش يا بطل، كمّل",
        "ركّز في الذكر وكمّل",
        "جامد أوي، كمّل على كده",
        "ما شاء الله، ثبّتك الله يا بطل"
    )

    /** عبارة تظهر مع العدّاد: بداية، ثم عبارة جديدة كل [captionStep] ضغطة وتبقى حتى التي بعدها. */
    fun caption(done: Int, total: Int): String? {
        if (total < 3) return null
        if (done <= 0) return "قول الذكر مع كل ضغطة"
        if (done >= total) return null
        val step = captionStep(total)
        if (step == 0) return null
        val milestone = done / step
        if (milestone == 0) return null
        return ENCOURAGE_LINES[(milestone * 3) % ENCOURAGE_LINES.size]
    }

    const val HADITH_INTRO = "قال النبي ﷺ:"
    const val HADITH_QUESTION = "«أَيَعْجِزُ أَحَدُكُمْ أَنْ يَكْسِبَ كُلَّ يَوْمٍ أَلْفَ حَسَنَةٍ؟»"
    const val HADITH_ANSWER = "«يُسَبِّحُ مِائَةَ تَسْبِيحَةٍ فَيُكْتَبُ لَهُ أَلْفُ حَسَنَةٍ أَوْ يُحَطُّ عَنْهُ أَلْفُ خَطِيئَةٍ»"
    const val HADITH_SOURCE = "رواه مسلم"
}

/** نقرة المسبحة على ويندوز: نفس النبضة الأصلية، تُشغَّل بمشغّل جافا المدمج بلا مكتبات. */
internal object TasbeehSoundDesktop {
    @Volatile var on = true

    private fun play(file: String) {
        if (!on) return
        Thread {
            runCatching {
                TasbeehSoundDesktop::class.java.getResourceAsStream("/tasbeeh/$file")?.use { raw ->
                    val ais = javax.sound.sampled.AudioSystem.getAudioInputStream(java.io.BufferedInputStream(raw))
                    val clip = javax.sound.sampled.AudioSystem.getClip()
                    clip.open(ais)
                    clip.addLineListener { if (it.type == javax.sound.sampled.LineEvent.Type.STOP) clip.close() }
                    clip.start()
                    Thread.sleep(700)
                }
            }
        }.apply { isDaemon = true; name = "tasbeeh-sound" }.start()
    }

    fun tick() = play("tasbeeh_tick.wav")
    fun done() = play("tasbeeh_done.wav")
}

/** Pause for the free tasbeeh: the count freezes (ring, card and tray +1) and resumes where it stopped. */
internal object TasbeehPause {
    var paused by androidx.compose.runtime.mutableStateOf(false)
}

private val TasbeehGold = Color(0xFFE6B450)

/** حلقة نقاط تمتلئ بكل ضغطة، والعدّ في الوسط، والضغط على الحلقة كلها (مثل أندرويد). */
@Composable
internal fun TasbeehRing(done: Int, total: Int, onTap: () -> Unit, modifier: Modifier = Modifier, paused: Boolean = false) {
    val dots = TasbeehMath.dots(total)
    val filled = TasbeehMath.filledDots(done, total)
    val off = MaterialTheme.colorScheme.outline
    Box(modifier.size(230.dp).clip(CircleShape).graphicsLayer { alpha = if (paused) 0.45f else 1f }.clickable(enabled = !paused, onClick = onTap), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(230.dp)) {
            val r = size.minDimension / 2f - 10.dp.toPx()
            val c = Offset(size.width / 2f, size.height / 2f)
            val dotR = if (dots > 60) 2.4.dp.toPx() else 3.6.dp.toPx()
            for (i in 0 until dots) {
                val a = -PI / 2 + 2 * PI * i / dots
                val p = Offset(c.x + (r * cos(a)).toFloat(), c.y + (r * sin(a)).toFloat())
                val lit = i < filled
                drawCircle(if (lit) TasbeehGold else off.copy(alpha = 0.55f), radius = if (lit) dotR else dotR * 0.8f, center = p)
                if (lit && i == filled - 1) drawCircle(TasbeehGold.copy(alpha = 0.28f), radius = dotR * 3f, center = p)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(toArabicIndic(done), fontSize = 56.sp, fontWeight = FontWeight.Bold)
            Text("من ${toArabicIndic(total)}", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
