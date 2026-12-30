package com.kingzcheung.xime.handwriting.training

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** 手写样本的保存：写到一半断掉不连累后面的，清空时连应用里的副本一起删。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class)
class TrainingSampleStoreTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val store get() = TrainingSampleStore(context, "handwriting_test")
    private val exports get() = File(context.filesDir, "exports")

    @Before fun clean() {
        File(context.filesDir, "handwriting_test").deleteRecursively()
        exports.deleteRecursively()
    }

    private fun sample(label: String) = TrainingSample(
        prompt = TrainingPrompt(id = "t:$label", type = TrainingPromptType.Chinese, label = label, source = "test"),
        canvasWidthPx = 100f, canvasHeightPx = 100f, density = 1f,
        strokes = listOf(TrainingStroke(listOf(TrainingPoint(1f, 2f, 0)))), createdAtMs = 1000,
    )

    private fun TrainingSampleStore.save(label: String) = append(sample(label), "test", "test")

    /** 存储写满、进程被杀，末尾留下半条：以前下一条和它粘成一行，两条都没了。 */
    @Test fun halfWrittenLineDoesNotSwallowTheNextSample() {
        store.save("一")
        store.samples().appendText("""{"format":"cyime-handwriting-training","id":"half","prompt_id":"t:半","strokes":[[1""")
        store.save("二")
        assertEquals(mapOf("t:一" to 1, "t:二" to 1), store.countsByPrompt())
        assertEquals(2, store.samples().readLines().size)
        assertTrue(store.samples().readText().endsWith("\n"))
    }

    /** 半条比一次往回读的块还长，前面的样本照样留着；整个文件只有半条时从头写。 */
    @Test fun longHalfLineIsRemovedWhole() {
        store.save("一")
        store.samples().appendText("{\"id\":\"half\",\"x\":\"" + "字".repeat(9000))
        store.save("二")
        assertEquals(mapOf("t:一" to 1, "t:二" to 1), store.countsByPrompt())
        store.samples().writeText("{\"id\":\"half\",\"x\":\"" + "字".repeat(9000))
        store.save("三")
        assertEquals(mapOf("t:三" to 1), store.countsByPrompt())
    }

    /** 末尾那条是完整的、只差换行：不能当半条删掉。导入备份走同一条路。 */
    @Test fun completeLastLineWithoutNewlineIsKept() {
        store.save("一")
        store.samples().writeText(store.samples().readText().trimEnd('\n'))
        val backup = """{"format":"cyime-handwriting-training","id":"b1","prompt_id":"t:备","type":"chinese"}"""
        assertEquals(1, store.importSamples(sequenceOf(backup)).values.sum())
        store.save("二")
        assertEquals(mapOf("t:一" to 1, "t:备" to 1, "t:二" to 1), store.countsByPrompt())
        assertEquals(0, store.importSamples(sequenceOf(backup)).size)
    }

    /** 以前的版本留在中间的坏行：分享时跳过，以前一行坏的整份都分享不了。 */
    @Test fun unreadableOldLineDoesNotBlockSharing() {
        HandwritingContribution.setConsented(context)
        val contributed = TrainingSampleStore(context, HandwritingContribution.STORE_NAME)
        contributed.clearSamples()
        contributed.save("一")
        contributed.samples().appendText("{\"id\":\"half\",{\"id\":\"next\"}\n")
        contributed.save("二")
        val lines = contributed.snapshotForExport(licensedShare = true)!!.readLines()
        assertEquals(listOf("一", "二"), lines.map { org.json.JSONObject(it).getString("label") })
        contributed.clearSamples()
    }

    @Test fun clearingAlsoRemovesSharedCopies() {
        store.save("一")
        val shared = store.snapshotForExport()!!.apply { setLastModified(System.currentTimeMillis() - TrainingSampleStore.SNAPSHOT_KEEP_MS - 60_000) }
        val justShared = File(exports, "cyime_handwriting_test_20260101_000002.jsonl").apply { writeText("recent") }
        val other = File(exports, "CyIME配置-2026-12-30.zip").apply { writeText("x") }
        store.clearSamples()
        assertFalse(shared.exists())
        assertTrue("刚分享的对方可能还没读", justShared.isFile)
        store.removeOldSnapshots(System.currentTimeMillis() + TrainingSampleStore.SNAPSHOT_KEEP_MS + 60_000)
        assertFalse(justShared.exists())
        assertTrue("别的导出不能动", other.isFile)
        assertEquals(emptyMap<String, Int>(), store.countsByPrompt())
    }

    /** 每次分享都留一整份，以前只增不减；刚分享的那份别的应用可能还没读，先留着。 */
    @Test fun oldSharedCopiesAreRemovedOnTheNextShare() {
        store.save("一")
        val now = System.currentTimeMillis()
        exports.mkdirs()
        val old = File(exports, "cyime_handwriting_test_20260101_000000.jsonl").apply {
            writeText("old"); setLastModified(now - TrainingSampleStore.SNAPSHOT_KEEP_MS - 60_000)
        }
        val recent = File(exports, "cyime_handwriting_test_20260101_000001.jsonl").apply {
            writeText("recent"); setLastModified(now - 60_000)
        }
        assertTrue(store.snapshotForExport()!!.isFile)
        assertFalse(old.exists())
        assertTrue(recent.isFile)
    }
}
