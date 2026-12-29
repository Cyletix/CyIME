package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * 安装包和插件市场带的插件包，要和 plugins/ 里的源码是同一版（#1352）。
 *
 * 12-04 起翻译、AI 改写、AI 回复的源码升到 0.6.0、0.7.0、0.10.0，包一直没重打：1.16.8～1.16.14 装到手机上的
 * 还是旧的，下好了日语模型，翻译栏仍说「离线只能中英互译」。以前没有检查会发现这件事。
 * 没过时：升 manifest.yaml 的 version，跑 `python3 scripts/build-plugin-market.py`，新包和目录一起提交。
 */
class PluginPackagesCurrentTest {
    private val index = XimeIndexParser.parsePluginsDirectIndex(repoFile("store/plugins/index.yaml").readText())

    private data class Source(val dir: File, val id: String, val version: String, val minHost: String)

    /** 市场里有的插件的源码；windows-sync 直接内置、通讯录单独装，都不在市场里。 */
    private val sources = repoFile("plugins").listFiles().orEmpty().mapNotNull { dir ->
        val text = File(dir, "manifest.yaml").takeIf(File::isFile)?.readText() ?: return@mapNotNull null
        fun field(name: String) = Regex("""(?m)^$name:\s*['"]?([^'"\s]+)""").find(text)?.groupValues?.get(1).orEmpty()
        Source(dir, field("id"), field("version"), field("minHostVersion"))
    }.filter { source -> index.plugins.any { it.id == source.id } }

    @Test fun `市场目录写的当前版本就是源码的版本`() {
        assertEquals("市场目录里有插件找不到源码", index.plugins.map { it.id }.toSet(), sources.map { it.id }.toSet())
        for (source in sources) {
            val entry = index.plugins.single { it.id == source.id }
            assertEquals("${source.dir.name} 的包没跟上源码", source.version, entry.currentVersion)
            assertEquals("${source.dir.name} 的第一条不是当前版本", source.version, entry.versions.first().version)
            assertEquals(source.dir.name, ">=${source.minHost}", entry.appVersion)
        }
    }

    @Test fun `当前版本的包里就是现在的源码`() {
        for (source in sources) {
            val version = index.plugins.single { it.id == source.id }.resolvedVersion()!!
            val name = version.downloadUrls.first().url.substringAfterLast('/')
            val packed = ZipFile(repoFile("store/plugins/packages/$name")).use { zip ->
                zip.entries().asSequence().filterNot { it.isDirectory }
                    .associate { it.name to zip.getInputStream(it).use { input -> input.readBytes() } }
            }
            val files = source.dir.walkTopDown().filter { it.isFile && !it.name.startsWith(".") }
                .associateBy { it.relativeTo(source.dir).invariantSeparatorsPath }.toMutableMap()
            // 用到宿主自带模块的，包里也带一份：电脑版的插件宿主只认包里的 libs/（安卓有内置的，不看这份）。
            if ("require(\"cyime_ai\")" in File(source.dir, "main.lua").readText())
                files["libs/cyime_ai.lua"] = repoFile("plugin-core/src/main/resources/com/kingzcheung/xime/plugin/core/builtin/cyime_ai.lua")
            assertEquals("${source.dir.name} 包里的文件", files.keys, packed.keys)
            for ((path, file) in files) {
                assertTrue("$name 里的 $path 和源码不一样：升版本号后重新打包", normalized(path, file.readBytes()).contentEquals(packed.getValue(path)))
            }
        }
    }

    @Test fun `目录里每个版本的包都在，校验值对得上`() {
        for (plugin in index.plugins) for (version in plugin.versions) for (copy in version.downloadUrls) {
            val file = repoFile("store/plugins/packages/${copy.url.substringAfterLast('/')}")
            val sha = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
            assertEquals(file.name, copy.sha256, sha)
        }
    }

    /** 打包时把脚本的换行统一成 \n（Windows 上检出的是 \r\n）。 */
    private fun normalized(path: String, bytes: ByteArray): ByteArray =
        if (path.endsWith(".lua") || path.endsWith(".yaml")) bytes.toString(Charsets.ISO_8859_1).replace("\r\n", "\n").toByteArray(Charsets.ISO_8859_1)
        else bytes

    /** Gradle 跑单元测试时工作目录是 app/；直接在仓库根跑也认。 */
    private fun repoFile(path: String): File =
        listOf(File("../$path"), File(path)).firstOrNull { it.exists() } ?: error("找不到 $path")
}
