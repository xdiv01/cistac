package ba.imran.cistac

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.draw.drawBehind
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.setSingletonImageLoaderFactory
import coil3.request.ImageRequest
import coil3.video.VideoFrameDecoder
import coil3.gif.AnimatedImageDecoder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { App() }
    }
}

@Composable
private fun App(vm: Gallery = viewModel()) {
    val ctx = LocalContext.current
    val scheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    // Coil: sličice i za video (prvi frame), bez internih animacija.
    setSingletonImageLoaderFactory { c -> ImageLoader.Builder(c).components { add(VideoFrameDecoder.Factory()); add(AnimatedImageDecoder.Factory()) }.build() }
    LifecycleResumeEffect(Unit) { vm.checkAccess(); onPauseOrDispose { } }

    MaterialTheme(colorScheme = scheme) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            when {
                !vm.introDone || vm.access == Gallery.Access.NONE -> Intro(vm)
                !vm.analyzed -> Analysis(vm)
                else -> Main(vm)
            }
        }
    }
}

private val READ = arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)

/** Prvo pokretanje: jedan ekran objašnjenja, pa dozvole. */
@Composable
private fun Intro(vm: Gallery) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        vm.checkAccess()
        denied = r.values.none { it }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp)) {
        Header("Dobrodošao", "Čistač", Modifier.appear(0))
        Spacer(Modifier.weight(1f))
        Card(Modifier.appear(1)) {
            Column(Modifier.padding(20.dp)) {
                Text("Prelazi prstom, ništa se ne briše bez tvoje potvrde. Sve ostaje na telefonu.", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = c.onSurface, lineHeight = 28.sp)
                Spacer(Modifier.height(20.dp))
                listOf(
                    R.drawable.ic_check to "Desno: zadrži",
                    R.drawable.ic_trash to "Lijevo: u kantu za brisanje",
                    R.drawable.ic_undo to "Svaka radnja se može poništiti",
                ).forEach { (icon, text) ->
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(icon), null, tint = c.primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(text, fontSize = 16.sp, color = c.onSurface)
                    }
                }
            }
        }
        Note("Treba pristup slikama i videima. Možeš dati i samo dio galerije.", Modifier.appear(2).padding(top = 8.dp))
        if (denied) Note("Bez pristupa nemam šta pregledati. Ako se prozor više ne pojavljuje, dozvoli u postavkama aplikacije.")
        Spacer(Modifier.height(16.dp))
        Button(
            { if (denied) ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}"))) else ask.launch(READ) },
            Modifier.fillMaxWidth().height(56.dp).appear(3),
        ) { Text(if (denied) "Otvori postavke" else "Dozvoli pristup galeriji", fontSize = 16.sp) }
        Spacer(Modifier.height(24.dp))
    }
}

/** Prva analiza: brojač raste dok se čitaju metapodaci. */
@Composable
private fun Analysis(vm: Gallery) {
    val c = MaterialTheme.colorScheme
    val (n, b) = vm.scan ?: (0 to 0L)
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp)) {
        Header("Samo metapodaci, ništa ne napušta telefon", "Analiziram galeriju…")
        Spacer(Modifier.weight(1f))
        Text(count(n), fontSize = 64.sp, fontWeight = FontWeight.Bold, style = Tnum, color = c.onSurface)
        Text(plural(n, "stavka", "stavke", "stavki"), fontSize = 18.sp, color = c.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Text(bytes(b), fontSize = 40.sp, fontWeight = FontWeight.Bold, style = Tnum, color = c.primary)
        Spacer(Modifier.weight(1.4f))
    }
}

private enum class Screen { MAIN, SWIPE, DONE }

private data class Result(val deleted: Int, val bytes: Long, val asked: Int, val trash: Boolean)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Main(vm: Gallery) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val nav = remember { SeekableTransitionState(Screen.MAIN) }
    fun go(s: Screen) { scope.launch { nav.animateTo(s) } }
    val tabs = rememberPagerState(initialPage = 1) { 3 }
    val albumList = rememberLazyListState()
    var result by remember { mutableStateOf<Result?>(null) }

    // Predictive back: prevlačenje nazad vodi prelaz (swipe/gotovo → početna), a otkazano vraća nazad.
    PredictiveBackHandler(enabled = nav.currentState != Screen.MAIN) { progress ->
        val from = nav.currentState
        try {
            progress.collect { nav.seekTo(it.progress, Screen.MAIN) }
            nav.animateTo(Screen.MAIN)
        } catch (e: CancellationException) {
            scope.launch { nav.animateTo(from) }
            throw e
        }
    }

    // Brisanje: jedan sistemski zahtjev, poslije provjera šta je stvarno nestalo.
    var deleting by remember { mutableStateOf(emptyList<Media>()) }
    var forever by remember { mutableStateOf(false) } // ovaj zahtjev briše trajno (postavka ili ponuda ispod)
    var stuck by remember { mutableStateOf(emptyList<Media>()) } // sistem potvrdio kantu, a nije ih premjestio
    var earlier by remember { mutableStateOf<Result?>(null) } // dio koji je prošao prije ponude za trajno
    val deleter = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val items = deleting
        val trash = !forever
        scope.launch {
            val gone = vm.afterDelete(items)
            val left = items.filter { m -> gone.none { it.id == m.id } }
            val prev = earlier.also { earlier = null }
            val r = Result(gone.size + (prev?.deleted ?: 0), gone.sumOf { it.size } + (prev?.bytes ?: 0), items.size + (prev?.asked ?: 0), trash || prev?.trash == true)
            when {
                // Samsung zna reći "Allow" pa ne premjestiti u kantu (npr. MKV snimljen kao .mp4): ponudi trajno brisanje.
                trash && res.resultCode == android.app.Activity.RESULT_OK && left.isNotEmpty() -> { stuck = left; earlier = r.takeIf { it.deleted > 0 } }
                r.deleted > 0 -> { result = r; go(Screen.DONE) }
                else -> Toast.makeText(ctx, "Ništa nije obrisano", Toast.LENGTH_SHORT).show()
            }
        }
    }
    fun delete(items: List<Media>, permanently: Boolean = vm.permanent) {
        if (items.isEmpty()) return
        deleting = items
        forever = permanently
        // shortcut: sve stavke u jednom zahtjevu; ako sistem odbije ogromnu listu (hiljade), dijeliti na dijelove.
        runCatching { deleter.launch(IntentSenderRequest.Builder(vm.deleteRequest(items, permanently)).build()) }
            .onFailure { Toast.makeText(ctx, "Sistem nije prihvatio zahtjev za brisanje", Toast.LENGTH_SHORT).show() }
    }
    if (stuck.isNotEmpty()) AlertDialog(
        onDismissRequest = { stuck = emptyList(); earlier?.let { result = it; earlier = null; go(Screen.DONE) } },
        title = { Text("${count(stuck.size)} ${plural(stuck.size, "stavka nije", "stavke nisu", "stavki nije")} u kanti") },
        text = { Text("Sistem ${if (stuck.size == 1) "ovaj fajl" else "ove fajlove"} ne može premjestiti u kantu (obično neobičan format, npr. MKV snimljen kao .mp4). Možeš ${if (stuck.size == 1) "ga" else "ih"} obrisati trajno; sistem će te pitati još jednom.") },
        confirmButton = { TextButton({ val s = stuck; stuck = emptyList(); delete(s, permanently = true) }) { Text("Obriši trajno", color = c.error) } },
        dismissButton = { TextButton({ stuck = emptyList(); earlier?.let { result = it; earlier = null; go(Screen.DONE) } }) { Text("Ostavi") } },
    )
    fun start(deck: Deck) { vm.open(deck); go(Screen.SWIPE) }

    // Postavke izviru iz zupčanika: krug raste iz tačke dodira i vraća se u nju.
    var settings by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val reveal = remember { Animatable(0f) }
    fun openSettings(o: Offset) { origin = o; settings = true; scope.launch { reveal.animateTo(1f, tween(480, easing = FastOutSlowInEasing)) } }
    fun closeSettings() { settings = false; scope.launch { reveal.animateTo(0f, tween(380, easing = FastOutSlowInEasing)) } }

    SharedTransitionLayout {
        rememberTransition(nav).AnimatedContent(
            transitionSpec = {
                if (targetState == Screen.MAIN) (fadeIn(tween(220)) + scaleIn(spring(stiffness = 400f), initialScale = 0.96f)) togetherWith
                    (fadeOut(tween(220)) + scaleOut(spring(stiffness = 400f), targetScale = 0.9f))
                else (fadeIn(tween(260)) + scaleIn(spring(dampingRatio = 0.85f, stiffness = 350f), initialScale = 0.92f)) togetherWith
                    (fadeOut(tween(200)) + scaleOut(tween(260), targetScale = 0.96f))
            },
        ) { screen ->
            CompositionLocalProvider(LocalShared provides Shared(this@SharedTransitionLayout, this)) {
                when (screen) {
                    Screen.MAIN -> Box(Modifier.fillMaxSize().background(c.surface)) {
                        HorizontalPager(
                            tabs, Modifier.fillMaxSize(), verticalAlignment = Alignment.Top, beyondViewportPageCount = 2,
                            flingBehavior = PagerDefaults.flingBehavior(tabs, snapPositionalThreshold = 0.25f),
                        ) { tab ->
                            when (tab) {
                                0 -> Albums(vm, albumList, ::openSettings, ::start)
                                1 -> Home(vm, ::openSettings, ::start) { scope.launch { tabs.animateScrollToPage(0) } }
                                else -> Trash(vm, ::openSettings, ::delete)
                            }
                        }
                        val badge = vm.overview.collectAsStateWithLifecycle().value?.trash?.size ?: 0
                        TabBar(tabs, Modifier.align(Alignment.BottomCenter), badge)
                    }
                    Screen.SWIPE -> Swipe(vm, onBack = { go(Screen.MAIN) }, toTrash = { scope.launch { tabs.scrollToPage(2) }; go(Screen.MAIN) })
                    Screen.DONE -> Done(result) { go(Screen.MAIN) }
                }
            }
        }
    }

    BackHandler(enabled = settings) { closeSettings() }
    if (reveal.value > 0f) Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { } } // dodiri ne prolaze do ekrana ispod
            .drawWithContent {
                val far = listOf(Offset.Zero, Offset(size.width, 0f), Offset(0f, size.height), Offset(size.width, size.height)).maxOf { (it - origin).getDistance() }
                clipPath(Path().apply { addOval(Rect(origin, reveal.value * far)) }) { this@drawWithContent.drawContent() }
            }
            .background(c.surface),
    ) { SettingsScreen(vm, ::closeSettings) }
}

/** Početna: sažetak, nastavi gdje si stao, prijedlozi. */
@Composable
private fun Home(vm: Gallery, openSettings: (Offset) -> Unit, start: (Deck) -> Unit, toAlbums: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val ov = vm.overview.collectAsStateWithLifecycle().value ?: return
    val askAll = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.checkAccess() }
    PullRefresh(vm.scan != null, { vm.sync(force = true) }) { pulled ->
        Column(Modifier.fillMaxSize().then(pulled).verticalScroll(rememberScrollState()).safeDrawingPadding().padding(horizontal = 20.dp)) {
            Header(
                "Galerija · ${count(ov.count)} ${plural(ov.count, "stavka", "stavke", "stavki")}",
                if (vm.last == null) "Odakle da počnemo?" else "Početna", Modifier.appear(0), openSettings,
            )
            if (vm.access == Gallery.Access.PARTIAL) {
                Spacer(Modifier.height(16.dp))
                Card(Modifier.appear(1)) {
                    Text("Vidim samo ${count(ov.count)} ${if (ov.count == 1) "odabranu stavku" else "odabranih stavki"}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.onSurface, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp))
                    Text("Za prijedloge za cijelu galeriju treba puni pristup.", fontSize = 14.sp, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                    FilledTonalButton({ askAll.launch(READ) }, Modifier.padding(start = 16.dp, bottom = 12.dp, top = 4.dp)) { Text("Dozvoli pristup svemu") }
                }
            }
            Spacer(Modifier.height(16.dp))
            Summary(ov, vm, Modifier.appear(1))

            vm.last?.let { deck ->
                val (done, total) = remember(ov, deck) { vm.progress(deck) }
                if (total > 0 && done < total) {
                    Label("Nastavi gdje si stao", Modifier.appear(2))
                    Box(Modifier.appear(2).clip(RoundedCornerShape(24.dp)).clickable { start(deck) }) {
                        Card {
                            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(deck.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${count(done)} / ${count(total)} · ${(if (deck.kind == Kind.ALBUM) vm.albumOrder else deck.order).label.lowercase()}", fontSize = 14.sp, style = Tnum, color = c.onSurfaceVariant)
                                    Spacer(Modifier.height(10.dp))
                                    Progress(done / total.toFloat(), Modifier.height(6.dp))
                                }
                                Spacer(Modifier.width(16.dp))
                                Button({ start(deck) }) { Text("Nastavi") }
                            }
                        }
                    }
                }
            }

            Label(if (ov.suggestions.isEmpty()) "Prijedlozi" else "Prijedlozi · najveći prvi", Modifier.appear(3))
            if (ov.suggestions.isEmpty()) Card(Modifier.appear(3)) {
                Text("Nema ničega velikog za predložiti. Pogledaj albume.", fontSize = 15.sp, color = c.onSurfaceVariant, modifier = Modifier.padding(20.dp))
            }
            ov.suggestions.forEachIndexed { i, s ->
                Card(Modifier.appear(3 + i).padding(bottom = 12.dp)) {
                    Column(Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(s.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.primary, modifier = Modifier.weight(1f))
                            Text(bytes(s.bytes), fontSize = 22.sp, fontWeight = FontWeight.Bold, style = Tnum, color = c.onSurface)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(s.text, fontSize = 16.sp, color = c.onSurface, lineHeight = 22.sp)
                        Spacer(Modifier.height(12.dp))
                        Button({ start(s.deck) }, Modifier.align(Alignment.End)) { Text("Počni") }
                    }
                }
            }
            Text(
                "Pregledaj sve po albumima", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = c.primary, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable(onClick = toAlbums).padding(16.dp),
            )
            Spacer(Modifier.height(112.dp)) // mjesto za donju traku
        }
    }
}

@Composable
private fun Summary(ov: Overview, vm: Gallery, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    val (free, total) = remember(ov) { vm.storage() }
    Card(modifier) {
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp), verticalAlignment = Alignment.Bottom) {
            Text(bytes(ov.bytes), fontSize = 36.sp, fontWeight = FontWeight.Bold, style = Tnum, color = c.onSurface)
            Spacer(Modifier.width(10.dp))
            Text("zauzima galerija", fontSize = 14.sp, color = c.onSurfaceVariant, modifier = Modifier.padding(bottom = 7.dp))
        }
        val parts = listOf(Triple("Slike", ov.photoBytes, c.primary), Triple("Videi", ov.videoBytes, c.tertiary), Triple("Screenshotovi", ov.shotBytes, c.secondary))
        // Ravna segmentirana traka (proporcije zauzeća).
        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp).fillMaxWidth().height(12.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            parts.filter { it.second > 0 }.forEach { (_, b, col) -> Box(Modifier.weight(b.toFloat()).height(12.dp).clip(CircleShape).background(col)) }
        }
        Row(Modifier.padding(horizontal = 20.dp)) {
            parts.forEach { (name, b, col) ->
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(col))
                        Spacer(Modifier.width(6.dp))
                        Text(name, fontSize = 13.sp, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(bytes(b), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, style = Tnum, color = c.onSurface)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Div()
        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Telefon", fontSize = 13.sp, color = c.onSurfaceVariant)
                Text("Slobodno ${bytes(free)} od ${bytes(total)}", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.onSurface)
            }
            Box(Modifier.width(96.dp)) { Progress(1f - free / total.coerceAtLeast(1).toFloat(), Modifier.height(6.dp)) }
        }
        if (vm.freed > 0) {
            Div()
            Text("Oslobođeno do sada: ${bytes(vm.freed)}", fontSize = 14.sp, color = c.primary, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp))
        }
    }
}

/** Sigurnosni razmak: vrh/strane ekrana + donja traka. */
@Composable
private fun listPadding(): PaddingValues {
    val i = WindowInsets.safeDrawing.asPaddingValues()
    val d = LocalLayoutDirection.current
    return PaddingValues(start = i.calculateStartPadding(d) + 20.dp, end = i.calculateEndPadding(d) + 20.dp, top = i.calculateTopPadding(), bottom = i.calculateBottomPadding() + 112.dp)
}

@Composable
private fun Albums(vm: Gallery, list: LazyListState, openSettings: (Offset) -> Unit, start: (Deck) -> Unit) {
    val c = MaterialTheme.colorScheme
    val ov = vm.overview.collectAsStateWithLifecycle().value ?: return
    LazyColumn(Modifier.fillMaxSize(), list, listPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Header("${ov.albums.size} ${plural(ov.albums.size, "album", "albuma", "albuma")}", "Albumi", gear = openSettings)
            Label("Redoslijed albuma i slika u njima")
            Pills(4, vm.albumOrder.ordinal, { vm.setOrder(Order.entries[it]) }) { i, sel ->
                Text(Order.entries[i].label, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, color = if (sel) c.onPrimary else c.onSurface)
            }
            Spacer(Modifier.height(8.dp))
        }
        items(sortAlbums(ov.albums, vm.albumOrder, vm.seed), key = { it.bucket }) { a ->
            Row(
                Modifier.animateItem().fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surfaceContainer)
                    .clickable { start(Deck(Kind.ALBUM, a.name, vm.albumOrder, a.bucket)) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Thumb(a.cover, Modifier.size(68.dp).shared("cover-${a.bucket}").clip(RoundedCornerShape(16.dp)))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${count(a.count)} ${plural(a.count, "stavka", "stavke", "stavki")} · ${bytes(a.bytes)}", fontSize = 13.sp, style = Tnum, color = c.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Progress(a.done / a.count.toFloat(), Modifier.height(4.dp))
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    if (a.done == a.count) "Gotovo" else "${a.done * 100 / a.count}%", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, style = Tnum,
                    color = if (a.done == a.count) c.primary else c.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp),
                )
            }
        }
    }
}

/** Sličica (i za video, prvi frame), smanjena na malu veličinu. */
@Composable
fun Thumb(m: Media, modifier: Modifier) {
    val ctx = LocalContext.current
    AsyncImage(
        remember(m.id) { ImageRequest.Builder(ctx).data(m.uri).size(300).build() }, null,
        modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentScale = ContentScale.Crop,
    )
}

@Composable
private fun Trash(vm: Gallery, openSettings: (Offset) -> Unit, delete: (List<Media>) -> Unit) {
    val c = MaterialTheme.colorScheme
    val ov = vm.overview.collectAsStateWithLifecycle().value ?: return
    val items = ov.trash
    var sel by remember { mutableStateOf(setOf<Long>()) }
    val shown = sel.intersect(items.map { it.id }.toSet())
    Box(Modifier.fillMaxSize()) {
        val p = listPadding()
        LazyVerticalGrid(
            GridCells.Fixed(3), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = p.calculateTopPadding(), bottom = p.calculateBottomPadding() + 72.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Header(
                        if (items.isEmpty()) "Za brisanje" else "Za brisanje · ${count(items.size)} · ${bytes(ov.trashBytes)}", "Kanta", gear = openSettings,
                    )
                    Note(
                        when {
                            items.isEmpty() -> "Prazno. Prevuci ulijevo da nešto označiš za brisanje."
                            shown.isNotEmpty() -> "Odabrano ${shown.size}. Vrati ih u galeriju ili dodirni opet da poništiš izbor."
                            vm.permanent -> "Dodirni sliku da je odabereš. Brisanje je trajno (Postavke)."
                            else -> "Dodirni sliku da je odabereš. Obrisano ide u sistemsku kantu na 30 dana."
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
            items(items, key = { it.id }) { m ->
                val on = m.id in shown
                val k by animateFloatAsState(if (on) 0.86f else 1f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "sel")
                Box(
                    Modifier.animateItem().aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                        .clickable { sel = if (on) sel - m.id else sel + m.id },
                ) {
                    Thumb(m, Modifier.fillMaxSize().graphicsLayer { scaleX = k; scaleY = k; clip = true; shape = RoundedCornerShape(12.dp) })
                    if (m.video) Text(
                        duration(m.duration), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, style = Tnum, color = Color.White,
                        modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 4.dp),
                    )
                    if (on) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape).background(c.primary), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_check), null, tint = c.onPrimary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        if (items.isNotEmpty()) Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 92.dp)) {
            if (shown.isNotEmpty()) FilledTonalButton({ vm.restore(shown); sel = emptySet() }, Modifier.fillMaxWidth().height(52.dp)) {
                Text("Vrati u galeriju (${shown.size})", fontSize = 16.sp)
            } else Button(
                { delete(items) }, Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.error, contentColor = c.onError),
            ) { Text("Obriši (${count(items.size)} · ${bytes(ov.trashBytes)})", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

fun duration(ms: Long): String = (ms / 1000).let { s -> if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

/** Poslije brisanja: koliko je stvarno oslobođeno, s jednom animacijom (kvačica iskoči, broj naraste). */
@Composable
private fun Done(r: Result?, onBack: () -> Unit) {
    val c = MaterialTheme.colorScheme
    r ?: return
    val pop = remember { Animatable(0f) }
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 260f)) }
        grow.animateTo(1f, tween(1100, 150, FastOutSlowInEasing))
    }
    Column(Modifier.fillMaxSize().background(c.surface).safeDrawingPadding().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.size(132.dp).drawBehind {
                // jedan talas koji se raširi i nestane
                val g = grow.value
                drawCircle(c.primary.copy(alpha = 0.25f * (1 - g)), size.minDimension / 2 * (1 + 0.5f * g), style = Stroke(3.dp.toPx()))
            }.graphicsLayer { scaleX = pop.value; scaleY = pop.value }.clip(CircleShape).background(c.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.ic_check), null, tint = c.onPrimaryContainer, modifier = Modifier.size(64.dp)) }
        Spacer(Modifier.height(32.dp))
        Text("Oslobođeno", fontSize = 16.sp, color = c.onSurfaceVariant)
        Text(bytes((r.bytes * grow.value).toLong()), fontSize = 52.sp, fontWeight = FontWeight.Bold, style = Tnum, color = c.onSurface)
        Spacer(Modifier.height(8.dp))
        Text(
            "Obrisano: ${count(r.deleted)} ${plural(r.deleted, "stavka", "stavke", "stavki")}" +
                (if (r.deleted < r.asked) ", ${r.asked - r.deleted} ostaje u kanti" else "") +
                (if (r.trash) ".\nSistemska kanta čuva obrisano još 30 dana." else "."),
            fontSize = 15.sp, color = c.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.weight(1.2f))
        Button(onBack, Modifier.fillMaxWidth().height(56.dp)) { Text("Nazad", fontSize = 16.sp) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SettingsScreen(vm: Gallery, close: () -> Unit) {
    val c = MaterialTheme.colorScheme
    var msg by remember { mutableStateOf<Pair<String, String>?>(null) } // koji red → poruka
    fun sub(key: String, text: String) = msg?.takeIf { it.first == key }?.second ?: text
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).safeDrawingPadding().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Round(R.drawable.ic_back, "Nazad", onClick = close)
            Spacer(Modifier.width(14.dp))
            Text("Postavke", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = c.onSurface)
        }
        Label("Brisanje")
        Card {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Trajno brisanje", fontSize = 16.sp, color = c.onSurface)
                    Text(
                        if (vm.permanent) "Bez sistemske kante: ne može se vratiti" else "Isključeno: obrisano ide u sistemsku kantu na 30 dana",
                        fontSize = 13.sp, color = if (vm.permanent) c.error else c.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(vm.permanent, vm::setPermanentDelete)
            }
        }
        Label("Napredak")
        Card {
            Setting("Resetuj napredak", sub("all", "Sve opet nepregledano, kanta se prazni (fajlovi ostaju)")) { vm.resetProgress(); msg = "all" to "Urađeno: sve je opet nepregledano" }
            Div()
            Setting("Resetuj zadržane", sub("keep", "Zadržane stavke se opet pojavljuju u pregledu")) { vm.resetKept(); msg = "keep" to "Urađeno: zadržane se opet pojavljuju" }
            Div()
            Setting("Ponovo pokreni analizu", sub("scan", "Ponovo pročita galeriju (samo metapodatke)")) { vm.sync(force = true); msg = "scan" to "Analiziram… (vidi Početnu)" }
        }
        Label("Aplikacija")
        Card {
            // Provjera čim se postavke otvore; instalacija tek na dodir.
            val ctx = LocalContext.current
            val scope = rememberCoroutineScope()
            val mine = remember { Update.mine(ctx) }
            var update by remember { mutableStateOf<Update.Release?>(null) }
            var status by remember { mutableStateOf("Verzija $mine · provjeravam ima li novije…") }
            LaunchedEffect(Unit) {
                status = runCatching { Update.check(ctx) }.fold(
                    { update = it; if (it == null) "Verzija $mine · najnovija" else "Dodirni za preuzimanje i instalaciju (sada $mine)" },
                    { "Verzija $mine · provjera nije uspjela (nema interneta?)" },
                )
            }
            val u = update
            Setting(if (u != null) "Nova verzija ${u.version}" else "Ažuriranje", status, color = if (u != null) c.primary else c.onSurface) {
                if (u == null) return@Setting
                status = "Preuzimam ${u.version}…"
                scope.launch {
                    status = runCatching { Update.install(ctx, u) }.fold({ "Potvrdi instalaciju u prozoru sistema" }, { "Preuzimanje nije uspjelo: ${it.message}" })
                }
            }
        }
        Label("Privatnost")
        Card {
            Text(
                "Sve ostaje na telefonu: bez AI-ja, bez analitike. Internet služi samo za provjeru nove verzije na GitHubu. Ništa se ne briše bez sistemske potvrde." +
                    if (vm.freed > 0) "\nUkupno oslobođeno: ${bytes(vm.freed)}" else "",
                fontSize = 14.sp, color = c.onSurfaceVariant, modifier = Modifier.padding(16.dp), lineHeight = 20.sp,
            )
        }
        Spacer(Modifier.height(32.dp))
    }
}
