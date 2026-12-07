package com.focusstudy.poc.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.File

/** Same three looks and the same sprites as the Android app (copied from its PixelCompanion.kt). */
internal enum class PixelAvatarKind(val key: Int, val label: String) {
    BOY(0, "ولد"),
    GIRL(1, "بنت"),
    HIJAB(2, "بنت بحجاب");

    companion object {
        fun from(key: Int): PixelAvatarKind = entries.firstOrNull { it.key == key } ?: BOY
    }
}

/** Selected look, saved in the data folder like the theme pack. */
internal object PixelAvatarStore {
    private fun file() = File(SyncStore.dataDir(), "pixel_avatar.txt")
    var current by mutableStateOf(load())
        private set

    private fun load(): PixelAvatarKind =
        runCatching { PixelAvatarKind.from(file().readText().trim().toInt()) }.getOrDefault(PixelAvatarKind.BOY)

    /** The saved key, or null when the person never picked a look. */
    fun explicitKey(): Int? = runCatching { file().readText().trim().toInt() }.getOrNull()

    fun select(kind: PixelAvatarKind) {
        current = kind
        runCatching { file().apply { parentFile?.mkdirs() }.writeText(kind.key.toString()) }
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


private fun DrawScope.drawSprite(rows: List<String>, yShiftCells: Float, xFraction: Float? = null, mirror: Boolean = false) {
    val cell = kotlin.math.floor(minOf(size.width / PixelSprites.WIDTH, size.height / (PixelSprites.HEIGHT + 2))).coerceAtLeast(1f)
    val left = if (xFraction == null) (size.width - cell * PixelSprites.WIDTH) / 2f else (size.width - cell * PixelSprites.WIDTH) * xFraction
    val top = (size.height - cell * PixelSprites.HEIGHT) / 2f + yShiftCells * cell
    // Sand plate: the teal/navy sprite blends into dark slate; the plate gives it a light field in every theme.
    val plateColor = androidx.compose.ui.graphics.Color(0xFFEADFC8)
    if (xFraction == null) {
        val r = minOf(size.width, size.height) * 0.22f
        drawRoundRect(plateColor, size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r))
    } else {
        val pad = cell * 1.5f
        drawRoundRect(
            plateColor,
            topLeft = androidx.compose.ui.geometry.Offset(left - pad, top - pad),
            size = androidx.compose.ui.geometry.Size(cell * PixelSprites.WIDTH + 2 * pad, cell * PixelSprites.HEIGHT + 2 * pad),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(cell * 3f, cell * 3f),
        )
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
}

/** The companion: blinks about every 4 s, one frame per 125 ms only while it is on screen. */
@Composable
internal fun PixelCompanionView(kind: PixelAvatarKind, modifier: Modifier = Modifier) {
    var tick by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { delay(125); tick++ } }
    val base = PixelSprites.rows(kind)
    val rows = if (tick % 32L == 0L) PixelSprites.blink(base) else base
    Canvas(modifier) { drawSprite(rows, if (tick % 16L < 8L) 0f else -0.5f) }
}

/** Settings card: pick the character any time. The choice applies at once. */
@Composable
internal fun CompanionPickerCard() {
    val selected = PixelAvatarStore.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("شكل الرفيق", fontWeight = FontWeight.Bold)
            Text("اختر شخصية الرفيق الصغير. التغيير فوري، وتقدر تغيّره في أي وقت.", fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (kind in PixelAvatarKind.entries) {
                    Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        PixelCompanionView(kind, Modifier.size(width = 80.dp, height = 110.dp))
                        if (kind == selected) Button(onClick = {}) { Text(kind.label) }
                        else OutlinedButton(onClick = { PixelAvatarStore.select(kind) }) { Text(kind.label) }
                    }
                }
            }
            var voiceStyle by remember { mutableStateOf(CharacterVoiceDesktop.style) }
            Text("صوت الرفيق", fontWeight = FontWeight.Medium)
            Text("يتكلم بصوت ويندوز المدمج، بلا تسجيلات ولا اتصال. اختر ولدًا أو بنتًا، أو أوقفه. لا يتكلم أثناء التركيز.", fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf<CompanionVoiceStyle?>(null, CompanionVoiceStyle.BOY, CompanionVoiceStyle.GIRL).forEach { opt ->
                    androidx.compose.material3.FilterChip(
                        selected = voiceStyle == opt,
                        onClick = {
                            voiceStyle = opt
                            CharacterVoiceDesktop.style = opt
                            if (opt != null) CharacterVoiceDesktop.preview(opt)
                        },
                        label = { Text(opt?.label ?: "بلا صوت") }
                    )
                }
            }
        }
    }
}

/**
 * The companion's play area on Windows: same rules as Android (wander, tap, poke, drag and drop,
 * night sleep, context reactions). Frames tick about 8 times a second only while the view is
 * composed, so a hidden screen costs nothing.
 */
@Composable
internal fun CompanionSpaceView(
    kind: PixelAvatarKind,
    modifier: Modifier = Modifier,
    signal: CompanionSignal = CompanionSignal(),
    onChangeLook: () -> Unit = {},
) {
    val world = remember { CompanionWorld() }
    var tick by remember { mutableLongStateOf(0L) }
    var nowMs by remember { mutableLongStateOf(0L) }
    var reaction by remember { mutableStateOf(CompanionReaction.NONE) }
    var reactionUntil by remember { mutableLongStateOf(0L) }
    val sleeping = CompanionRules.isNight(signal.hour)

    fun say(r: CompanionReaction, forMs: Long = 2500L) { reaction = r; reactionUntil = nowMs + forMs }

    LaunchedEffect(sleeping) {
        val start = System.nanoTime() / 1_000_000L
        var last = start
        while (true) {
            delay(125)
            val t = System.nanoTime() / 1_000_000L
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

    val base = PixelSprites.rows(kind)
    var rows = if (sleeping || tick % 32L == 0L) PixelSprites.blink(base) else base
    var shift = 0f
    when (reaction) {
        CompanionReaction.WAVE, CompanionReaction.PRAYER -> if (tick % 2L == 0L) rows = PixelSprites.armsUp(rows)
        CompanionReaction.CELEBRATE, CompanionReaction.JUMP, CompanionReaction.LAUGH -> {
            rows = PixelSprites.armsUp(rows); shift = if (tick % 2L == 0L) -1.5f else 0f
        }
        CompanionReaction.ANNOYED -> shift = if (tick % 2L == 0L) -0.3f else 0.3f
        else -> if (!sleeping) shift = if (tick % 16L < 8L) 0f else -0.5f
    }
    shift -= world.lift
    val bubble = if (sleeping && reaction == CompanionReaction.NONE) CompanionReaction.SLEEP.bubble else reaction.bubble

    Box(
        modifier
            .pointerInput(Unit) {
                detectTapGestures(onTap = { say(world.tap(nowMs)) }, onLongPress = { onChangeLook() })
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { world.pickUp() },
                    onDrag = { change, _ -> change.consume(); world.dragTo(change.position.x / size.width.toFloat()) },
                    onDragEnd = { say(world.drop(nowMs)) },
                    onDragCancel = { world.drop(nowMs) },
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) { drawSprite(rows, shift, xFraction = world.x, mirror = !world.facingRight) }
        if (bubble != null) {
            Text(
                bubble,
                fontSize = 12.sp,
                color = Color(0xFF101F30),
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.TopCenter)
                    .background(Color(0xFFF7F8FA), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}
