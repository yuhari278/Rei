package app.tunebox.feature.settings

import android.app.Application
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import app.tunebox.core.ui.FilterChip
import androidx.compose.material3.Icon
import app.tunebox.core.ui.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import app.tunebox.core.ui.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tunebox.core.data.EqualizerSettings
import app.tunebox.core.data.Settings
import app.tunebox.core.player.EqualizerInfo
import app.tunebox.core.ui.LocalBottomBarPadding
import app.tunebox.core.ui.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

class EqualizerViewModel(private val settings: Settings, app: Application) : ViewModel() {
    val equalizer = settings.equalizer.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** What the phone's equalizer offers; loading while null, [Unavailable] if it has none. */
    sealed interface Info {
        data object Loading : Info
        data object Unavailable : Info
        data class Ready(val info: EqualizerInfo) : Info
    }

    private val _info = MutableStateFlow<Info>(Info.Loading)
    val info: StateFlow<Info> = _info

    init {
        viewModelScope.launch {
            val probed = withContext(Dispatchers.Default) { EqualizerInfo.probe(app) }
            _info.value = probed?.let(Info::Ready) ?: Info.Unavailable
        }
    }

    fun save(eq: EqualizerSettings) {
        viewModelScope.launch { settings.setEqualizer(eq) }
    }
}

/**
 * The equalizer: on or off, a curve of how songs will sound, a fader per band and one for bass
 * boost, and the phone's presets. Changes apply to what's playing as soon as a fader is let go.
 */
@Composable
fun EqualizerScreen(onBack: () -> Unit, viewModel: EqualizerViewModel = koinViewModel()) {
    val eq = viewModel.equalizer.collectAsStateWithLifecycle().value
    val info by viewModel.info.collectAsStateWithLifecycle()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = LocalBottomBarPadding.current),
    ) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
            }
            Text("Equalizer", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp).weight(1f))
            if (eq != null && info is EqualizerViewModel.Info.Ready) {
                Switch(
                    checked = eq.enabled,
                    onCheckedChange = { viewModel.save(eq.copy(enabled = it)) },
                    modifier = Modifier.padding(end = 16.dp),
                )
            }
        }
        when (val state = info) {
            EqualizerViewModel.Info.Loading -> Unit
            EqualizerViewModel.Info.Unavailable -> Text(
                "This phone doesn't offer an equalizer to apps.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
            is EqualizerViewModel.Info.Ready -> if (eq != null) Controls(state.info, eq, viewModel::save)
        }
    }
}

private val CURVE_HEIGHT = 96.dp
private val FADER_HEIGHT = 220.dp
private val LABEL_HEIGHT = 20.dp
private val SIDE_COLUMN = 52.dp

@Composable
private fun Controls(info: EqualizerInfo, eq: EqualizerSettings, onChange: (EqualizerSettings) -> Unit) {
    val bands = info.bandFrequencies.size
    // Saved on another phone (other bands), or never set: flat.
    val levels = eq.bandLevels.takeIf { it.size == bands } ?: List(bands) { 0 }
    val on = eq.enabled
    val min = info.minLevel.toFloat()
    val max = info.maxLevel.toFloat()
    val scope = rememberCoroutineScope()

    // What was last sent: controls let go in the same moment (two fingers, say the bass and
    // a band) each build on the other's change, not on the same stale copy.
    val latest = remember(eq) { arrayOf(eq.copy(bandLevels = levels)) }
    fun send(change: (EqualizerSettings) -> EqualizerSettings) {
        latest[0] = change(latest[0])
        onChange(latest[0])
    }

    // Each band glides to a new preset; a band under a finger follows it exactly.
    val gliding = remember(bands) { List(bands) { Animatable(levels[it].toFloat()) } }
    val held = remember { mutableStateMapOf<Int, Float>() }
    LaunchedEffect(levels) {
        levels.forEachIndexed { i, level ->
            launch { gliding[i].animateTo(level.toFloat(), spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) }
        }
    }
    val shown: (Int) -> Float = { held[it] ?: gliding[it].value }

    AnimatedVisibility(!on, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Text(
            "Turn the equalizer on to change how songs sound.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        )
    }
    val panel = MaterialTheme.colorScheme.surfaceContainerLow
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(panel)
            .padding(start = 4.dp, end = 12.dp, top = 16.dp, bottom = 12.dp),
    ) {
        // The left column: the curve's scale, and under it the bass fader.
        Column(Modifier.width(SIDE_COLUMN), horizontalAlignment = Alignment.CenterHorizontally) {
            Scale(min, max, Modifier.fillMaxWidth().height(CURVE_HEIGHT))
            Spacer(Modifier.height(12.dp))
            if (info.hasBassBoost) {
                var bass by remember(eq.bassBoost) { mutableFloatStateOf(eq.bassBoost / 10f) }
                Fader(
                    value = bass,
                    range = 0f..100f,
                    origin = 0f,
                    step = 5f,
                    enabled = on,
                    ring = panel,
                    valueText = if (bass.roundToInt() == 0) "Off" else "${bass.roundToInt()}%",
                    label = "Bass",
                    description = "Bass boost",
                    onValueChange = { bass = it },
                    onValueChangeFinished = { send { it.copy(bassBoost = (bass * 10).roundToInt()) } },
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            ResponseCurve(
                bands = bands,
                level = shown,
                min = min,
                max = max,
                enabled = on,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(CURVE_HEIGHT)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                info.bandFrequencies.forEachIndexed { band, hz ->
                    val value = shown(band)
                    Fader(
                        value = value,
                        range = min..max,
                        origin = 0f.coerceIn(min, max),
                        step = 100f, // whole dB: the levels are in millibels
                        enabled = on,
                        ring = panel,
                        valueText = dbText(value),
                        label = frequencyLabel(hz),
                        description = "${frequencyLabel(hz)}Hz band",
                        onValueChange = { held[band] = it },
                        onValueChangeFinished = {
                            val now = held[band] ?: return@Fader
                            // Moving a band makes it your own setting, no longer the preset.
                            send { it.copy(preset = null, bandLevels = it.bandLevels.toMutableList().also { l -> l[band] = now.roundToInt() }) }
                            scope.launch {
                                gliding[band].snapTo(now)
                                held.remove(band)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
    if (info.presets.isNotEmpty()) {
        val chips = rememberLazyListState()
        // Bring a picked preset fully into view; "Custom" is the first chip.
        LaunchedEffect(eq.preset) {
            val index = info.presets.indexOfFirst { it.first == eq.preset } + 1
            val item = chips.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
            val fits = item != null && item.offset >= chips.layoutInfo.viewportStartOffset &&
                item.offset + item.size <= chips.layoutInfo.viewportEndOffset
            if (!fits) chips.animateScrollToItem((index - 1).coerceAtLeast(0))
        }
        LazyRow(
            state = chips,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "custom") {
                FilterChip(
                    selected = eq.preset == null,
                    onClick = { send { it.copy(preset = null) } },
                    label = { Text("Custom") },
                    enabled = on,
                )
            }
            items(info.presets, key = { it.first }) { (name, presetLevels) ->
                FilterChip(
                    selected = eq.preset == name,
                    onClick = { send { it.copy(preset = name, bandLevels = presetLevels) } },
                    label = { Text(name) },
                    enabled = on,
                )
            }
        }
    }
    TextButton(
        onClick = { send { it.copy(preset = null, bandLevels = List(bands) { 0 }, bassBoost = 0) } },
        enabled = on,
        modifier = Modifier.padding(horizontal = 12.dp),
    ) { Text("Reset to flat") }
}

/** The curve's dB scale: the top, 0 and the bottom. */
@Composable
private fun Scale(min: Float, max: Float, modifier: Modifier) {
    val style = MaterialTheme.typography.labelSmall
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Box(modifier.padding(vertical = 2.dp)) {
        Text(dbText(max) + " dB", style = style, color = color, modifier = Modifier.align(Alignment.TopCenter))
        Text("0", style = style, color = color, modifier = Modifier.align(Alignment.Center))
        Text(dbText(min) + " dB", style = style, color = color, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

/**
 * How songs will sound: a smooth line through every band's level, filled to 0 dB, with each
 * band's point right above its fader. Read only while drawing, so it redraws without
 * recomposing as faders move.
 */
@Composable
private fun ResponseCurve(bands: Int, level: (Int) -> Float, min: Float, max: Float, enabled: Boolean, modifier: Modifier) {
    val line = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val currentLevel by rememberUpdatedState(level)
    val curve = remember { Path() }
    val fill = remember { Path() }
    Spacer(
        modifier.drawBehind {
            if (bands == 0) return@drawBehind
            val pad = 8.dp.toPx()
            fun y(v: Float) = pad + (1f - (v - min) / (max - min)) * (size.height - 2 * pad)
            val xs = FloatArray(bands) { size.width * (it + 0.5f) / bands }
            val ys = FloatArray(bands) { y(currentLevel(it)) }
            val zero = y(0f.coerceIn(min, max))
            val hair = 1.dp.toPx()
            xs.forEach { drawLine(grid.copy(alpha = 0.5f), Offset(it, 0f), Offset(it, size.height), hair) }
            drawLine(
                grid,
                Offset(0f, zero),
                Offset(size.width, zero),
                hair,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
            )
            curve.reset()
            curve.moveTo(0f, ys[0])
            curve.lineTo(xs[0], ys[0])
            for (i in 1 until bands) {
                val mid = (xs[i - 1] + xs[i]) / 2
                curve.cubicTo(mid, ys[i - 1], mid, ys[i], xs[i], ys[i])
            }
            curve.lineTo(size.width, ys[bands - 1])
            fill.reset()
            fill.addPath(curve)
            fill.lineTo(size.width, zero)
            fill.lineTo(0f, zero)
            fill.close()
            drawPath(fill, line.copy(alpha = 0.22f))
            drawPath(curve, line, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            for (i in 0 until bands) drawCircle(line, 3.5.dp.toPx(), Offset(xs[i], ys[i]))
        },
    )
}

/**
 * A vertical fader: its value on top, its name underneath. The track fills from [origin] to the
 * value. Drag the knob, or tap anywhere on the track to jump there. Moves in [step]s, with a
 * light tick at each one.
 */
@Composable
private fun Fader(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    origin: Float,
    step: Float,
    enabled: Boolean,
    ring: Color,
    valueText: String,
    label: String,
    description: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val tick = MaterialTheme.colorScheme.outlineVariant
    val haptics = LocalHapticFeedback.current
    // Touched and dragged are kept apart: the tap detector lets go as a drag takes over.
    var pressed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val knob by animateFloatAsState(if (pressed || dragging) 1f else 0f, label = "knob")
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val finish by rememberUpdatedState(onValueChangeFinished)
    val span = range.endInclusive - range.start

    fun snap(v: Float) = ((v / step).roundToInt() * step).coerceIn(range.start, range.endInclusive)
    fun moveTo(v: Float) {
        val snapped = snap(v)
        if (snapped != snap(current)) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            change(snapped)
        }
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            valueText,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled && abs(value - origin) >= step / 2) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.height(LABEL_HEIGHT),
        )
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(FADER_HEIGHT)
                .semantics {
                    contentDescription = description
                    stateDescription = valueText
                    progressBarRangeInfo = ProgressBarRangeInfo(value, range, steps = (span / step).roundToInt() - 1)
                    if (enabled) {
                        setProgress { target ->
                            change(snap(target))
                            finish()
                            true
                        }
                    }
                }
                .pointerInput(enabled, range) {
                    if (!enabled) return@pointerInput
                    val inset = 14.dp.toPx()
                    fun valueAt(y: Float) =
                        range.start + (1f - ((y - inset) / (size.height - 2 * inset)).coerceIn(0f, 1f)) * span
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            tryAwaitRelease()
                            pressed = false
                        },
                        onTap = {
                            moveTo(valueAt(it.y))
                            finish()
                        },
                    )
                }
                .pointerInput(enabled, range) {
                    if (!enabled) return@pointerInput
                    val inset = 14.dp.toPx()
                    val usable = size.height - 2 * inset
                    // Where the finger would put the value: relative, so grabbing the knob
                    // slightly off-centre doesn't make it jump.
                    var target = 0f
                    detectVerticalDragGestures(
                        onDragStart = { at ->
                            dragging = true
                            val knobY = inset + (1f - (current - range.start) / span) * usable
                            target = if (abs(at.y - knobY) > 24.dp.toPx()) {
                                range.start + (1f - ((at.y - inset) / usable).coerceIn(0f, 1f)) * span
                            } else {
                                current
                            }
                            moveTo(target)
                        },
                        onDragEnd = {
                            dragging = false
                            finish()
                        },
                        onDragCancel = {
                            dragging = false
                            finish()
                        },
                        onVerticalDrag = { change, dy ->
                            change.consume()
                            target = (target - dy / usable * span).coerceIn(range.start, range.endInclusive)
                            moveTo(target)
                        },
                    )
                }
                .drawBehind {
                    val inset = 14.dp.toPx()
                    val usable = size.height - 2 * inset
                    fun y(v: Float) = inset + (1f - (v - range.start) / span) * usable
                    val cx = size.width / 2
                    val width = 6.dp.toPx()
                    // Ten even marks, the origin's a little longer.
                    for (i in 0..10) {
                        val ty = inset + usable * i / 10f
                        val half = 7.dp.toPx()
                        drawLine(tick, Offset(cx - half, ty), Offset(cx + half, ty), 1.dp.toPx())
                    }
                    val oy = y(origin)
                    drawLine(tick, Offset(cx - 11.dp.toPx(), oy), Offset(cx + 11.dp.toPx(), oy), 1.5.dp.toPx())
                    drawLine(track, Offset(cx, inset), Offset(cx, size.height - inset), width, StrokeCap.Round)
                    val vy = y(value)
                    if (abs(vy - oy) > 0.5f) drawLine(accent, Offset(cx, oy), Offset(cx, vy), width, StrokeCap.Round)
                    val radius = (10f + 4f * knob).dp.toPx()
                    drawCircle(ring, radius + 3.dp.toPx(), Offset(cx, vy))
                    drawCircle(accent, radius, Offset(cx, vy))
                },
        )
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.height(LABEL_HEIGHT),
        )
    }
}

/** Band centres, short enough to fit under a fader: "60", "910", "3.6k", "14k". */
private fun frequencyLabel(hz: Int): String = when {
    hz < 1000 -> "$hz"
    hz < 10_000 -> "${"%.1f".format(hz / 1000f).removeSuffix(".0")}k"
    else -> "${(hz / 1000f).roundToInt()}k"
}

/** Millibels as "+3", "0", "-6" (dB). */
private fun dbText(millibels: Float): String {
    val db = (millibels / 100f).roundToInt()
    return if (db > 0) "+$db" else "$db"
}
