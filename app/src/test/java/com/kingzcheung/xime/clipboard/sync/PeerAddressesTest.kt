package com.kingzcheung.xime.clipboard.sync

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 电脑在几处之间来回带：记住连通过的地址，当前地址连不上时能换回去。 */
class PeerAddressesTest {
    private val home = "https://192.168.1.20:18740"
    private val office = "https://10.0.0.5:18740"

    @Test fun theOtherPlaceIsTriedWhenTheCurrentAddressFails() {
        val book = PeerAddresses()
        book.connected("pc", home)
        book.connected("pc", office)
        assertEquals(listOf(home), book.others("pc", office))
        // 自动发现给了一个没连通过的新地址：两处旧地址都还在，最近的在前。
        assertEquals(listOf(office, home), book.others("pc", "https://192.168.43.7:18740"))
        assertTrue(book.others("别的设备", home).isEmpty())
    }

    @Test fun survivesARestartAndSavesOnlyChanges() {
        val saves = mutableListOf<String>()
        val book = PeerAddresses(saves::add)
        book.connected("pc", home)
        book.connected("pc", office)
        repeat(5) { book.connected("pc", office) }
        assertEquals(2, saves.size)
        val restarted = PeerAddresses().apply { load(saves.last()) }
        assertEquals(listOf(home), restarted.others("pc", office))
        PeerAddresses().load(null)
    }

    @Test fun qrAddressesNeverPushOutOnesThatWorked() {
        val book = PeerAddresses()
        book.connected("pc", home)
        book.offered("pc", (1..8).map { "https://192.168.56.$it:18740" })
        val rest = book.others("pc", office)
        assertEquals(home, rest.first())
        assertEquals(PeerAddresses.MAX_PER_DEVICE, rest.size)
    }

    @Test fun publicOrMalformedAddressesAreIgnored() {
        val book = PeerAddresses()
        book.offered("pc", listOf("https://8.8.8.8:18740", "http://192.168.1.20:18740", "https://pc.example.com:18740", "", home))
        assertEquals(listOf(home), book.others("pc", office))
        book.load("""{"pc":["https://8.8.4.4:18740","$office"],"bad":3}""")
        assertEquals(listOf(office), book.others("pc", home))
    }

    @Test fun forgettingADeviceForgetsItsAddresses() {
        val saves = mutableListOf<String>()
        val book = PeerAddresses(saves::add)
        book.connected("pc", home); book.connected("tablet", office)
        book.keep(setOf("tablet"))
        assertTrue(book.others("pc", "").isEmpty())
        assertEquals(listOf(office), PeerAddresses().apply { load(saves.last()) }.others("tablet", ""))
    }

    @Test fun picksTheFirstThatAnswersWithoutWaitingOneByOne() = runBlocking {
        val started = System.nanoTime()
        val found = PeerAddresses.firstReachable(listOf("a", "b", "c")) { delay(300); it != "a" }
        assertEquals("b", found)
        assertTrue("挨个等会超过 600 毫秒", System.nanoTime() - started < 550_000_000L)
        assertNull(PeerAddresses.firstReachable(listOf("a")) { false })
        assertNull(PeerAddresses.firstReachable(emptyList()) { true })
    }
}
