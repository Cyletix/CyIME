package com.kingzcheung.xime.model

import android.system.Os
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** 在真的安卓文件系统和 SELinux 规则下看：下载的整句模型装好以后只占一份空间（#1316 附带发现 1）。 */
@RunWith(AndroidJUnit4::class)
class ModelOnePlaceDeviceTest {
    private val root = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "one-place-test")

    @After fun clean() { root.deleteRecursively() }

    @Test fun installedModelTakesTheSpaceOnce() {
        root.deleteRecursively()
        val stored = File(root, "models/t9-ngram").apply { mkdirs() }; val runtime = File(root, "rime").apply { mkdirs() }
        val bytes = ByteArray(8 shl 20) { (it * 31).toByte() }
        File(stored, "t9_ngram.lm").writeBytes(bytes)
        val hardLink = runCatching { hardLink(File(root, "second-name"), File(stored, "t9_ngram.lm")) }
        Log.w("ModelOnePlace", "hard link on this Android: ${hardLink.exceptionOrNull() ?: "allowed"}")
        File(root, "second-name").delete()
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val version = ModelVersion("v1", files = listOf(ModelFile("t9_ngram.lm", "", sha, bytes.size.toLong())))
        fun blocks() = listOf(File(stored, "t9_ngram.lm"), File(runtime, "t9_ngram.lm")).map { Os.lstat(it.path) }
            .distinctBy { it.st_ino }.sumOf { it.st_blocks * 512 }

        assertTrue(installCandidateModel(stored, runtime, version))
        assertTrue("装好以后占 ${blocks()} 字节", blocks() < bytes.size * 3L / 2)
        assertTrue(Files.isSameFile(File(stored, "t9_ngram.lm").toPath(), File(runtime, "t9_ngram.lm").toPath()))
        assertArrayEquals(bytes, File(runtime, "t9_ngram.lm").readBytes())
        assertFalse(installCandidateModel(stored, runtime, version))

        // 以前的版本拷成两份的，收成一份。
        File(stored, "t9_ngram.lm").delete(); File(stored, "t9_ngram.lm").writeBytes(bytes)
        assertTrue(blocks() > bytes.size * 3L / 2)
        assertFalse(installCandidateModel(stored, runtime, version))
        assertTrue("收成一份以后占 ${blocks()} 字节", blocks() < bytes.size * 3L / 2)
        assertEquals("硬链接在安卓上建不了，这台上${if (hardLink.isSuccess) "却能建" else "确实建不了"}", true, hardLink.isFailure)
    }
}
