package com.kingzcheung.xime.clipboard

import android.content.ClipData
import android.content.Context
import android.graphics.Bitmap
import android.os.PersistableBundle
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.CoroutineTestRule
import com.kingzcheung.xime.clipboard.sync.ClipboardClock
import com.kingzcheung.xime.clipboard.sync.WindowsPeer
import com.kingzcheung.xime.clipboard.sync.WindowsSecureTransport
import com.kingzcheung.xime.plugin.core.api.ClipboardProfile
import com.kingzcheung.xime.settings.IncognitoState
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowClipboardManager
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class)
class ReceivedImageTest {
    @get:Rule val main = CoroutineTestRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clipboard = requireNotNull(context.getSystemService(android.content.ClipboardManager::class.java))
    private val manager by lazy { ClipboardManager.getInstance(context) }

    private val png = ByteArrayOutputStream().also { out ->
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        bitmap.recycle()
    }.toByteArray()
    private val hash = ClipboardProfile.sha256Hex(png)

    @Before fun setUp() {
        ClipboardTestReset.reset()
        // FileProvider caches its roots by authority. Robolectric changes the files directory per test.
        Robolectric.setupContentProvider(FileProvider::class.java)
    }

    @After fun tearDown() = ClipboardTestReset.reset()

    @Test fun revokedWriteDoesNotPublishHistoryOrKeepAFileAndCanRetry() = runBlocking {
        clipboard.setPrimaryClip(ClipData.newPlainText("local", "new copy"))
        val history = manager.images.images.value
        val files = ClipboardImages.unkeptFiles(context)
        val prefs = context.getSharedPreferences("clipboard_images", Context.MODE_PRIVATE)
        val saved = prefs.getString("history", null)

        // The first check admits the download. Enter private mode before the staged URI can be used.
        try {
            assertFalse(manager.receiveSyncedImage(png, "clipboard.png", hash) {
                IncognitoState.manual = true
                true
            })
        } finally {
            IncognitoState.manual = false
        }
        assertEquals("new copy", clipboard.primaryClip!!.getItemAt(0).text)
        assertEquals(history, manager.images.images.value)
        assertEquals(saved, prefs.getString("history", null))
        assertEquals(files, ClipboardImages.unkeptFiles(context))

        assertTrue(manager.receiveSyncedImage(png, "clipboard.png", hash))
        val image = manager.images.images.value.single()
        assertEquals(hash, image.sha256)
        assertEquals(image.uri, clipboard.primaryClip!!.getItemAt(0).uri.toString())
    }

    @Test fun sensitiveClipboardCannotBeReplacedEvenWithoutAPullGuard() = runBlocking {
        val privateClip = ClipData.newPlainText("private", "keep")
        privateClip.description.extras = PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
        clipboard.setPrimaryClip(privateClip)
        assertFalse(manager.receiveSyncedImage(png, "clipboard.png", hash))
        assertEquals("keep", clipboard.primaryClip!!.getItemAt(0).text)
        assertTrue(manager.images.images.value.isEmpty())
        assertTrue(ClipboardImages.unkeptFiles(context).isEmpty())
    }

    @Test fun systemWriteFailureDiscardsOnlyTheStagedFile() = runBlocking {
        val images = manager.images
        val history = images.images.value
        val files = ClipboardImages.unkeptFiles(context)
        var attempted = false
        assertFalse(images.saveReceivedImage(png, "image/png", hash, 100) {
            attempted = true
            throw SecurityException("write denied")
        })
        assertTrue(attempted)
        assertEquals(history, images.images.value)
        assertEquals(files, ClipboardImages.unkeptFiles(context))
    }

    @Implements(android.content.ClipboardManager::class)
    class RestrictedClipboard : ShadowClipboardManager() {
        companion object {
            var denyRead = false
        }

        @Implementation
        override fun getPrimaryClip(): ClipData? {
            if (denyRead) throw SecurityException("read denied")
            return super.getPrimaryClip()
        }
    }

    @Test
    @Config(shadows = [RestrictedClipboard::class])
    fun lostReadAccessKeepsTheGrantedUriWithoutPublishingHistory() = runBlocking {
        try {
            RestrictedClipboard.denyRead = true
            repeat(2) {
                assertFalse(manager.receiveSyncedImage(png, "clipboard.png", hash))
                assertTrue(manager.images.images.value.isEmpty())
            }
        } finally {
            RestrictedClipboard.denyRead = false
        }
        val uri = requireNotNull(clipboard.primaryClip!!.getItemAt(0).uri)
        val file = ClipboardImages.unkeptFiles(context).single()
        assertEquals(uri.lastPathSegment, file.name)
        assertArrayEquals(png, file.readBytes())

        assertTrue(manager.receiveSyncedImage(png, "clipboard.png", hash))
        assertEquals(hash, manager.images.images.value.single().sha256)
        assertEquals(1, ClipboardImages.unkeptFiles(context).size)
    }

    @Test fun cancellationAfterSystemWriteKeepsTheImageAndRejectsAnOlderPull() = runBlocking {
        val peer = WindowsPeer("pc", "PC", "https://127.0.0.1:18740", "a".repeat(64), "b".repeat(43))
        val base = ClipboardClock.noteLocal("before-cancel", System.currentTimeMillis())
        val oldHash = ClipboardProfile.sha256Hex("older".toByteArray())
        val tags = mutableListOf<String?>()
        var downloads = 0
        val transport = WindowsSecureTransport(
            peer = { peer },
            exchange = { _, _, _, _, etag ->
                tags += etag
                val older = tags.size > 2
                200 to JSONObject().put("type", "image").put("text", "").put("size", png.size)
                    .put("hash", if (older) oldHash else hash).put("has_data", true)
                    .put("data_name", "clipboard.png").put("source", "PC")
                    .put("stamp", base + if (older) 280 else 300)
            },
            fetchBlob = { _, _, _ -> downloads++; png },
        )
        transport.beginImagePull = {
            WindowsSecureTransport.ImageReceiver({ true }) { profile, bytes, canWrite, confirm ->
                manager.receiveSyncedImage(bytes, "clipboard.png", profile.hash,
                    onConfirmed = confirm, canWrite = canWrite)
            }
        }

        val job = launch {
            // Robolectric delivers this notification synchronously inside setPrimaryClip.
            val listener = android.content.ClipboardManager.OnPrimaryClipChangedListener { cancel() }
            clipboard.addPrimaryClipChangedListener(listener)
            try { transport.pull() } finally { clipboard.removePrimaryClipChangedListener(listener) }
        }
        job.join()
        assertTrue(job.isCancelled)
        val uri = requireNotNull(clipboard.primaryClip!!.getItemAt(0).uri)
        assertEquals(uri.toString(), manager.images.images.value.single().uri)
        assertArrayEquals(png, ClipboardImages.unkeptFiles(context).single().readBytes())
        assertEquals(base + 300, ClipboardClock.stampOf(hash))

        // The cancelled pull left its ETag untouched. Retry the same image and then offer an older one.
        transport.pull()
        transport.pull()
        assertEquals(listOf(null, null, hash), tags)
        assertEquals(1, downloads)
        assertTrue(ClipboardClock.isReceived(hash))
        assertEquals(uri, clipboard.primaryClip!!.getItemAt(0).uri)
    }

    @Test fun rejectedDuplicateDoesNotRefreshAnExistingImage() = runBlocking {
        assertTrue(manager.receiveSyncedImage(png, "clipboard.png", hash, timestamp = 100))
        val original = manager.images.images.value.single()
        clipboard.setPrimaryClip(ClipData.newPlainText("local", "new copy"))
        var paired = true
        assertFalse(manager.receiveSyncedImage(png, "clipboard.png", hash, timestamp = 200) {
            paired.also { paired = false }
        })
        assertEquals(original, manager.images.images.value.single())
        assertEquals("new copy", clipboard.primaryClip!!.getItemAt(0).text)
        assertEquals(1, ClipboardImages.unkeptFiles(context).size)
    }
}
