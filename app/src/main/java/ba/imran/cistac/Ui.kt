package ba.imran.cistac

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// Komponente preuzete iz Rasporeda (isti izgled): kartice, pilule, zupčanik, povuci za osvježavanje, ulaz kartica.

val Tnum = TextStyle(fontFeatureSettings = "tnum")

/** Mala siva oznaka iznad velikog podebljanog naslova, desno zupčanik. */
@Composable
fun Header(label: String, title: String, modifier: Modifier = Modifier, gear: ((Offset) -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    Row(modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = c.onSurfaceVariant, fontSize = 14.sp)
            Text(title, fontSize = 32.sp, fontWeight = FontWeight.Bold, color = c.onSurface, lineHeight = 38.sp)
        }
        gear?.let { Gear(it) }
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer), content = content)

@Composable
fun Label(text: String, modifier: Modifier = Modifier) =
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = modifier.padding(start = 4.dp, top = 24.dp, bottom = 8.dp))

@Composable
fun Note(text: String, modifier: Modifier = Modifier) =
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = modifier.padding(horizontal = 4.dp, vertical = 8.dp))

/** Red izbora: odabrani je ispunjen primarnom bojom. */
@Composable
fun Pills(count: Int, selected: Int, onSelect: (Int) -> Unit, item: @Composable (Int, Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surfaceContainer).padding(4.dp)) {
        repeat(count) { i ->
            val bg by animateColorAsState(if (i == selected) c.primary else Color.Transparent, label = "pill")
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(bg).clickable { onSelect(i) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) { item(i, i == selected) }
        }
    }
}

/** Red u Postavkama: naslov (šta je) + podnaslov (šta će se desiti). */
@Composable
fun Setting(title: String, sub: String? = null, color: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) =
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(title, fontSize = 16.sp, color = color)
        sub?.let { Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }

@Composable
fun Div() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

/** Dugme u krugu (nazad, poništi…), iOS fazon. */
@Composable
fun Round(icon: Int, desc: String, modifier: Modifier = Modifier, size: Int = 44, bg: Color = MaterialTheme.colorScheme.surfaceContainerHigh, tint: Color = MaterialTheme.colorScheme.onSurface, enabled: Boolean = true, onClick: () -> Unit) =
    Box(
        modifier.size(size.dp).graphicsLayer { alpha = if (enabled) 1f else 0.4f }.clip(CircleShape).background(bg).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), desc, tint = tint, modifier = Modifier.size((size / 2).dp)) }

/** Zupčanik za Postavke: lagano se zavrti kad se ekran pojavi i kad ga dodirneš. */
@Composable
fun Gear(open: (Offset) -> Unit) {
    val turn = remember { Animatable(-120f) }
    val scope = rememberCoroutineScope()
    var center by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(Unit) { turn.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = 120f)) }
    IconButton(
        modifier = Modifier.onGloballyPositioned { center = it.boundsInRoot().center },
        onClick = { open(center); scope.launch { turn.animateTo(turn.value + 180f, tween(480, easing = FastOutSlowInEasing)) } },
    ) {
        Icon(painterResource(R.drawable.ic_gear), "Postavke", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.graphicsLayer { rotationZ = turn.value })
    }
}

/** Donja traka: plutajuća, ravna; pilula ispod odabranog taba prati prst dok se prevlači. */
@Composable
fun TabBar(tabs: PagerState, modifier: Modifier, badge: Int) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val item = 88.dp
    val haptic = LocalHapticFeedback.current
    var settled by remember { mutableIntStateOf(tabs.settledPage) }
    LaunchedEffect(tabs.settledPage) { if (tabs.settledPage != settled) { settled = tabs.settledPage; haptic.performHapticFeedback(HapticFeedbackType.SegmentTick) } }
    Box(modifier.navigationBarsPadding().padding(bottom = 12.dp).clip(RoundedCornerShape(32.dp)).background(c.surfaceContainerHigh).padding(6.dp)) {
        Box(Modifier.matchParentSize()) {
            Box(
                Modifier.offset { IntOffset(((tabs.currentPage + tabs.currentPageOffsetFraction) * item.toPx()).roundToInt(), 0) }
                    .width(item).fillMaxHeight().clip(RoundedCornerShape(26.dp)).background(c.secondaryContainer),
            )
        }
        Row {
            listOf(R.drawable.ic_albums to "Albumi", R.drawable.ic_home to "Početna", R.drawable.ic_trash to "Kanta").forEachIndexed { i, (icon, name) ->
                val sel = tabs.currentPage == i
                val tint by animateColorAsState(if (sel) c.onSecondaryContainer else c.onSurfaceVariant, label = "tab")
                val pop by animateFloatAsState(if (sel) 1.12f else 1f, spring(dampingRatio = 0.4f, stiffness = 400f), label = "pop")
                Column(
                    Modifier.width(item).clip(RoundedCornerShape(26.dp)).clickable { scope.launch { tabs.animateScrollToPage(i) } }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box {
                        Icon(painterResource(icon), name, tint = tint, modifier = Modifier.size(24.dp).graphicsLayer { scaleX = pop; scaleY = pop })
                        if (i == 2 && badge > 0) Box(
                            Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-4).dp).clip(CircleShape).background(c.error).padding(horizontal = 5.dp),
                        ) { Text(if (badge > 99) "99+" else "$badge", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = c.onError, style = Tnum) }
                    }
                    Text(name, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = tint)
                }
            }
        }
    }
}

/** Prsten za "povuci za osvježavanje": puni se dok vučeš, vrti se dok učitava. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PullRing(state: PullToRefreshState, refreshing: Boolean, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val armed = state.distanceFraction >= 1f
    LaunchedEffect(armed) { if (armed && !refreshing) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }
    if (state.distanceFraction <= 0f && !refreshing) return
    val spin by rememberInfiniteTransition(label = "spin").animateFloat(0f, 360f, infiniteRepeatable(tween(800, easing = LinearEasing)), label = "spin")
    Canvas(
        modifier.statusBarsPadding().padding(top = 16.dp).size(40.dp).graphicsLayer {
            val grow = state.distanceFraction.coerceIn(0f, 1f)
            alpha = if (refreshing) 1f else grow
            scaleX = 0.5f + 0.5f * grow; scaleY = scaleX
            rotationZ = if (refreshing) spin else 270f * grow
        },
    ) {
        val grow = state.distanceFraction.coerceIn(0f, 1f)
        val sw = 4.dp.toPx()
        val arc = Size(size.width - sw, size.height - sw)
        drawArc(c.surfaceVariant, 0f, 360f, false, Offset(sw / 2, sw / 2), arc, style = Stroke(sw))
        drawArc(c.primary, -90f, if (refreshing) 100f else 330f * grow, false, Offset(sw / 2, sw / 2), arc, style = Stroke(sw, cap = StrokeCap.Round))
    }
}

/** Povuci za osvježavanje: cijeli ekran klizi za prstom; [content] dobija modifier koji ga pomjera (čita se u draw fazi). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullRefresh(busy: Boolean, onRefresh: () -> Unit, content: @Composable (Modifier) -> Unit) {
    val pull = rememberPullToRefreshState()
    val rest by animateFloatAsState(if (busy) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 300f), label = "rest")
    PullToRefreshBox(busy, onRefresh, Modifier.fillMaxSize(), state = pull, indicator = { PullRing(pull, busy, Modifier.align(Alignment.TopCenter)) }) {
        content(Modifier.graphicsLayer { translationY = maxOf(pull.distanceFraction.coerceIn(0f, 1.6f), rest) * 72.dp.toPx() })
    }
}

/** Mekani ulaz: kartica izroni odozdo s malim zakašnjenjem po redu ([i]). */
fun Modifier.appear(i: Int) = composed {
    val k = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(40L * i.coerceAtMost(8)); k.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 260f)) }
    graphicsLayer { alpha = k.value.coerceIn(0f, 1f); translationY = (1 - k.value) * 24.dp.toPx() }
}

/** Ravna traka napretka. */
@Composable
fun Progress(f: Float, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val a by animateFloatAsState(f, label = "progress")
    Box(modifier.fillMaxWidth().clip(CircleShape).background(c.surfaceContainerHighest)) {
        Box(Modifier.fillMaxWidth(a.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(c.primary))
    }
}

// Shared element (naslovna slika albuma → swipe ekran): scope se prenosi kroz CompositionLocal.
@OptIn(ExperimentalSharedTransitionApi::class)
class Shared(val scope: SharedTransitionScope, val anim: AnimatedVisibilityScope)

val LocalShared = compositionLocalOf<Shared?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.shared(key: String) = composed {
    val s = LocalShared.current ?: return@composed this
    with(s.scope) { this@composed.sharedBounds(rememberSharedContentState(key), s.anim, clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(24.dp))) }
}

