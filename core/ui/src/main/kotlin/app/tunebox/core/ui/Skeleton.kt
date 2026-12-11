package app.tunebox.core.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Grey shapes where a page's content will be, with a soft sheen running across them, shown
 * while the page loads: the page keeps its layout, so nothing jumps when the content lands.
 */
@Composable
fun SkeletonPage(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    // One sweep shared by every shape, measured across the screen, so they shine together.
    val sweep = transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep",
    )
    CompositionLocalProvider(LocalSweep provides sweep) {
        Box(modifier.semantics { contentDescription = "Loading" }) { content() }
    }
}

private val LocalSweep = staticCompositionLocalOf<State<Float>?> { null }

/** A grey shape inside a [SkeletonPage]. */
@Composable
fun Bone(modifier: Modifier, shape: Shape = RoundedCornerShape(6.dp)) {
    val sweep = LocalSweep.current
    val base = MaterialTheme.colorScheme.surfaceVariant
    val shine = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
    val screen = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    Box(
        modifier
            .clip(shape)
            .background(base)
            // Read in the draw phase only: the sheen moves without recomposing anything.
            .drawBehind {
                val x = (sweep?.value ?: return@drawBehind) * screen
                drawRect(
                    Brush.linearGradient(
                        listOf(shine.copy(alpha = 0f), shine, shine.copy(alpha = 0f)),
                        start = Offset(x - screen * 0.4f, 0f),
                        end = Offset(x, size.height),
                    ),
                )
            },
    )
}

/** A shelf title. */
@Composable
fun BoneTitle(width: Dp = 160.dp, modifier: Modifier = Modifier) {
    Bone(modifier.padding(start = 16.dp, top = 24.dp, bottom = 16.dp).width(width).height(22.dp))
}

/** A song row's outline: art and two lines, as [SongRow] lays them out. */
@Composable
fun BoneSongRow(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Bone(Modifier.size(52.dp))
        Column(Modifier.padding(start = 12.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Bone(Modifier.fillMaxWidth(0.6f).height(14.dp))
            Bone(Modifier.fillMaxWidth(0.4f).height(12.dp))
        }
    }
}

/** A row of square cards with their titles, as a shelf of albums shows them. */
@Composable
fun BoneCardRow(round: Boolean = false, modifier: Modifier = Modifier) {
    Row(modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(3) {
            Column {
                Bone(Modifier.size(150.dp), if (round) CircleShape else RoundedCornerShape(6.dp))
                Spacer(Modifier.height(10.dp))
                Bone(Modifier.width(110.dp).height(14.dp))
                Spacer(Modifier.height(6.dp))
                Bone(Modifier.width(70.dp).height(12.dp))
            }
        }
    }
}

/** Home while it loads: a grid of quick picks, then shelves of cards. */
@Composable
fun HomeSkeleton(modifier: Modifier = Modifier) {
    SkeletonPage(modifier.fillMaxSize()) {
        Column {
            BoneTitle(140.dp)
            // The quick picks grid: three by three, as QuickPicksGrid lays it out.
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(3) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(3) { Bone(Modifier.weight(1f).aspectRatio(1f), RoundedCornerShape(8.dp)) }
                    }
                }
            }
            BoneTitle(180.dp)
            BoneCardRow()
        }
    }
}

/** A list of songs while it loads (search results, a playlist's songs). */
@Composable
fun SongListSkeleton(modifier: Modifier = Modifier, rows: Int = 8) {
    SkeletonPage(modifier.fillMaxWidth()) {
        Column { repeat(rows) { BoneSongRow() } }
    }
}

/** An album or playlist while it loads: the big cover, title lines, the buttons, then songs. */
@Composable
fun CollectionSkeleton(modifier: Modifier = Modifier) {
    SkeletonPage(modifier.fillMaxSize()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Bone(Modifier.size(220.dp))
            Spacer(Modifier.height(20.dp))
            Bone(Modifier.width(200.dp).height(22.dp))
            Spacer(Modifier.height(10.dp))
            Bone(Modifier.width(130.dp).height(16.dp))
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Bone(Modifier.width(110.dp).height(40.dp), CircleShape)
                Bone(Modifier.width(110.dp).height(40.dp), CircleShape)
            }
            Spacer(Modifier.height(12.dp))
            repeat(5) { BoneSongRow() }
        }
    }
}

/** An artist while it loads: the square photo, the name, then a shelf of songs. */
@Composable
fun ArtistSkeleton(modifier: Modifier = Modifier) {
    SkeletonPage(modifier.fillMaxSize()) {
        Column {
            Bone(Modifier.fillMaxWidth().aspectRatio(1.6f), RoundedCornerShape(0.dp))
            Bone(Modifier.padding(start = 24.dp, top = 16.dp).width(220.dp).height(34.dp))
            BoneTitle(100.dp)
            repeat(4) { BoneSongRow() }
        }
    }
}

/** Cards two to a row while they load, as [CardGrid] lays them out. */
@Composable
fun CardGridSkeleton(modifier: Modifier = Modifier) {
    SkeletonPage(modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(3) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(2) {
                        Column(Modifier.weight(1f)) {
                            Bone(Modifier.fillMaxWidth().aspectRatio(1f))
                            Spacer(Modifier.height(10.dp))
                            Bone(Modifier.fillMaxWidth(0.7f).height(14.dp))
                        }
                    }
                }
            }
        }
    }
}
