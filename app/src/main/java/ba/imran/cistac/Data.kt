package ba.imran.cistac

import android.Manifest
import android.app.Application
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Entity(tableName = "media", indices = [Index("state")])
data class Media(
    @PrimaryKey val id: Long,
    val video: Boolean,
    val size: Long,
    val date: Long, // ms: DATE_TAKEN, a ako ga nema DATE_ADDED
    val duration: Long, // ms
    val width: Int,
    val height: Int,
    val bucket: Long,
    val album: String,
    val path: String, // RELATIVE_PATH
    val state: Int = NEW,
) {
    val uri: Uri get() = ContentUris.withAppendedId(if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
}

data class IdState(val id: Long, val state: Int)

@Dao
interface MediaDao {
    @Query("SELECT * FROM media") fun all(): Flow<List<Media>>
    @Query("SELECT id FROM media") suspend fun ids(): List<Long>
    @Query("SELECT id, state FROM media WHERE state != 0") suspend fun states(): List<IdState>
    @Upsert suspend fun put(list: List<Media>)
    @Query("DELETE FROM media WHERE id IN (:ids)") suspend fun delete(ids: List<Long>)
    @Query("UPDATE media SET state = :state WHERE id IN (:ids)") suspend fun setState(ids: List<Long>, state: Int)
    @Query("UPDATE media SET state = 0 WHERE state = :from") suspend fun reset(from: Int)
    @Query("UPDATE media SET state = 0") suspend fun resetAll()
}

@Database(entities = [Media::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() { abstract fun media(): MediaDao }

private val SPEEDS = listOf(1f, 1.5f, 2f, 3f)
private val FILES: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
private const val TYPES = "${FileColumns.MEDIA_TYPE} IN (${FileColumns.MEDIA_TYPE_IMAGE}, ${FileColumns.MEDIA_TYPE_VIDEO})"

/** Stanje cijele aplikacije: galerija u Room-u, analiza iz MediaStore, pregled i brisanje. */
class Gallery(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    private val dao = Room.databaseBuilder(app, Db::class.java, "cistac.db").build().media()
    val prefs = app.getSharedPreferences("cistac", Context.MODE_PRIVATE)!!

    private val all = dao.all().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val overview = all.filterNotNull().map { Overview(it, System.currentTimeMillis()) }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var introDone by mutableStateOf(prefs.getBoolean("intro", false))
    var access by mutableStateOf(Access.NONE)
    var permanent by mutableStateOf(prefs.getBoolean("permanent", false))
    var albumOrder by mutableStateOf(runCatching { Order.valueOf(prefs.getString("order", null)!!) }.getOrDefault(Order.NEWEST))
    var sound by mutableStateOf(prefs.getBoolean("sound", false))
    fun toggleSound() { sound = !sound; prefs.edit { putBoolean("sound", sound) } }
    var speed by mutableStateOf(prefs.getFloat("speed", 1f))
    fun nextSpeed() { speed = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.size]; prefs.edit { putFloat("speed", speed) } }
    var freed by mutableLongStateOf(prefs.getLong("freed", 0))
    var last by mutableStateOf(Deck.decode(prefs.getString("last", null)))
    val seed get() = prefs.getLong("seed", 0L).takeIf { it != 0L } ?: System.nanoTime().also { s -> prefs.edit { putLong("seed", s) } }

    /** Brojač dok analiza traje (null = ne radi). */
    var scan by mutableStateOf<Pair<Int, Long>?>(null)
    var analyzed by mutableStateOf(prefs.getString("ver", null) != null)

    enum class Access { NONE, PARTIAL, FULL }

    fun checkAccess() {
        fun has(p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        val old = access
        access = when {
            has(Manifest.permission.READ_MEDIA_IMAGES) || has(Manifest.permission.READ_MEDIA_VIDEO) -> Access.FULL
            has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Access.PARTIAL
            else -> Access.NONE
        }
        if (access != Access.NONE) {
            if (!introDone) { introDone = true; prefs.edit { putBoolean("intro", true) } }
            sync(force = old != access && old != Access.NONE) // promjena dozvole → vidljiv je drugi skup stavki
            watch()
        }
    }

    fun storage() = StatFs(Environment.getDataDirectory().path).let { it.availableBytes to it.totalBytes }

    // --- Analiza: samo metapodaci, bez dekodiranja slika ---

    private val lock = Mutex()

    fun sync(force: Boolean = false): Job = viewModelScope.launch(Dispatchers.IO) {
        lock.withLock { runCatching { syncNow(force) } }
    }

    private suspend fun syncNow(force: Boolean) {
        val r = ctx.contentResolver
        val version = MediaStore.getVersion(ctx, MediaStore.VOLUME_EXTERNAL)
        val gen = MediaStore.getGeneration(ctx, MediaStore.VOLUME_EXTERNAL)
        val known = dao.ids().toHashSet()
        val visible = HashSet<Long>()
        r.query(FILES, arrayOf(FileColumns._ID), TYPES, null, null)?.use { c -> while (c.moveToNext()) visible += c.getLong(0) }
        // shortcut: nevidljivo = obrisano; pri djelimičnom pristupu se tako gubi i napredak skrivenih stavki. Popraviti ako se djelimičan pristup bude koristio.
        dao.delete((known - visible).toList()) // obrisano van aplikacije
        val missing = visible - known
        val fresh = force || version != prefs.getString("ver", null) || missing.size > 500
        if (!fresh && missing.isEmpty() && gen == prefs.getLong("gen", -1)) return

        val sel = if (fresh) TYPES else
            "$TYPES AND (${FileColumns.GENERATION_MODIFIED} > ${prefs.getLong("gen", 0)}" +
                (if (missing.isEmpty()) "" else " OR ${FileColumns._ID} IN (${missing.joinToString(",")})") + ")"
        val states = dao.states().associate { it.id to it.state }
        val cols = arrayOf(
            FileColumns._ID, FileColumns.MEDIA_TYPE, FileColumns.SIZE, MediaStore.MediaColumns.DATE_TAKEN, FileColumns.DATE_ADDED,
            MediaStore.MediaColumns.DURATION, FileColumns.WIDTH, FileColumns.HEIGHT, MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME, FileColumns.RELATIVE_PATH,
        )
        if (fresh) scan = 0 to 0L
        var n = 0
        var total = 0L
        val batch = ArrayList<Media>(1000)
        r.query(FILES, cols, sel, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val m = Media(
                    id = id, video = c.getInt(1) == FileColumns.MEDIA_TYPE_VIDEO, size = c.getLong(2),
                    date = c.getLong(3).takeIf { it > 0 } ?: (c.getLong(4) * 1000),
                    duration = c.getLong(5), width = c.getInt(6), height = c.getInt(7), bucket = c.getLong(8),
                    album = c.getString(9) ?: "Bez albuma", path = c.getString(10).orEmpty(), state = states[id] ?: NEW,
                )
                batch += m; n++; total += m.size
                if (batch.size == 1000) { dao.put(batch); batch.clear() }
                if (fresh && n % 250 == 0) scan = n to total
            }
        }
        dao.put(batch)
        prefs.edit { putString("ver", version); putLong("gen", gen) }
        if (fresh) { scan = n to total; delay(600); scan = null } // da se konačan broj vidi
        analyzed = true
    }

    private var observer: ContentObserver? = null
    private var pending: Job? = null

    /** Promjene u galeriji dok je aplikacija otvorena (nova slika, brisanje iz Galerije). */
    private fun watch() {
        if (observer != null) return
        observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                pending?.cancel()
                pending = viewModelScope.launch { delay(1500); sync() }
            }
        }.also { ctx.contentResolver.registerContentObserver(FILES, true, it) }
    }

    override fun onCleared() { observer?.let { ctx.contentResolver.unregisterContentObserver(it) } }

    // --- Pregled ---

    var session by mutableStateOf<Session?>(null)
    var tick by mutableIntStateOf(0) // svaka odluka/poništavanje: Session nije Compose stanje

    fun open(d: Deck) {
        // Album uvijek ide izabranim redoslijedom, i kad se otvori iz "Nastavi" ili prijedloga.
        val deck = if (d.kind == Kind.ALBUM) d.copy(order = albumOrder) else d
        session = Session(deck, deckItems(all.value ?: return, deck, seed))
        tick++
        last = deck
        prefs.edit { putString("last", deck.encode()) }
    }

    fun decide(m: Media, keep: Boolean) {
        val s = session ?: return
        val st = if (keep) KEEP else TRASH
        s.decide(m.id, st); tick++
        viewModelScope.launch(Dispatchers.IO) { dao.setState(listOf(m.id), st) }
    }

    fun undo(): Int? {
        val (id, was) = session?.undo() ?: return null
        tick++
        viewModelScope.launch(Dispatchers.IO) { dao.setState(listOf(id), NEW) }
        return was
    }

    fun progress(deck: Deck): Pair<Int, Int> = deckItems(all.value.orEmpty(), deck, seed).let { l -> l.count { it.state != NEW } to l.size }

    fun setOrder(o: Order) { albumOrder = o; prefs.edit { putString("order", o.name) } }

    // --- Kanta i brisanje ---

    fun restore(ids: Collection<Long>) = viewModelScope.launch(Dispatchers.IO) { dao.setState(ids.toList(), NEW) }

    /** Jedan sistemski zahtjev za sve: kanta (30 dana) ili trajno. Bez potvrde korisnika ništa se ne briše. */
    fun deleteRequest(items: List<Media>, forever: Boolean = permanent): IntentSender {
        val uris = items.map { it.uri }
        val pi = if (forever) MediaStore.createDeleteRequest(ctx.contentResolver, uris)
        else MediaStore.createTrashRequest(ctx.contentResolver, uris, true)
        return pi.intentSender
    }

    /** Poslije sistemskog dijaloga: iz baze ide samo ono čega u MediaStore stvarno više nema (odbijeno ili djelimično ostaje). Vraća obrisano. */
    suspend fun afterDelete(items: List<Media>): List<Media> = withContext(Dispatchers.IO) {
        val still = HashSet<Long>() // ono što sistem i dalje vidi = nije obrisano
        items.chunked(500).forEach { part ->
            ctx.contentResolver.query(FILES, arrayOf(FileColumns._ID), "${FileColumns._ID} IN (${part.joinToString(",") { "${it.id}" }})", null, null)
                ?.use { c -> while (c.moveToNext()) still += c.getLong(0) }
        }
        val gone = items.filter { it.id !in still }
        gone.chunked(500).forEach { dao.delete(it.map { m -> m.id }) }
        val b = gone.sumOf { it.size }
        withContext(Dispatchers.Main) { freed += b; prefs.edit { putLong("freed", freed) } }
        gone
    }

    // --- Postavke ---

    fun setPermanentDelete(on: Boolean) { permanent = on; prefs.edit { putBoolean("permanent", on) } }
    fun resetProgress() = viewModelScope.launch(Dispatchers.IO) { dao.resetAll() }
    fun resetKept() = viewModelScope.launch(Dispatchers.IO) { dao.reset(KEEP) }
}
