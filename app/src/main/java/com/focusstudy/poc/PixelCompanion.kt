package com.focusstudy.poc

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The companion is a small pixel-art student drawn from a character grid: no 3D engine, no model
 * file, no GPU requirement, so it costs almost nothing in size or battery and looks the same on
 * low-end and high-end phones. Three looks are offered (boy, girl, girl with a headscarf).
 */
internal enum class PixelAvatarKind(val key: Int, val label: String) {
    BOY(0, "ولد"),
    GIRL(1, "بنت"),
    HIJAB(2, "بنت بحجاب");

    companion object {
        fun from(key: Int): PixelAvatarKind = entries.firstOrNull { it.key == key } ?: BOY
    }
}

/** Selected look, kept in plain preferences. */
internal object PixelAvatarStore {
    private const val FILE = "pixel_avatar"
    private const val KEY = "kind"
    private val state = androidx.compose.runtime.mutableStateOf<PixelAvatarKind?>(null)

    fun current(context: Context): PixelAvatarKind {
        state.value?.let { return it }
        val saved = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getInt(KEY, 0)
        return PixelAvatarKind.from(saved).also { state.value = it }
    }

    /** The saved key, or null when the person never picked a look. */
    fun explicitKey(context: Context): Int? {
        val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return if (prefs.contains(KEY)) prefs.getInt(KEY, 0) else null
    }

    fun select(context: Context, kind: PixelAvatarKind) {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putInt(KEY, kind.key).apply()
        state.value = kind
    }
}

internal object PixelSprites {
    const val WIDTH = 16
    const val HEIGHT = 21

    private val boy = listOf(
        "................",
        "....HHHHHHHH....",
        "...HHHHHHHHHH...",
        "...HHHHHHHHHH...",
        "...HHSSSSSSHH...",
        "...HSSSSSSSSH...",
        "...HSSESSESSH...",
        "...SSSESSESSS...",
        "...SSKSSSSKSS...",
        "....SSSMMSSS....",
        ".....SSSSSS.....",
        "...BBBBBBBBBB...",
        "..BBBBBBBBBBBB..",
        ".SBBBBDDBBBBBBS.",
        ".SBBBBDDBBBBBBS.",
        ".SBBBBBBBBBBBBS.",
        "..BBBBBBBBBBBB..",
        "....PPPPPPPP....",
        "....PPP..PPP....",
        "....PPP..PPP....",
        "...WWWW..WWWW..."
    )
    private val girl = listOf(
        "....HHHHHHHH....",
        "...HHHHHHHHHH...",
        "..HHHHHHHHHHHH..",
        "..HHHHHHHHHHHH..",
        "..HHHSSSSSSHHH..",
        "..HHSSSSSSSSHH..",
        "..HHSSESSESSHH..",
        "..HHSSESSESSHH..",
        "..HHSKSSSSKSHH..",
        "..HH.SSMMSS.HH..",
        "..HH..SSSS..HH..",
        "..HBBBBBBBBBBH..",
        "..BBBBBBBBBBBB..",
        ".SBBBBDDBBBBBBS.",
        ".SBBBBDDBBBBBBS.",
        ".SBBBBBBBBBBBBS.",
        "..BBBBBBBBBBBB..",
        "...SS.SSSS.SS...",
        "....PPP..PPP....",
        "....PPP..PPP....",
        "...WWWW..WWWW..."
    )
    private val hijab = listOf(
        "....CCCCCCCC....",
        "...CCCCCCCCCC...",
        "..CCCCCCCCCCCC..",
        "..CCCSSSSSSCCC..",
        "..CCSSSSSSSSCC..",
        "..CCSSESSESSCC..",
        "..CCSSESSESSCC..",
        "..CCSKSSSSKSCC..",
        "..CCCSSMMSSCCC..",
        "..CCCCSSSSCCCC..",
        ".CCCCCCCCCCCCCC.",
        ".CCCBBBBBBBBCCC.",
        "..BBBBBBBBBBBB..",
        ".SBBBBDDBBBBBBS.",
        ".SBBBBDDBBBBBBS.",
        ".SBBBBBBBBBBBBS.",
        "..BBBBBBBBBBBB..",
        "....PPPPPPPP....",
        "....PPP..PPP....",
        "....PPP..PPP....",
        "...WWWW..WWWW..."
    )

    fun rows(kind: PixelAvatarKind): List<String> = when (kind) {
        PixelAvatarKind.BOY -> boy
        PixelAvatarKind.GIRL -> girl
        PixelAvatarKind.HIJAB -> hijab
    }

    /** Eyes closed for one frame of a blink. */
    fun blink(rows: List<String>): List<String> = rows.map { it.replace('E', 'S') }

    /** Both arms raised, used for greeting and celebration. */
    fun armsUp(rows: List<String>): List<String> {
        val out = rows.map { it.toCharArray() }.toMutableList()
        for (y in 13..15) for (x in intArrayOf(1, 14)) if (out[y][x] == 'S') out[y][x] = '.'
        for (y in 9..11) for (x in intArrayOf(1, 14)) if (out[y][x] == '.') out[y][x] = 'S'
        return out.map { String(it) }
    }

    fun color(code: Char): Color? = when (code) {
        'H' -> Color(0xFF3C2822)
        'S' -> Color(0xFFF4C8A0)
        'K' -> Color(0xFFEC968C)
        'E' -> Color(0xFF1E1E28)
        'M' -> Color(0xFFBE5A5A)
        'B' -> Color(0xFF16B8A6)
        'D' -> Color(0xFF0E7C74)
        'P' -> Color(0xFF243C64)
        'W' -> Color(0xFFF0F0F0)
        'C' -> Color(0xFF966EBE)
        else -> null
    }
}

/** Draws the sprite with whole-pixel cells so the edges stay crisp at every size. */
private fun DrawScope.drawSprite(rows: List<String>, yShiftCells: Float, dots: Int) {
    val cell = kotlin.math.floor(minOf(size.width / PixelSprites.WIDTH, size.height / (PixelSprites.HEIGHT + 2))).coerceAtLeast(1f)
    val left = (size.width - cell * PixelSprites.WIDTH) / 2f
    val top = (size.height - cell * PixelSprites.HEIGHT) / 2f + yShiftCells * cell
    rows.forEachIndexed { y, row ->
        var x = 0
        while (x < row.length) {
            val code = row[x]
            val color = PixelSprites.color(code)
            if (color == null) { x++; continue }
            var end = x + 1
            while (end < row.length && row[end] == code) end++
            drawRect(color, Offset(left + x * cell, top + y * cell), Size((end - x) * cell, cell))
            x = end
        }
    }
    // Thinking: three dots above the head.
    for (i in 0 until dots) {
        drawRect(Color(0xFFC6D5E4), Offset(left + (11 + i * 2) * cell, top - 1.5f * cell), Size(cell, cell))
    }
}

/**
 * The home-card companion. Frames advance about 8 times a second, only while the card is on
 * screen and animations are on; otherwise one still frame is drawn and nothing keeps running.
 */
@Composable
internal fun PixelCompanionView(
    controller: CompanionController,
    kind: PixelAvatarKind,
    modifier: Modifier = Modifier,
    animationsEnabled: Boolean = true
) {
    val state by controller.state.collectAsState()
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(animationsEnabled) {
        if (!animationsEnabled) { tick = 0; return@LaunchedEffect }
        while (true) { delay(125); tick++ }
    }
    LaunchedEffect(state) {
        if (!state.loop && state != CompanionState.DISABLED) {
            delay(state.durationMillis)
            controller.returnToIdle(state)
        }
    }
    val base = PixelSprites.rows(kind)
    val frameRows: List<String>
    var shift = 0f
    var dots = 0
    if (!animationsEnabled) {
        frameRows = base
    } else {
        val blinking = tick % 32L == 0L
        var rows = if (blinking) PixelSprites.blink(base) else base
        when (state) {
            CompanionState.GREETING -> { if (tick % 2L == 0L) rows = PixelSprites.armsUp(rows) }
            CompanionState.ENCOURAGEMENT -> { shift = if (tick % 4L < 2L) -0.5f else 0f }
            CompanionState.ACHIEVEMENT -> {
                rows = PixelSprites.armsUp(rows)
                shift = if (tick % 2L == 0L) -1.5f else 0f
            }
            CompanionState.THINKING -> dots = (tick % 4L).toInt().coerceAtMost(3)
            else -> { shift = if (tick % 16L < 8L) 0f else -0.5f }
        }
        frameRows = rows
    }
    Canvas(modifier = modifier) { drawSprite(frameRows, shift, dots) }
}

/** The still look as an image: notification large icon and anywhere a Bitmap is needed. */
internal object CompanionNotificationIcon {
    fun decode(context: Context, maxPx: Int = NotificationAvatar.MAX_ICON_PX): Bitmap? = runCatching {
        val rows = PixelSprites.rows(PixelAvatarStore.current(context))
        val cell = (maxPx / PixelSprites.HEIGHT).coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(PixelSprites.WIDTH * cell, PixelSprites.HEIGHT * cell, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint().apply { isAntiAlias = false }
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, code ->
                PixelSprites.color(code)?.let {
                    paint.color = android.graphics.Color.argb(255, (it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt())
                    canvas.drawRect((x * cell).toFloat(), (y * cell).toFloat(), ((x + 1) * cell).toFloat(), ((y + 1) * cell).toFloat(), paint)
                }
            }
        }
        bmp
    }.getOrNull()
}

internal enum class CompanionState(
    val durationMillis: Long,
    val loop: Boolean
) {
    IDLE(5_000L, true),
    GREETING(2_500L, false),
    ENCOURAGEMENT(2_500L, false),
    ACHIEVEMENT(3_000L, false),
    THINKING(4_000L, true),
    DISABLED(0L, false)
}

/**
 * المتحكم في الرفيق (المواصفة §17): آلة حالات خالصة بلا أي اعتماد على
 * أندرويد، فيُختبر بـ JUnit عادي ([CompanionControllerTest]).
 *
 * قواعدها:
 * - IDLE هي الحالة الافتراضية.
 * - الحدث الجديد يستبدل الحالي ولا يُضاف إلى أي قائمة انتظار؛ فلا قوائم
 *   حركات غير منضبطة مهما تكرر الحدث.
 * - طلب الحالة نفسها وهي loop لا يعيد تشغيلها (لا إعادة تشغيل متكررة).
 * - الحركات ذات المرة الواحدة لا تعود وحدها: العارض يستدعي
 *   [returnToIdle] بعد انتهاء مدتها، ولا تعود إلا إن كانت ما زالت هي
 *   الحالة الحالية (فحدث أحدث منها لا يُلغى بعودة متأخرة).
 * - DISABLED يمنع كل الطلبات، و[setEnabled] وحدها تخرج منه.
 * - لا يغيّر المتحكم أي عنصر واجهة غير الرفيق إطلاقًا.
 */
internal class CompanionController(
    /** ساعة قابلة للحقن — في الإنتاج uptime الجهاز، وفي الاختبارات ساعة وهمية. */
    private val nowMillis: () -> Long = { android.os.SystemClock.uptimeMillis() }
) {
    private val _state = MutableStateFlow(CompanionState.IDLE)
    val state: StateFlow<CompanionState> = _state.asStateFlow()

    val current: CompanionState get() = _state.value
    val isEnabled: Boolean get() = _state.value != CompanionState.DISABLED

    /**
     * وقت آخر طلب (uptime بالمللي ثانية). يسمح للعارض بإسقاط حركة مرة
     * واحدة «قديمة»: حدث وقع والمستخدم لم يكن على الرئيسية (مثلًا إكمال
     * مهمة من تبويب «مهامي»، أو فتح تذكير) يبقى معلّقًا حتى يصل المستخدم
     * إلى الرئيسية، لكن إن تأخر أكثر من [STALE_ONE_SHOT_MILLIS] يُسقط
     * بصمت بدل أن يحتفل متأخرًا بلا سياق.
     */
    var lastRequestUptimeMillis: Long = 0L
        private set

    companion object {
        const val STALE_ONE_SHOT_MILLIS = 60_000L
    }

    fun playIdle() = request(CompanionState.IDLE)

    fun greet() = request(CompanionState.GREETING)

    fun encourage() = request(CompanionState.ENCOURAGEMENT)

    fun celebrateAchievement() = request(CompanionState.ACHIEVEMENT)

    fun think() = request(CompanionState.THINKING)

    /** يُستدعى من العارض بعد انتهاء حركة المرة الواحدة. */
    fun returnToIdle(expected: CompanionState) {
        if (_state.value == expected && !expected.loop && expected != CompanionState.DISABLED) {
            _state.value = CompanionState.IDLE
        }
    }

    fun setEnabled(enabled: Boolean) {
        _state.value = if (enabled) {
            if (_state.value == CompanionState.DISABLED) CompanionState.IDLE else _state.value
        } else {
            CompanionState.DISABLED
        }
    }

    fun release() {
        _state.value = CompanionState.DISABLED
    }

    private fun request(next: CompanionState) {
        if (_state.value == CompanionState.DISABLED) return
        if (_state.value == next) return
        lastRequestUptimeMillis = nowMillis()
        _state.value = next
    }
}

