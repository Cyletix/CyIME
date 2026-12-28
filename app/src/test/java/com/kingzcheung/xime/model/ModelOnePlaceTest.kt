package com.kingzcheung.xime.model

import com.kingzcheung.xime.settings.StorageStats
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 安卓不许应用建硬链接（#1316 附带发现 1：同一个整句模型在 models/ 和 rime/ 各占一份，多占两百多 MB）。
 * 这里让硬链接总是失败，走手机上那条路：同一个模型只有一份真文件，在 rime/。
 */
class ModelOnePlaceTest {
    @get:Rule val temporary = TemporaryFolder()
    private val refused: (File, File) -> Unit = { _, _ -> throw java.nio.file.AccessDeniedException("link") }
    private val ours = { _: String, _: File -> true }
    private val keep = { _: String, _: File -> false }

    private fun sha(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }
    private fun version(vararg files: Pair<String, String>, name: String = "v1") = ModelVersion(name, files = files.map { (file, text) ->
        ModelFile(file, "", sha(text), text.length.toLong()) })
    private fun tier(id: String, version: ModelVersion) = ModelInfo(id, id, "", ModelCategory.CANDIDATE, versions = listOf(version))
    private fun download(vararg files: Pair<String, String>) = temporary.newFolder().apply {
        files.forEach { (file, text) -> File(this, file).writeText(text) } }
    private fun onlyInRuntime(source: File, runtime: File, vararg names: String) = names.forEach { name ->
        assertTrue("$name 真文件要在 rime/", File(runtime, name).isFile && !Files.isSymbolicLink(File(runtime, name).toPath()))
        assertTrue("$name 在 models/ 里只是链接", isRuntimeLink(File(source, name)))
        assertTrue(Files.isSameFile(File(source, name).toPath(), File(runtime, name).toPath()))
    }
    private fun clean(vararg dirs: File) = dirs.forEach { dir ->
        assertTrue(dir.list()!!.toList().toString(), dir.list()!!.none { it.startsWith(".") }) }

    private val words = "t9_ngram.lm" to "word model"
    private val rerank = "t9_rerank.onnx" to "rerank"

    @Test fun aDownloadIsMovedNotCopied() {
        val source = download(words, rerank); val runtime = temporary.newFolder("rime"); val v = version(words, rerank)
        assertTrue(installCandidateModel(source, runtime, v, refused, keep))
        assertEquals("word model", File(runtime, "t9_ngram.lm").readText())
        onlyInRuntime(source, runtime, "t9_ngram.lm", "t9_rerank.onnx")
        assertTrue("下载目录照样认得出装的是哪一版", hasDownloadedModelFiles(source, v))
        assertFalse("再来一次什么都不用做", installCandidateModel(source, runtime, v, refused, keep))
        clean(source, runtime)
    }

    /** 以前的版本拷成了两份：升级后第一次完整启动收成一份，rime/ 里正在用的那份不动。 */
    @Test fun twoCopiesFromEarlierVersionsBecomeOne() {
        val source = download(words, rerank); val runtime = download(words, rerank); val v = version(words, rerank)
        val used = Files.readAttributes(File(runtime, "t9_ngram.lm").toPath(), java.nio.file.attribute.BasicFileAttributes::class.java).fileKey()
        assertFalse(installCandidateModel(source, runtime, v, refused, keep))
        onlyInRuntime(source, runtime, "t9_ngram.lm", "t9_rerank.onnx")
        assertEquals(used, Files.readAttributes(File(runtime, "t9_ngram.lm").toPath(), java.nio.file.attribute.BasicFileAttributes::class.java).fileKey())
        clean(source, runtime)
    }

    @Test fun aUsersOwnModelStillStopsTheInstallAndNothingMoves() {
        val source = download(words, rerank); val runtime = download("t9_ngram.lm" to "my own model")
        assertThrows(KeptUserModelException::class.java) { installCandidateModel(source, runtime, version(words, rerank), refused, keep) }
        assertEquals("my own model", File(runtime, "t9_ngram.lm").readText())
        assertFalse(isRuntimeLink(File(source, "t9_ngram.lm")))
        assertEquals("word model", File(source, "t9_ngram.lm").readText())
        assertFalse(File(runtime, "t9_rerank.onnx").exists())
    }

    @Test fun moveNeverOverwritesAFileThatAppearedMeanwhile() {
        val source = download(words); val runtime = download("t9_ngram.lm" to "appeared")
        assertThrows(IOException::class.java) { moveIntoRuntime(File(source, "t9_ngram.lm"), File(runtime, "t9_ngram.lm")) }
        assertEquals("appeared", File(runtime, "t9_ngram.lm").readText())
        assertEquals("word model", File(source, "t9_ngram.lm").readText())
        clean(source, runtime)
    }

    /** 只换重排：190 MB 的词组模型用手机上那份，不下载也不拷。 */
    @Test fun changingOnlyTheRerankKeepsOneWordModel() {
        val runtime = temporary.newFolder("rime"); val stored = File(temporary.root, "models/t9-ngram")
        download(words, rerank).copyRecursively(stored)
        installCandidateModel(stored, runtime, version(words, rerank), refused, keep)
        val next = "t9_rerank.onnx" to "bigger rerank"; val v2 = version(words, next, name = "v2")
        val staging = temporary.newFolder()
        assertTrue(reuseModelFile(v2.files[0], listOf(stored, runtime), File(staging, "t9_ngram.lm"), runtime, refused))
        assertTrue("暂存里只放链接", isRuntimeLink(File(staging, "t9_ngram.lm")))
        File(staging, "t9_rerank.onnx").writeText(next.second)
        validateDownloadedModel(staging, v2)
        installDownloadedModel(staging, stored)
        assertEquals("换目录时只删链接", "word model", File(runtime, "t9_ngram.lm").readText())
        assertTrue(installCandidateModel(stored, runtime, v2, refused, ours))
        assertEquals("bigger rerank", File(runtime, "t9_rerank.onnx").readText())
        onlyInRuntime(stored, runtime, "t9_ngram.lm", "t9_rerank.onnx")
        clean(stored, runtime)
    }

    /** 换档以后，上一档留下的链接也指着 rime/ 里的同名文件：不能还认成上一档。 */
    @Test fun afterChangingTierTheOldLinksAreNotTheActiveOne() {
        val runtime = temporary.newFolder("rime")
        val big = tier("big", version(words, rerank)); val bigDir = download(words, rerank)
        val small = tier("small", version("t9_ngram.lm" to "small", "t9_rerank.onnx" to "tiny")); val smallDir = download("t9_ngram.lm" to "small", "t9_rerank.onnx" to "tiny")
        val variants = listOf(big to bigDir, small to smallDir)
        installCandidateModel(bigDir, runtime, big.versions.single(), refused, ours)
        assertEquals("big", activeVariant(runtime, variants)?.id)
        installCandidateModel(smallDir, runtime, small.versions.single(), refused, ours)
        assertEquals("small", activeVariant(runtime, variants)?.id)
        assertFalse(hasDownloadedModelFiles(bigDir, big.versions.single()))
        assertTrue(bigDir.deleteRecursively())
        assertEquals("删掉上一档的目录只删链接", "small", File(runtime, "t9_ngram.lm").readText())
    }

    /** 两档词组模型是同一份、只有重排不同：认的是重排也对得上的那一档。 */
    @Test fun tiersSharingTheWordModelAreToldApartByTheRest() {
        val runtime = temporary.newFolder("rime")
        val lite = tier("lite", version(words, rerank)); val liteDir = download(words, rerank)
        val compact = tier("compact", version(words, "t9_rerank.onnx" to "eight layers")); val compactDir = download(words, "t9_rerank.onnx" to "eight layers")
        val variants = listOf(lite to liteDir, compact to compactDir)
        installCandidateModel(liteDir, runtime, lite.versions.single(), refused, ours)
        installCandidateModel(compactDir, runtime, compact.versions.single(), refused, ours)
        assertEquals("compact", activeVariant(runtime, variants)?.id)
        onlyInRuntime(compactDir, runtime, "t9_ngram.lm", "t9_rerank.onnx")
    }

    /** 换档换到一半进程被收掉：词组模型相同、重排还没换，不能认成新的一档，不然旧档的下载会被清掉。 */
    @Test fun aHalfFinishedTierChangeBelongsToNobodyNew() {
        val runtime = temporary.newFolder("rime")
        val lite = tier("lite", version(words, rerank)); val liteDir = download(words, rerank)
        val compact = tier("compact", version(words, "t9_rerank.onnx" to "eight layers")); val compactDir = download("t9_rerank.onnx" to "eight layers")
        installCandidateModel(liteDir, runtime, lite.versions.single(), refused, ours)
        Files.createSymbolicLink(File(compactDir, "t9_ngram.lm").toPath(), File(runtime, "t9_ngram.lm").toPath())
        assertEquals("lite", activeVariant(runtime, listOf(compact to compactDir, lite to liteDir))?.id)
    }

    /** 「清除离线模型」会逐档删：rime/ 里整套是轻量档在用时，删精简档不能拆掉它。 */
    @Test fun deletingOneTierLeavesTheTierInUseAlone() {
        val lite = tier("lite", version(words, rerank)); val compact = tier("compact", version(words, "t9_rerank.onnx" to "eight layers"))
        val tiers = listOf(lite, compact); val runtime = download(words, rerank)
        assertTrue(usedByAnotherTier(runtime, compact, tiers))
        assertFalse(usedByAnotherTier(runtime, lite, tiers))
        assertFalse("谁都不完整时照旧按文件认", usedByAnotherTier(download(words), compact, tiers))
    }

    @Test fun aMoveCutOffBetweenItsTwoStepsIsFinishedNextTime() {
        val source = download(rerank); val runtime = download(words)
        val id = java.util.UUID.randomUUID()
        Files.createSymbolicLink(File(source, ".t9_ngram.lm.$id.link").toPath(), File(runtime, "t9_ngram.lm").toPath())
        Files.createSymbolicLink(File(source, ".t9_rerank.onnx.$id.link").toPath(), File(runtime, "t9_rerank.onnx").toPath())
        finishInterruptedMoves(source)
        assertTrue(isRuntimeLink(File(source, "t9_ngram.lm")))
        assertEquals("rerank", File(source, "t9_rerank.onnx").readText())
        assertTrue(hasDownloadedModelFiles(source, version(words, rerank)))
        clean(source)
    }

    @Test fun storagePageCountsTheModelOnceUnderModels() {
        val files = temporary.newFolder("files"); val runtime = File(files, "rime").apply { mkdirs() }
        val stored = File(files, "models/t9-ngram"); download(words, rerank).copyRecursively(stored)
        File(runtime, "default.yaml").writeText("12345")
        installCandidateModel(stored, runtime, version(words, rerank), refused, keep)
        val outside = File(temporary.root, "outside").apply { writeText("elsewhere") }
        Files.createSymbolicLink(File(files, "models/other").toPath(), outside.toPath())
        val counter = StorageStats.SizeCounter(linkedInto = runtime)
        assertEquals("模型算在模型里，别处的链接不跟", 16L, counter.count(File(files, "models")))
        assertEquals("方案只剩自己的", 5L, counter.count(runtime))
    }
}
