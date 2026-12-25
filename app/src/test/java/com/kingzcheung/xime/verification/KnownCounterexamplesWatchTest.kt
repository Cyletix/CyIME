package com.kingzcheung.xime.verification

import android.app.Application
import android.content.Context
import android.content.res.AssetManager
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.service.CandidateState
import com.kingzcheung.xime.service.EditorSessionInputPolicy
import com.kingzcheung.xime.service.ImeKeyRouter
import com.kingzcheung.xime.service.ImeTextCommit
import com.kingzcheung.xime.service.InputUIState
import com.kingzcheung.xime.service.XimeInputMethodService
import com.kingzcheung.xime.settings.InputProfiles
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.PackageDefaults
import com.kingzcheung.xime.settings.RimeYamlCheck
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SchemaManifestManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.SpellingPatches
import com.kingzcheung.xime.ui.keyboard.KeySlide
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.SlideKeyboard
import com.kingzcheung.xime.ui.keyboard.forSlideKeyboard
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 已知真实反例监测测试（对应 verification/counterexamples.yaml 中的 CE-001..CE-005）。
 *
 * 本次建立验证体系遵循「不改变现有产品行为」，故将试点自动化验证真实抓出的 5 条生产代码反例
 * 锁定在此监测套件中（断言当前反例仍可复现）；
 * 一旦未来修复了任一条缺陷，对应的 Watch 测试会立即失败提醒，将其转正为永久阻断门禁并更新 counterexamples.yaml。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class KnownCounterexamplesWatchTest {

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun ce001_forSlideKeyboardWithoutManualSlideViewFlagWipesMergedKeyLettersOnSave() {
        SettingsPreferences.getPrefsPublic(app).edit().clear().commit()
        KeysConfigHelper.loadConfig(app)
        val initial = KeyboardInputPreferences()
        initial.save(app)
        assertTrue(KeySlide.KEY_LETTERS in KeyboardInputPreferences.read(app).keySlides.merged)

        // 直接拿 forSlideKeyboard 结果存盘（未手工补 .copy(slideView = true)）
        val runtime = KeyboardInputPreferences.read(app)
            .forSlideKeyboard(SlideKeyboard.CHINESE_LETTERS, InputProfiles.current("rime_ice"))
        assertFalse("CE-001 现状：forSlideKeyboard 未置 slideView=true", runtime.slideView)
        runtime.save(app)
        assertFalse(
            "CE-001 已修复！请将本断言转正为 GESTURE-004 主门禁并关闭 verification/counterexamples.yaml#CE-001",
            KeySlide.KEY_LETTERS in KeyboardInputPreferences.read(app).keySlides.merged,
        )
    }

    @Test
    fun ce002_rimeYamlCheckThrowsUncaughtReaderExceptionOnNulCharacter() {
        val caught = runCatching { RimeYamlCheck.problem("\u0000") }.exceptionOrNull()
        assertNotNull(
            "CE-002 已修复！请移除 Fuzz 中的 NUL 隔离并关闭 verification/counterexamples.yaml#CE-002",
            caught,
        )
        assertEquals("ReaderException", caught!!::class.java.simpleName)
    }

    @Test
    fun ce003_unspecifiedExternalSchemaCornerSymbolIsRewrittenInHalfWidth() {
        SettingsPreferences.setPunctuationFullWidth(app, false)
        val service = mock<XimeInputMethodService>()
        val uiState = mutableStateOf(InputUIState(currentSchemaId = "external_lince", isAsciiMode = false))
        val candidateState = mutableStateOf(CandidateState())
        val policy = EditorSessionInputPolicy()
        val router = ImeKeyRouter(service)
        doReturn(uiState).`when`(service).uiState
        doReturn(candidateState).`when`(service).candidateState
        doReturn(policy).`when`(service).editorInputPolicy
        doReturn(router).`when`(service).keyRouter
        doAnswer { inv -> app.getSharedPreferences(inv.getArgument(0), inv.getArgument(1)) }
            .`when`(service).getSharedPreferences(org.mockito.kotlin.any(), org.mockito.kotlin.any())

        val literal = ImeTextCommit(service).keyboardLiteral("』", hardware = false)
        assertEquals(
            "CE-003 已修复！请将未绑定语言外部方案纳入 RIME-004 主门禁并关闭 verification/counterexamples.yaml#CE-003",
            "\"",
            literal,
        )
    }

    /** 2026-12-25 已修：有自己那一段就原地换，不再挪到最前面。留着防回归。 */
    @Test
    fun ce004_alternatingSpellingAndPackageSyncDoesNotRewrite() {
        val root = Files.createTempDirectory("ce004-").toFile()
        try {
            val files = File(root, "files").apply { mkdirs() }
            val rime = File(files, "rime").apply { mkdirs() }
            val context: Context = mock { on { filesDir } doReturn files }
            File(rime, "demo_p.schema.yaml").writeText(
                "schema:\n  schema_id: demo_p\npunctuator:\n  __include: default:/punctuator\n  half_shape:\n    __include: default:/punctuator/half_shape\n",
            )
            val kept = PackageDefaults.fileName("pkg_ce4")
            File(rime, kept).writeText(PackageDefaults.extract("punctuator:\n  half_shape:\n    '/': '/'\n")!!)
            File(SchemaManifestManager.getManifestsDir(context).apply { mkdirs() }, "pkg_ce4.json")
                .writeText("""{"installedAt":"2026-12-18T12:00:00+0900","files":{"demo_p.schema.yaml":{},"$kept":{}}}""")
            val custom = File(rime, "demo_p.custom.yaml")
            val rules = listOf("\"speller/algebra/+\": [derive/^n/l/]")

            custom.writeText(SpellingPatches.patch("", rules)!!)
            assertTrue(PackageDefaults.sync(context, rime))
            // 用完全相同的拼写规则再次 patch（以前块被移回 patch: 首行，两边每次启动都互相重写一遍）
            val settled = custom.readText()
            assertEquals("拼写规则没变，不该动文件", settled, SpellingPatches.patch(settled, rules))
            assertFalse("包标点没变，不该动文件", PackageDefaults.sync(context, rime))
            assertEquals(settled, custom.readText())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun ce005_postInstallExceptionLeavesHalfInstalledPackageOnDisk() {
        val root = Files.createTempDirectory("ce005-").toFile()
        try {
            val files = File(root, "files").apply { mkdirs() }
            val cache = File(root, "cache").apply { mkdirs() }
            val rime = File(files, "rime").apply { mkdirs() }
            val assets: AssetManager = mock()
            // 故障注入：模拟安装后写 SharedPreferences 失败
            val context: Context = mock {
                on { filesDir } doReturn files
                on { cacheDir } doReturn cache
                on { getAssets() } doReturn assets
                on { getSharedPreferences(org.mockito.kotlin.any(), org.mockito.kotlin.any()) } doAnswer {
                    throw IllegalStateException("injected post-install prefs failure")
                }
            }
            val market = SchemaManager.getMarketDir(context, "pkg_ce5").apply { mkdirs() }
            ZipOutputStream(FileOutputStream(File(market, "pkg_ce5.zip"))).use { z ->
                z.putNextEntry(ZipEntry("half_schema.schema.yaml"))
                z.write("schema:\n  schema_id: half_schema\n  name: Half\n".toByteArray())
                z.closeEntry()
            }
            val result = runBlocking {
                SchemaManager.installPackageFromMarketDir(
                    context, "pkg_ce5", "Half", fromMarket = true, switchEnabled = false,
                )
            }
            assertFalse(result.success)
            assertTrue(
                "CE-005 已修复！请将后置异常回滚转正为 RIME-005 主门禁并关闭 verification/counterexamples.yaml#CE-005",
                File(rime, "half_schema.schema.yaml").isFile &&
                    SchemaManifestManager.getManifestFile(context, "pkg_ce5").isFile,
            )
        } finally {
            root.deleteRecursively()
        }
    }
}
