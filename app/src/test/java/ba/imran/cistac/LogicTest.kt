package ba.imran.cistac

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    private val now = 1_800_000_000_000L
    private val day = 86_400_000L
    private val mb = 1_000_000L

    private fun m(id: Long, size: Long = mb, video: Boolean = false, date: Long = now - id * day, bucket: Long = 1, album: String = "Kamera", path: String = "DCIM/Camera/", state: Int = NEW) =
        Media(id, video, size, date, 0, 100, 100, bucket, album, path, state)

    @Test fun videosShownAboveShareThreshold() {
        val all = (1L..10).map { m(it) } + m(100, size = 5 * mb, video = true) // 5 od 15 MB = 33%
        val s = suggestions(all, now).single { it.deck.kind == Kind.VIDEOS }
        assertEquals("Imaš 1 video koji zauzima 5 MB (33% galerije). Počnemo od najvećih?", s.text)
    }

    @Test fun videosHiddenBelowThresholds() {
        val all = (1L..10).map { m(it, size = 10 * mb) } + m(100, size = 5 * mb, video = true) // ~5%, < 5 GB
        assertTrue(suggestions(all, now).none { it.deck.kind == Kind.VIDEOS })
    }

    @Test fun videosShownAboveFiveGbEvenIfSmallShare() {
        val all = (1L..10).map { m(it, size = 10 * GB) } + m(100, size = 6 * GB, video = true)
        assertTrue(suggestions(all, now).any { it.deck.kind == Kind.VIDEOS })
    }

    @Test fun screenshotsCountOldOnes() {
        val shots = (1L..12).map { m(it, path = "Pictures/Screenshots/", date = if (it <= 4) now - 300 * day else now - day) }
        val s = suggestions(shots, now).single { it.deck.kind == Kind.SHOTS }
        assertEquals("12 screenshotova zauzima 12 MB, od toga 4 starijih od 6 mjeseci.", s.text)
        assertTrue(suggestions(shots.take(MIN_SHOTS - 1), now).none { it.deck.kind == Kind.SHOTS })
    }

    @Test fun biggestNeedsEnoughItemsAndTakesFifty() {
        assertTrue(suggestions((1L..99).map { m(it) }, now).none { it.deck.kind == Kind.BIGGEST })
        val all = (1L..120).map { m(it, size = it * mb) }
        val s = suggestions(all, now).single { it.deck.kind == Kind.BIGGEST }
        assertEquals((71L..120).sum() * mb, s.bytes)
        assertEquals(50, deckItems(all, s.deck, 1).size)
    }

    @Test fun biggestAlbumAndSortedByBytes() {
        val cam = (1L..150).map { m(it, bucket = 1, album = "Kamera") }
        val wa = (200L..260).map { m(it, bucket = 2, album = "WhatsApp", size = 50 * mb) }
        val s = suggestions(cam + wa, now)
        val album = s.single { it.deck.kind == Kind.ALBUM }
        assertEquals("Kamera ima 150 stavki. Počnemo odatle?", album.text)
        assertEquals(s.sortedByDescending { it.bytes }, s)
    }

    @Test fun reviewedItemsLeaveSuggestions() {
        val shots = (1L..12).map { m(it, path = "Pictures/Screenshots/", state = if (it <= 5) KEEP else NEW) }
        assertTrue(suggestions(shots, now).none { it.deck.kind == Kind.SHOTS }) // 7 < 10
    }

    @Test fun ordersAndRandomIsStable() {
        val l = listOf(m(1, size = 3 * mb), m(2, size = 9 * mb), m(3, size = 1 * mb))
        assertEquals(listOf(1L, 2, 3), sorted(l, Order.NEWEST, 0).map { it.id })
        assertEquals(listOf(3L, 2, 1), sorted(l, Order.OLDEST, 0).map { it.id })
        assertEquals(listOf(2L, 1, 3), sorted(l, Order.LARGEST, 0).map { it.id })
        val big = (1L..50).map { m(it) }
        assertEquals(sorted(big, Order.RANDOM, 7), sorted(big.reversed(), Order.RANDOM, 7))
    }

    @Test fun deckFiltersAlbumAndSessionSkipsKept() {
        val all = listOf(m(1, state = KEEP), m(2), m(3, bucket = 2), m(4, state = TRASH), m(5))
        val items = deckItems(all, Deck(Kind.ALBUM, "Kamera", Order.NEWEST, 1), 0)
        assertEquals(listOf(1L, 2, 4, 5), items.map { it.id })
        val s = Session(Deck(Kind.ALBUM, "Kamera", Order.NEWEST, 1), items)
        assertEquals(listOf(2L, 5), s.upcoming(5).map { it.id })
        assertEquals(2, s.done)
    }

    @Test fun undoWholeStack() {
        val s = Session(Deck(Kind.VIDEOS, "Videi", Order.LARGEST), (1L..3).map { m(it) })
        assertFalse(s.canUndo)
        s.decide(1, KEEP); s.decide(2, TRASH); s.decide(3, KEEP)
        assertTrue(s.upcoming(1).isEmpty())
        assertEquals(3L to KEEP, s.undo())
        assertEquals(2L to TRASH, s.undo())
        assertEquals(listOf(2L, 3), s.upcoming(5).map { it.id })
        assertEquals(1L to KEEP, s.undo())
        assertNull(s.undo())
        assertEquals(0, s.done)
    }

    @Test fun overviewSums() {
        val o = Overview(listOf(m(1, size = 2 * mb), m(2, size = 3 * mb, video = true), m(3, size = 4 * mb, path = "DCIM/Screenshots/", state = TRASH)), now)
        assertEquals(9 * mb, o.bytes)
        assertEquals(2 * mb, o.photoBytes)
        assertEquals(3 * mb, o.videoBytes)
        assertEquals(4 * mb, o.shotBytes)
        assertEquals(listOf(3L), o.trash.map { it.id })
        assertEquals(4 * mb, o.trashBytes)
        assertEquals(1, o.albums.single().done)
    }

    @Test fun formatting() {
        assertEquals("38 GB", bytes(38 * GB + 400_000_000))
        assertEquals("2,1 GB", bytes(2_100_000_000))
        assertEquals("340 MB", bytes(340 * mb))
        assertEquals("3.400", count(3400))
        assertEquals("12.408", count(12408))
        assertEquals("999", count(999))
        assertEquals("1.000.000", count(1_000_000))
        assertEquals(listOf("stavka", "stavke", "stavki", "stavki", "stavka", "stavke"), listOf(1, 3, 5, 12, 21, 22).map { plural(it, "stavka", "stavke", "stavki") })
    }

    @Test fun albumOrders() {
        // album 1: staro i malo; album 2: novo i veliko; album 3: srednje
        val all = listOf(m(1, bucket = 1, date = 100), m(2, bucket = 1, date = 200), m(3, bucket = 2, date = 900, size = 9 * mb), m(4, bucket = 3, date = 500, size = 3 * mb))
        val a = albums(all)
        assertEquals(listOf(2L, 3, 1), sortAlbums(a, Order.NEWEST, 0).map { it.bucket })
        assertEquals(listOf(1L, 3, 2), sortAlbums(a, Order.OLDEST, 0).map { it.bucket })
        assertEquals(listOf(2L, 3, 1), sortAlbums(a, Order.LARGEST, 0).map { it.bucket })
        assertEquals(sortAlbums(a, Order.RANDOM, 5), sortAlbums(a.reversed(), Order.RANDOM, 5))
    }

    @Test fun deckEncoding() {
        val d = Deck(Kind.ALBUM, "Moj | album", Order.RANDOM, 42)
        assertEquals(d, Deck.decode(d.encode()))
        assertNull(Deck.decode("smeće"))
    }

    @Test fun versions() {
        assertTrue(Update.newer("1.10", "1.9"))
        assertTrue(Update.newer("1.0.1", "1.0"))
        assertFalse(Update.newer("1.0", "1.0"))
        assertFalse(Update.newer("1.0", "1.1"))
    }
}
