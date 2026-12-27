package com.kingzcheung.xime.clipboard.sync

import com.kingzcheung.xime.clipboard.PrivateClipMemory
import com.kingzcheung.xime.plugin.core.sync.SyncClipboardSnapshot
import org.junit.Assert.*
import org.junit.Test

class ClipboardSyncPrivacyTest {
    private var clip = SyncClipboardSnapshot("local", 1)
    private var loads = 0
    private var privateMode = false
    private var contact: String? = null
    private val memory = PrivateClipMemory()

    private fun reader(write: (String) -> Unit = { error("unexpected write") }) = SyncClipboardReader(
        stamp = { clip.revision },
        load = { loads++; clip },
        privateMode = { privateMode },
        isContact = { it != null && it == contact },
        write = write,
        privateClips = memory,
    )

    @Test fun cachedCopyRechecksPrivacyBeforeSendingOrWriting() {
        val port = reader()
        val pending = port.read()
        privateMode = true
        assertTrue(port.read().sensitive)
        assertEquals(1, loads)
        assertFalse(port.writeIfUnchanged(pending, "remote"))
        privateMode = false
        assertEquals(pending, port.read())
        contact = pending.text
        assertTrue(port.read().sensitive)
        contact = null
        assertTrue(reader().read().sensitive)
    }

    @Test fun privateCopyStaysLocalAcrossReopeningUntilANewCopy() {
        val port = reader()
        privateMode = true
        assertTrue(port.changed()!!.sensitive)
        privateMode = false
        assertTrue(port.read().sensitive)
        assertTrue(reader().read().sensitive)
        clip = clip.copy(revision = 2)
        assertFalse(port.read().sensitive)
    }

    @Test fun listenerAndFinalWriteCheckDoNotTrustTheTimestampAlone() {
        val port = reader()
        val before = port.read()
        clip = clip.copy(text = "another")
        assertFalse(port.writeIfUnchanged(before, "remote"))
        assertEquals(clip, port.read())
        clip = clip.copy(sensitive = true)
        assertTrue(port.changed()!!.sensitive)
    }

    @Test fun synchronousWriteNotificationIsNotALocalCopy() {
        lateinit var port: SyncClipboardReader
        port = reader { text ->
            clip = clip.copy(text = text)
            assertNull(port.changed())
        }
        assertTrue(port.writeIfUnchanged(port.read(), "remote"))
        clip = clip.copy(revision = 2)
        assertEquals(clip, port.changed())
    }
}
