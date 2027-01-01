package com.kingzcheung.xime.rime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [RimeConfigHelper.isBrokenBuildArtifact] 单测：部署产物半成品检测。
 *
 * librime 的 prism/table 产物文件头（偏移 0）是 Metadata.format 字符串：
 * "Rime::Prism/4.0" / "Rime::Table/4.0"。部署进行中进程被杀会留下空文件或
 * 截断文件——这类产物 mtime 比源新，librime 增量维护会跳过重编，导致该方案
 * 查询永远零命中。
 */
class BuildArtifactIntegrityTest {

    private fun newDir(): File =
        File(System.getProperty("java.io.tmpdir"), "build-artifact-test-${System.nanoTime()}")
            .apply { mkdirs() }

    private fun write(dir: File, name: String, content: ByteArray): File =
        File(dir, name).apply { writeBytes(content) }

    private val prismMagic = "Rime::Prism/".toByteArray(Charsets.US_ASCII)
    private val tableMagic = "Rime::Table/".toByteArray(Charsets.US_ASCII)

    @Test
    fun interruptedBuildRemovesAllBrokenOutputsButPreservesOtherFiles() {
        val dir = newDir()
        try {
            write(dir, "full.table.bin", byteArrayOf())
            write(dir, "t9.prism.bin", byteArrayOf(1))
            val good = write(dir, "full.prism.bin", prismMagic + "4.0".toByteArray())
            val other = write(dir, "notes.userdb", byteArrayOf(23))
            assertEquals(setOf("full.table.bin", "t9.prism.bin"),
                RimeConfigHelper.removeBrokenBuildArtifacts(dir).toSet())
            assertEquals(emptyList<String>(), RimeConfigHelper.removeBrokenBuildArtifacts(dir))
            assertTrue(good.isFile && other.readBytes().contentEquals(byteArrayOf(23)))
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun `编好的方案比部署完时短了就重编，没记过的、变长的、记录断了的不动`() {
        val dir = newDir()
        try {
            val cut = write(dir, "rime_ice.schema.yaml", ByteArray(500) { 'a'.code.toByte() })
            val list = write(dir, "default.yaml", ByteArray(90) { 'a'.code.toByte() })
            assertEquals(emptyList<String>(), RimeConfigHelper.removeBrokenBuildArtifacts(dir))
            RimeConfigHelper.recordCompiledSizes(dir)
            assertEquals(emptyList<String>(), RimeConfigHelper.removeBrokenBuildArtifacts(dir))
            write(dir, "wubi86.schema.yaml", ByteArray(10))
            cut.writeBytes(ByteArray(250) { 'a'.code.toByte() })
            list.writeBytes(ByteArray(100) { 'a'.code.toByte() })
            assertEquals(listOf("rime_ice.schema.yaml"), RimeConfigHelper.removeBrokenBuildArtifacts(dir))
            assertEquals(emptyList<String>(), RimeConfigHelper.removeBrokenBuildArtifacts(dir))
            cut.writeBytes(ByteArray(250) { 'a'.code.toByte() })
            write(dir, "compiled-sizes.txt", "default.yaml\t90\nrime_ice.schema.yaml\t2".toByteArray())
            assertEquals(emptyList<String>(), RimeConfigHelper.removeBrokenBuildArtifacts(dir))
            assertTrue(list.isFile && cut.isFile)
            // 没编好的不记长度，编好的照记。
            RimeConfigHelper.recordCompiledSizes(dir, setOf("rime_ice"))
            cut.writeBytes(ByteArray(100) { 'a'.code.toByte() })
            list.writeBytes(ByteArray(50) { 'a'.code.toByte() })
            assertEquals(listOf("default.yaml"), RimeConfigHelper.removeBrokenBuildArtifacts(dir))
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun `合法 prism 头不是损坏`() {
        val dir = newDir()
        val file = write(dir, "t9_pinyin.prism.bin", prismMagic + "4.0".toByteArray() + ByteArray(100) + byteArrayOf(7) + ByteArray(14))
        assertFalse(RimeConfigHelper.isBrokenBuildArtifact(file))
        dir.deleteRecursively()
    }

    @Test
    fun `合法 table 头不是损坏`() {
        val dir = newDir()
        val file = write(dir, "pinyin_simp.table.bin", tableMagic + "4.0".toByteArray() + ByteArray(100) + byteArrayOf(7, 0))
        assertFalse(RimeConfigHelper.isBrokenBuildArtifact(file))
        dir.deleteRecursively()
    }

    @Test
    fun `magic 错乱判损坏`() {
        val dir = newDir()
        val file = write(dir, "t9_pinyin.prism.bin", "GARBAGE-GARBAGE".toByteArray() + ByteArray(50))
        assertTrue(RimeConfigHelper.isBrokenBuildArtifact(file))
        dir.deleteRecursively()
    }

    @Test
    fun `空文件判损坏`() {
        val dir = newDir()
        val file = write(dir, "pinyin_simp.table.bin", ByteArray(0))
        assertTrue(RimeConfigHelper.isBrokenBuildArtifact(file))
        dir.deleteRecursively()
    }

    @Test
    fun `截断文件短于magic长度判损坏`() {
        val dir = newDir()
        val file = write(dir, "t9_pinyin.prism.bin", prismMagic.copyOf(5))
        assertTrue(RimeConfigHelper.isBrokenBuildArtifact(file))
        dir.deleteRecursively()
    }

    @Test
    fun `未知产物类型不做magic判定`() {
        val dir = newDir()
        val file = write(dir, "wubi86.reverse.bin", "whatever".toByteArray())
        assertFalse(RimeConfigHelper.isBrokenBuildArtifact(file))
        dir.deleteRecursively()
    }

    @Test
    fun `断电后半截全是零判损坏`() {
        val dir = newDir()
        for (name in listOf("t9_pinyin.prism.bin", "rime_ice.table.bin", "rime_ice.reverse.bin")) {
            val magic = if (name.endsWith(".prism.bin")) prismMagic else tableMagic
            assertTrue(name, RimeConfigHelper.isBrokenBuildArtifact(write(dir, name, magic + ByteArray(50) { 1 } + ByteArray(4096))))
            assertFalse(name, RimeConfigHelper.isBrokenBuildArtifact(write(dir, name, magic + ByteArray(4096) + ByteArray(50) { 1 })))
        }
        dir.deleteRecursively()
    }

    @Test
    fun `文件不存在判损坏`() {
        val dir = newDir()
        assertTrue(RimeConfigHelper.isBrokenBuildArtifact(File(dir, "missing.prism.bin")))
        dir.deleteRecursively()
    }
}
