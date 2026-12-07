package com.focusstudy.poc

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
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
private fun DrawScope.drawSprite(rows: List<String>, yShiftCells: Float, dots: Int, xFraction: Float? = null, mirror: Boolean = false, plate: Boolean = true) {
    // Sand plate behind the character: teal and navy blend into dark slate and into deep navy cards,
    // the plate gives the sprite a light field in every theme (Ahmed, Dec 7: contrast with the background).
    val cell = kotlin.math.floor(minOf(size.width / PixelSprites.WIDTH, size.height / (PixelSprites.HEIGHT + 2))).coerceAtLeast(1f)
    // Whole pixels, so no row boundary lands between two device pixels and shows as a faint stripe.
    val left = kotlin.math.round(if (xFraction == null) (size.width - cell * PixelSprites.WIDTH) / 2f else (size.width - cell * PixelSprites.WIDTH) * xFraction)
    val top = kotlin.math.round((size.height - cell * PixelSprites.HEIGHT) / 2f + yShiftCells * cell)
    if (plate) {
        if (xFraction == null) {
            val radius = minOf(size.width, size.height) * 0.22f
            drawRoundRect(CompanionPlate.COLOR, size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius))
        } else {
            // Roaming sprite: the plate travels with it, so the colours contrast with whatever scene it walks over.
            val pad = cell * 1.5f
            drawRoundRect(
                CompanionPlate.COLOR,
                topLeft = Offset(left - pad, top - pad),
                size = Size(cell * PixelSprites.WIDTH + 2 * pad, cell * PixelSprites.HEIGHT + 2 * pad),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(cell * 3f, cell * 3f)
            )
        }
    }
    rows.forEachIndexed { y, rawRow ->
        val row = if (mirror) rawRow.reversed() else rawRow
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
    animationsEnabled: Boolean = true,
    plate: Boolean = true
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
    Canvas(modifier = modifier) { drawSprite(frameRows, shift, dots, plate = plate) }
}

/** The still look as an image: notification large icon and anywhere a Bitmap is needed. */
internal object CompanionPlate {
    /** Warm sand: teal, navy, brown hair and the white shoes all read on it. */
    val COLOR = Color(0xFFEADFC8)
    const val ARGB = 0xFFEADFC8.toInt()
}

internal object CompanionNotificationIcon {
    /** The sprite fills this share of the icon square; the rest is transparent. 0.72 read too small. */
    internal const val FILL = 0.78f

    /**
     * The icon is drawn at the exact size the system shows a large icon on this screen
     * (64dp in pixels), so it is crisp on every density and not stretched from a fixed 128px.
     */
    fun sizePx(context: Context): Int = runCatching {
        context.resources.getDimensionPixelSize(android.R.dimen.notification_large_icon_width)
    }.getOrDefault(0).let { if (it <= 0) NotificationAvatar.MAX_ICON_PX else it.coerceIn(64, 320) }

    fun decode(context: Context, maxPx: Int = sizePx(context), plate: Boolean = true): Bitmap? = runCatching {
        val rows = PixelSprites.rows(PixelAvatarStore.current(context))
        val cell = ((maxPx * FILL) / PixelSprites.HEIGHT).toInt().coerceAtLeast(1)
        val spriteW = PixelSprites.WIDTH * cell
        val spriteH = PixelSprites.HEIGHT * cell
        val side = maxOf(maxPx, spriteW, spriteH)
        val left = (side - spriteW) / 2
        val top = (side - spriteH) / 2
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint().apply { isAntiAlias = false }
        if (plate) {
            val bg = android.graphics.Paint().apply { isAntiAlias = true; color = CompanionPlate.ARGB }
            val r = side * 0.22f
            canvas.drawRoundRect(0f, 0f, side.toFloat(), side.toFloat(), r, r, bg)
        }
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, code ->
                PixelSprites.color(code)?.let {
                    paint.color = android.graphics.Color.argb(255, (it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt())
                    canvas.drawRect((left + x * cell).toFloat(), (top + y * cell).toFloat(), (left + (x + 1) * cell).toFloat(), (top + (y + 1) * cell).toFloat(), paint)
                }
            }
        }
        bmp
    }.getOrNull()
}

/**
 * Character size that follows the screen instead of a fixed dp: [baseDp] is the size on a 360dp-wide
 * phone; it grows and shrinks with the screen width, within 0.8x to 1.6x so it never collapses
 * or takes over a tablet.
 */
@Composable
internal fun companionSizeFor(baseDp: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp {
    val widthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    return companionSizeFor(baseDp, widthDp)
}

internal fun companionSizeFor(baseDp: androidx.compose.ui.unit.Dp, screenWidthDp: Int): androidx.compose.ui.unit.Dp {
    val factor = (screenWidthDp / 360f).coerceIn(0.8f, 1.6f)
    return baseDp * factor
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



/**
 * The companion's play area: it wanders left and right on its own, reacts to a tap (wave, then
 * annoyed, then laughing when poked fast), can be picked up and dropped, sleeps at night, and
 * answers the app's context (prayer soon, task done, streak, low mood, long silence). Frames run
 * about 8 times a second only while the view is on screen and animations are on; otherwise one
 * still frame is drawn and nothing keeps running.
 */
@Composable
internal fun CompanionSpaceView(
    controller: CompanionController,
    kind: PixelAvatarKind,
    modifier: Modifier = Modifier,
    animationsEnabled: Boolean = true,
    signal: CompanionSignal = CompanionSignal(),
    onChangeLook: () -> Unit = {}
) {
    val world = remember { CompanionWorld() }
    var tick by remember { mutableLongStateOf(0L) }
    var reaction by remember { mutableStateOf(CompanionReaction.NONE) }
    var reactionUntil by remember { mutableLongStateOf(0L) }
    var nowMs by remember { mutableLongStateOf(0L) }
    val sleeping = CompanionRules.isNight(signal.hour)

    fun say(r: CompanionReaction, forMs: Long = 2500L) {
        reaction = r
        reactionUntil = nowMs + forMs
    }

    LaunchedEffect(animationsEnabled) {
        if (!animationsEnabled) return@LaunchedEffect
        val start = android.os.SystemClock.uptimeMillis()
        var last = start
        while (true) {
            delay(125)
            val t = android.os.SystemClock.uptimeMillis()
            nowMs = t - start
            world.step(t - last, nowMs, sleeping)
            last = t
            tick++
            if (reaction != CompanionReaction.NONE && nowMs >= reactionUntil) reaction = CompanionReaction.NONE
        }
    }
    LaunchedEffect(signal) {
        val r = CompanionRules.reactionFor(signal)
        if (r != CompanionReaction.NONE && r != CompanionReaction.SLEEP) say(r, 4000L)
    }
    val ctrlState by controller.state.collectAsState()
    LaunchedEffect(ctrlState) {
        when (ctrlState) {
            CompanionState.ACHIEVEMENT -> say(CompanionReaction.CELEBRATE)
            CompanionState.ENCOURAGEMENT -> say(CompanionReaction.ENCOURAGE)
            CompanionState.GREETING -> say(CompanionReaction.WAVE)
            else -> Unit
        }
        if (!ctrlState.loop && ctrlState != CompanionState.DISABLED) {
            delay(ctrlState.durationMillis)
            controller.returnToIdle(ctrlState)
        }
    }

    val base = PixelSprites.rows(kind)
    val awake = !sleeping
    var rows = if (!animationsEnabled || !awake || tick % 32L != 0L) base else PixelSprites.blink(base)
    if (sleeping) rows = PixelSprites.blink(base)
    var shift = 0f
    when (reaction) {
        CompanionReaction.WAVE, CompanionReaction.PRAYER -> if (animationsEnabled && tick % 2L == 0L) rows = PixelSprites.armsUp(rows)
        CompanionReaction.CELEBRATE, CompanionReaction.JUMP, CompanionReaction.LAUGH ->
            if (animationsEnabled) { rows = PixelSprites.armsUp(rows); shift = if (tick % 2L == 0L) -1.5f else 0f }
        CompanionReaction.ANNOYED -> if (animationsEnabled) shift = if (tick % 2L == 0L) -0.3f else 0.3f
        else -> if (animationsEnabled && !sleeping) shift = if (tick % 16L < 8L) 0f else -0.5f
    }
    shift -= world.lift
    val bubble = if (sleeping && reaction == CompanionReaction.NONE) CompanionReaction.SLEEP.bubble else reaction.bubble

    androidx.compose.foundation.layout.Box(
        modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { say(world.tap(nowMs)) },
                    onLongPress = { onChangeLook() }
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { world.pickUp() },
                    onDrag = { change, _ ->
                        change.consume()
                        world.dragTo(change.position.x / size.width.toFloat())
                    },
                    onDragEnd = { say(world.drop(nowMs)) },
                    onDragCancel = { world.drop(nowMs) }
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawSprite(rows, shift, 0, xFraction = world.x, mirror = !world.facingRight)
        }
        if (bubble != null) {
            androidx.compose.material3.Text(
                text = bubble,
                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                color = androidx.compose.ui.graphics.Color(0xFF101F30),
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.TopCenter)
                    .background(androidx.compose.ui.graphics.Color(0xFFF7F8FA), androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}
