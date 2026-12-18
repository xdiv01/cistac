package ba.imran.cistac

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.StrokeCap
import androidx.media3.exoplayer.SeekParameters
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.modifiers.resizeWithContentScale
import androidx.media3.ui.compose.state.rememberPresentationState
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

private val MONTHS = listOf("januar", "februar", "mart", "april", "maj", "juni", "juli", "august", "septembar", "oktobar", "novembar", "decembar")

/**
 * Pregled jedne po jedne stavke. Povlačenje živi u Animatable i čita se samo u graphicsLayer (draw faza),
 * pa se ekran ne preračunava na svaki frame.
 */
@Composable
fun Swipe(vm: Gallery, onBack: () -> Unit, toTrash: () -> Unit) {
    val s = vm.session ?: return
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val tick = vm.tick
    val up = remember(s, tick) { s.upcoming(4) }
    val done = remember(s, tick) { s.done }
    val front = up.getOrNull(0)

    val drag = remember(s) { Animatable(Offset.Zero, Offset.VectorConverter) }
    var box by remember { mutableStateOf(IntSize(1, 1)) }
    val threshold = box.width * 0.28f
    var flying by remember { mutableStateOf(false) }

    // Haptika jednom, kad povlačenje pređe prag (derivedStateOf: recompose samo kad se to promijeni).
    val over by remember { derivedStateOf { abs(drag.value.x) > box.width * 0.28f } }
    LaunchedEffect(over) { if (over && !flying) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }

    fun commit(m: Media, dir: Int) {
        if (flying) return
        flying = true
        scope.launch {
            drag.animateTo(Offset(dir * box.width * 1.5f, drag.value.y), tween(200, easing = FastOutLinearInEasing))
            vm.decide(m, keep = dir > 0)
            drag.snapTo(Offset.Zero)
            flying = false
        }
    }

    fun release(m: Media, vx: Float) {
        val x = drag.value.x
        val dir = when {
            x > threshold || (vx > 1800f && x > 0) -> 1
            x < -threshold || (vx < -1800f && x < 0) -> -1
            else -> 0
        }
        if (dir == 0) scope.launch { drag.animateTo(Offset.Zero, spring(dampingRatio = 0.62f, stiffness = 380f)) } else commit(m, dir)
    }

    fun undo() {
        if (flying) return
        val was = vm.undo() ?: return
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        // Vraćena kartica uleti s one strane na koju je otišla.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            drag.snapTo(Offset(if (was == KEEP) box.width * 1.5f else -box.width * 1.5f, 0f))
            drag.animateTo(Offset.Zero, spring(dampingRatio = 0.75f, stiffness = 320f))
        }
    }

    // Jedan plejer za cijeli ekran, u petlji. Zvuk je prekidač: ostaje kakav jeste dok ga ne promijeniš (pamti se i za sljedeći put).
    val player = remember {
        ExoPlayer.Builder(ctx).build().apply { repeatMode = Player.REPEAT_MODE_ONE; setSeekParameters(SeekParameters.CLOSEST_SYNC) } // brzo premotavanje
    }
    DisposableEffect(Unit) { onDispose { player.release() } }
    val sound = vm.sound
    LaunchedEffect(sound) { player.volume = if (sound) 1f else 0f }
    LaunchedEffect(vm.speed) { player.setPlaybackSpeed(vm.speed) }
    fun toggleSound() { vm.toggleSound(); haptic.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    // Video koji telefon ne zna pustiti (rijedak kodek, oštećen fajl): poruka umjesto crnog ekrana.
    var failed by remember { mutableStateOf<String?>(null) } // mediaId videa koji nije pošao
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { failed = player.currentMediaItem?.mediaId }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    LaunchedEffect(front?.id) {
        if (front?.video == true) {
            player.setMediaItem(MediaItem.Builder().setUri(front.uri).setMediaId("${front.id}").build()); player.prepare(); player.play()
        } else player.stop()
    }

    // Predučitaj sljedeće slike smanjene na veličinu kartice (isti zahtjev = isti ključ u kešu).
    LaunchedEffect(up.map { it.id }, box) {
        if (box.width > 1) up.drop(1).forEach { SingletonImageLoader.get(ctx).enqueue(request(ctx, it, box)) }
    }

    Column(Modifier.fillMaxSize().background(c.surface).safeDrawingPadding()) {
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Round(R.drawable.ic_back, "Nazad", onClick = onBack)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(s.deck.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${count(minOf(done + 1, s.items.size))} / ${count(s.items.size)} · ${s.deck.order.label.lowercase()}" + if (vm.freed > 0) " · oslobođeno ${bytes(vm.freed)}" else "",
                    fontSize = 13.sp, style = Tnum, color = c.onSurfaceVariant,
                )
            }
        }
        Progress(done / s.items.size.coerceAtLeast(1).toFloat(), Modifier.padding(horizontal = 20.dp, vertical = 12.dp).height(4.dp))

        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).onSizeChanged { box = it }) {
            if (front == null) Finished(vm, onBack, toTrash)
            up.getOrNull(1)?.let { next ->
                key(next.id) {
                    MediaCard(next, box, null, false, Modifier.graphicsLayer {
                        // Sljedeća kartica je malo manja i raste dok vučeš gornju.
                        val p = (abs(drag.value.x) / threshold).coerceIn(0f, 1f)
                        val k = 0.92f + 0.08f * p
                        scaleX = k; scaleY = k
                        alpha = 0.6f + 0.4f * p
                    })
                }
            }
            front?.let { m ->
                key(m.id) {
                    var info by remember { mutableStateOf(false) }
                    val shared = if (s.deck.kind == Kind.ALBUM) Modifier.shared("cover-${s.deck.bucket}") else Modifier
                    Box(
                        shared
                            .pointerInput(m.id) {
                                val vt = VelocityTracker()
                                detectDragGestures(
                                    onDragStart = { vt.resetTracking() },
                                    onDragEnd = { release(m, vt.calculateVelocity().x) },
                                    onDragCancel = { release(m, 0f) },
                                ) { change, amount ->
                                    change.consume()
                                    vt.addPosition(change.uptimeMillis, change.position)
                                    scope.launch { drag.snapTo(drag.value + amount) }
                                }
                            }
                            .pointerInput(m.id) {
                                detectTapGestures(
                                    onTap = { if (m.video) toggleSound() else info = !info },
                                    onLongPress = { info = !info },
                                )
                            }
                            .graphicsLayer {
                                val d = drag.value
                                translationX = d.x
                                translationY = d.y * 0.4f
                                rotationZ = d.x / size.width * 14f
                                transformOrigin = TransformOrigin(0.5f, 1.1f)
                            },
                    ) {
                        MediaCard(m, box, if (m.video) player else null, info, Modifier)
                        if (failed == "${m.id}") Text(
                            "Ovaj video se ne može pustiti na telefonu.\nI dalje ga možeš zadržati ili obrisati.",
                            fontSize = 14.sp, color = Color.White, textAlign = TextAlign.Center,
                            modifier = Modifier.align(Alignment.Center).padding(24.dp).clip(RoundedCornerShape(16.dp))
                                .background(Color.Black.copy(alpha = 0.6f)).padding(16.dp),
                        )
                        Stamp(R.drawable.ic_check, "Zadrži", c.primary, c.onPrimary, Modifier.align(Alignment.TopStart)) { (drag.value.x / threshold).coerceIn(0f, 1f) }
                        Stamp(R.drawable.ic_trash, "Obriši", c.error, c.onError, Modifier.align(Alignment.TopEnd)) { (-drag.value.x / threshold).coerceIn(0f, 1f) }
                        if (m.video) VideoControls(player, vm.speed, vm::nextSpeed, Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            Round(R.drawable.ic_undo, "Poništi", size = 52, enabled = s.canUndo) { undo() }
            Round(R.drawable.ic_close, "Obriši", size = 72, bg = c.errorContainer, tint = c.onErrorContainer, enabled = front != null) {
                front?.let { haptic.performHapticFeedback(HapticFeedbackType.Reject); commit(it, -1) }
            }
            Round(R.drawable.ic_check, "Zadrži", size = 72, bg = c.primaryContainer, tint = c.onPrimaryContainer, enabled = front != null) {
                front?.let { haptic.performHapticFeedback(HapticFeedbackType.Confirm); commit(it, 1) }
            }
            Round(
                if (sound) R.drawable.ic_sound_on else R.drawable.ic_sound_off, if (sound) "Isključi zvuk" else "Uključi zvuk", size = 52,
                bg = if (sound) c.secondaryContainer else c.surfaceContainerHigh, tint = if (sound) c.onSecondaryContainer else c.onSurface,
            ) { toggleSound() }
        }
    }
}

private fun request(ctx: android.content.Context, m: Media, box: IntSize) =
    ImageRequest.Builder(ctx).data(m.uri).size(box.width, box.height).build()

/**
 * Video: vrijeme, traka (dodir ili prevlačenje = premotavanje) i brzina.
 * Pozicija se mijenja svaki frame, ali se čita samo pri crtanju trake; tekst se osvježava jednom u sekundi.
 * Traka troši svoje dodire, pa prevlačenje po njoj ne pomjera karticu.
 */
@Composable
private fun VideoControls(player: ExoPlayer, speed: Float, onSpeed: () -> Unit, modifier: Modifier) {
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var sec by remember { mutableLongStateOf(0L) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(player) {
        while (true) {
            withFrameMillis { }
            dur = player.duration.coerceAtLeast(0L)
            scrub.let { pos = if (it == null) player.currentPosition else (it * dur).toLong() }
            if (pos / 1000 != sec) sec = pos / 1000
        }
    }
    fun seek(f: Float) { scrub = f.coerceIn(0f, 1f); player.seekTo((scrub!! * dur).toLong()) }
    Row(
        modifier.fillMaxWidth().padding(10.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.5f)).padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${duration(sec * 1000)} / ${duration(dur)}", fontSize = 12.sp, fontWeight = FontWeight.Medium, style = Tnum, color = Color.White)
        Box(
            Modifier.weight(1f).height(44.dp).padding(horizontal = 12.dp)
                .pointerInput(Unit) { detectTapGestures { seek(it.x / size.width); scrub = null } }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { seek(it.x / size.width) },
                        onDragEnd = { scrub = null },
                        onDragCancel = { scrub = null },
                    ) { change, _ -> change.consume(); seek(change.position.x / size.width) }
                }
                .drawBehind {
                    val f = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
                    val y = size.height / 2
                    val w = (if (scrub != null) 6 else 4).dp.toPx()
                    drawLine(Color.White.copy(alpha = 0.3f), Offset(0f, y), Offset(size.width, y), w, StrokeCap.Round)
                    drawLine(Color.White, Offset(0f, y), Offset(size.width * f, y), w, StrokeCap.Round)
                    drawCircle(Color.White, (if (scrub != null) 9 else 6).dp.toPx(), Offset(size.width * f, y))
                },
        )
        Text(
            speedLabel(speed), fontSize = 13.sp, fontWeight = FontWeight.Bold, style = Tnum, color = Color.White,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).pointerInput(Unit) { detectTapGestures { onSpeed() } }
                .background(Color.White.copy(alpha = if (speed != 1f) 0.25f else 0.1f)).padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

private fun speedLabel(s: Float) = (if (s % 1f == 0f) "${s.toInt()}" else "$s".replace('.', ',')) + "×"

/** Ravna oznaka "Zadrži"/"Obriši"; providnost prati povlačenje (čita se pri crtanju). */
@Composable
private fun Stamp(icon: Int, text: String, bg: Color, fg: Color, modifier: Modifier, amount: () -> Float) =
    Row(
        modifier.padding(16.dp).graphicsLayer { alpha = amount(); val k = 0.8f + 0.2f * amount(); scaleX = k; scaleY = k }
            .clip(RoundedCornerShape(16.dp)).background(bg).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = fg, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = fg)
    }

@Composable
private fun MediaCard(m: Media, box: IntSize, player: ExoPlayer?, info: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    Box(modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).background(c.surfaceContainerHigh)) {
        AsyncImage(remember(m.id, box) { request(ctx, m, box) }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        if (player != null) {
            val pres = rememberPresentationState(player)
            // TextureView: okreće se i pomjera zajedno s karticom (SurfaceView ne bi).
            PlayerSurface(player, Modifier.align(Alignment.Center).resizeWithContentScale(ContentScale.Fit, pres.videoSizeDp), surfaceType = SURFACE_TYPE_TEXTURE_VIEW)
        }
        AnimatedVisibility(info, Modifier.align(Alignment.BottomCenter), enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
            val t = Instant.ofEpochMilli(m.date).atZone(ZoneId.systemDefault())
            Column(Modifier.fillMaxWidth().padding(12.dp).padding(bottom = if (player != null) 60.dp else 0.dp).clip(RoundedCornerShape(20.dp)).background(c.surfaceContainerHighest).padding(16.dp)) {
                Text("${t.dayOfMonth}. ${MONTHS[t.monthValue - 1]} ${t.year}. · %02d:%02d".format(t.hour, t.minute), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.onSurface)
                Text(
                    listOfNotNull(bytes(m.size), "${m.width}×${m.height}".takeIf { m.width > 0 }, if (m.video) duration(m.duration) else null, m.album).joinToString(" · "),
                    fontSize = 14.sp, style = Tnum, color = c.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Finished(vm: Gallery, onBack: () -> Unit, toTrash: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val trash = vm.overview.collectAsStateWithLifecycle().value?.trash?.size ?: 0 // prati bazu: zadnja odluka se upiše tek poslije
    Column(Modifier.fillMaxSize().appear(0), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("Sve pregledano", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = c.onSurface)
        Spacer(Modifier.height(8.dp))
        Text(
            if (trash > 0) "U kanti čeka ${count(trash)} ${plural(trash, "stavka", "stavke", "stavki")}. Ništa nije obrisano dok ne potvrdiš." else "Ništa nije označeno za brisanje.",
            fontSize = 15.sp, color = c.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(24.dp))
        if (trash > 0) Button(toTrash) { Text("Idi u kantu") }
        FilledTonalButton(onBack) { Text("Nazad") }
    }
}
