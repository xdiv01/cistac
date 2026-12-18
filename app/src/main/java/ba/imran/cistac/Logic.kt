package ba.imran.cistac

import kotlin.random.Random

// Čista logika (bez Androida): prijedlozi, redoslijed, zbirovi, poništavanje. Pokriva LogicTest.

const val NEW = 0
const val KEEP = 1
const val TRASH = 2

enum class Order(val label: String) { NEWEST("Najnovije"), OLDEST("Najstarije"), RANDOM("Nasumično"), LARGEST("Najveće") }

enum class Kind { ALBUM, VIDEOS, SHOTS, BIGGEST }

/** Šta se pregledava: album (po izabranom redoslijedu) ili jedan od prijedloga. */
data class Deck(val kind: Kind, val title: String, val order: Order, val bucket: Long = 0) {
    fun encode() = "$kind|$order|$bucket|$title"

    companion object {
        fun decode(s: String?): Deck? = runCatching {
            val (k, o, b, t) = s!!.split("|", limit = 4)
            Deck(Kind.valueOf(k), t, Order.valueOf(o), b.toLong())
        }.getOrNull()
    }
}

const val GB = 1_000_000_000L
private const val DAY = 86_400_000L
const val VIDEO_SHARE = 0.25 // videi se predlažu iznad 25% galerije…
const val VIDEO_BYTES = 5 * GB // …ili iznad 5 GB
const val MIN_SHOTS = 10
const val BIGGEST_N = 50
const val MIN_FOR_BIGGEST = 100 // "najvećih 50" ima smisla tek u većoj galeriji
const val MIN_ALBUM = 100
const val SHOT_OLD_DAYS = 182

fun isShot(m: Media) = m.path.contains("Screenshots", ignoreCase = true)

fun sorted(list: List<Media>, order: Order, seed: Long): List<Media> = when (order) {
    Order.NEWEST -> list.sortedByDescending { it.date }
    Order.OLDEST -> list.sortedBy { it.date }
    Order.LARGEST -> list.sortedByDescending { it.size }
    Order.RANDOM -> list.sortedBy { it.id }.shuffled(Random(seed)) // isti seed → isti redoslijed, pa se nastavlja gdje si stao
}

/** Sve stavke špila po redu (i pregledane, zbog brojača "12 / 540"). */
fun deckItems(all: List<Media>, deck: Deck, seed: Long): List<Media> = when (deck.kind) {
    Kind.ALBUM -> sorted(all.filter { it.bucket == deck.bucket }, deck.order, seed)
    Kind.VIDEOS -> sorted(all.filter { it.video }, Order.LARGEST, seed)
    Kind.SHOTS -> sorted(all.filter(::isShot), Order.OLDEST, seed)
    Kind.BIGGEST -> sorted(all, Order.LARGEST, seed).take(BIGGEST_N)
}

data class Suggestion(val deck: Deck, val title: String, val text: String, val bytes: Long)

/** Prijedlozi "Odakle da počnemo?": samo nepregledano, samo iznad pragova, najveći prvi. */
fun suggestions(all: List<Media>, now: Long): List<Suggestion> {
    val total = all.sumOf { it.size }.coerceAtLeast(1)
    val open = all.filter { it.state == NEW }
    val out = mutableListOf<Suggestion>()

    val videos = open.filter { it.video }
    val vb = videos.sumOf { it.size }
    if (videos.isNotEmpty() && (vb.toDouble() / total > VIDEO_SHARE || vb > VIDEO_BYTES)) out += Suggestion(
        Deck(Kind.VIDEOS, "Videi", Order.LARGEST), "Videi",
        "Imaš ${count(videos.size)} ${plural(videos.size, "video", "videa", "videa")} koji ${if (videos.size == 1) "zauzima" else "zauzimaju"} ${bytes(vb)} (${pct(vb, total)} galerije). Počnemo od najvećih?", vb,
    )

    val shots = open.filter(::isShot)
    if (shots.size >= MIN_SHOTS) {
        val sb = shots.sumOf { it.size }
        val old = shots.count { now - it.date > SHOT_OLD_DAYS * DAY }
        out += Suggestion(
            Deck(Kind.SHOTS, "Screenshotovi", Order.OLDEST), "Screenshotovi",
            "${count(shots.size)} ${plural(shots.size, "screenshot", "screenshota", "screenshotova")} zauzima ${bytes(sb)}" +
                (if (old > 0) ", od toga ${count(old)} starij${if (old == 1) "i" else "ih"} od 6 mjeseci." else "."), sb,
        )
    }

    if (open.size >= MIN_FOR_BIGGEST) {
        val big = open.sortedByDescending { it.size }.take(BIGGEST_N)
        val bb = big.sumOf { it.size }
        out += Suggestion(
            Deck(Kind.BIGGEST, "Najveći fajlovi", Order.LARGEST), "Najveći fajlovi",
            "Najvećih $BIGGEST_N fajlova zauzima ${bytes(bb)} (${pct(bb, total)} galerije).", bb,
        )
    }

    open.groupBy { it.bucket }.maxByOrNull { it.value.size }?.takeIf { it.value.size >= MIN_ALBUM }?.let { (bucket, items) ->
        val name = items.first().album
        out += Suggestion(
            Deck(Kind.ALBUM, name, Order.NEWEST, bucket), "Najveći album",
            "$name ima ${count(items.size)} ${plural(items.size, "stavku", "stavke", "stavki")}. Počnemo odatle?", items.sumOf { it.size },
        )
    }
    return out.sortedByDescending { it.bytes }
}

data class Album(val bucket: Long, val name: String, val cover: Media, val oldest: Long, val count: Int, val done: Int, val bytes: Long)

fun albums(all: List<Media>): List<Album> = all.groupBy { it.bucket }.map { (b, items) ->
    Album(b, items.first().album, items.maxBy { it.date }, items.minOf { it.date }, items.size, items.count { it.state != NEW }, items.sumOf { it.size })
}.sortedByDescending { it.count }

/** Isti izbor kao za slike: najnoviji album = najnovija stavka u njemu, najstariji = najstarija. */
fun sortAlbums(list: List<Album>, order: Order, seed: Long): List<Album> = when (order) {
    Order.NEWEST -> list.sortedByDescending { it.cover.date }
    Order.OLDEST -> list.sortedBy { it.oldest }
    Order.LARGEST -> list.sortedByDescending { it.bytes }
    Order.RANDOM -> list.sortedBy { it.bucket }.shuffled(Random(seed))
}

/** Sažetak za Početnu i Kantu, računa se jednom po promjeni baze. */
class Overview(all: List<Media>, now: Long) {
    val count = all.size
    val bytes = all.sumOf { it.size }
    val videoBytes = all.filter { it.video }.sumOf { it.size }
    val shotBytes = all.filter { !it.video && isShot(it) }.sumOf { it.size }
    val photoBytes = bytes - videoBytes - shotBytes
    val suggestions = suggestions(all, now)
    val albums = albums(all)
    val trash = all.filter { it.state == TRASH }.sortedByDescending { it.date }
    val trashBytes = trash.sumOf { it.size }
}

/**
 * Jedan prolaz kroz špil: odluke se pamte lokalno (swipe ne čeka bazu),
 * a stek omogućava poništavanje svih radnji redom, ne samo zadnje.
 */
class Session(val deck: Deck, val items: List<Media>) {
    private val state = HashMap<Long, Int>().apply { items.forEach { put(it.id, it.state) } }
    private val stack = ArrayList<Long>()

    fun upcoming(n: Int) = items.asSequence().filter { state[it.id] == NEW }.take(n).toList()
    val done get() = items.count { state[it.id] != NEW }
    val canUndo get() = stack.isNotEmpty()

    fun decide(id: Long, s: Int) { state[id] = s; stack += id }

    /** Vraća poništenu stavku i šta je bila (da kartica uleti s prave strane). */
    fun undo(): Pair<Long, Int>? = stack.removeLastOrNull()?.let { id -> (id to state[id]!!).also { state[id] = NEW } }
}

// Formatiranje: decimalni GB kao u Androidovim postavkama, bosanski zarez i tačka za hiljade.
fun bytes(b: Long): String = when {
    b >= 10 * GB -> "${b / GB} GB"
    b >= GB -> "%.1f GB".format(b / GB.toDouble()).replace('.', ',')
    b >= 1_000_000 -> "${b / 1_000_000} MB"
    else -> "${b / 1000} KB"
}

fun count(n: Int): String = n.toString().reversed().chunked(3).joinToString(".").reversed()

fun pct(part: Long, whole: Long) = "${(part * 100 / whole.coerceAtLeast(1))}%"

/** 1 stavka, 2–4 stavke, 5+ stavki (21 stavka, 12 stavki). */
fun plural(n: Int, one: String, few: String, many: String) = when {
    n % 10 == 1 && n % 100 != 11 -> one
    n % 10 in 2..4 && n % 100 !in 12..14 -> few
    else -> many
}
