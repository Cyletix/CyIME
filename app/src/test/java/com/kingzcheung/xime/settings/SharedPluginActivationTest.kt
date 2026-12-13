package com.kingzcheung.xime.settings

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.plugin.core.runtime.PluginManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** #1036：别的应用分享来的 .xipk 装好后先关着，不加载、不调 onLoad，等用户确认后才启用。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class SharedPluginActivationTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val id = "com.example.shared_activation_test"

    @Before fun setup() {
        PluginManager.initialize(app)
    }

    @After fun cleanup() = runBlocking {
        PluginManager.unloadPlugin(id)
        com.kingzcheung.xime.ui.settings.uninstallPluginCompletely(app, id)
        Unit
    }

    private fun xipk(version: String, valid: Boolean = true): File {
        val file = File(app.cacheDir, "shared-$version.xipk")
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.yaml"))
            zip.write("id: $id\nname: 分享测试\nversion: $version\ntype: tool\nentry: main.lua\n".toByteArray())
            if (valid) {
                zip.putNextEntry(ZipEntry("main.lua"))
                zip.write("local plugin = {}\nreturn plugin\n".toByteArray())
            }
        }
        return file
    }

    @Test fun sharedNewPluginIsInstalledDisabledAndNotLoaded() = runBlocking {
        val result = ImportManager.import(app, Uri.fromFile(xipk("1.0.0")), confirmPluginActivation = true)
        assertTrue(result is ImportManager.ImportResult.Plugin)
        result as ImportManager.ImportResult.Plugin
        assertTrue(result.needsActivation)
        assertFalse(result.replaced)
        assertFalse(SettingsPreferences.isPluginEnabled(app, id))
        PluginManager.loadEnabledPlugins()
        assertNull(PluginManager.getPluginInstance(id))

        // 用户确认后才启用并加载。
        com.kingzcheung.xime.ui.settings.setToolPluginEnabled(app, id, true)
        assertTrue(SettingsPreferences.isPluginEnabled(app, id))
        assertTrue(PluginManager.getPluginInstance(id) != null)
    }

    @Test fun sharedReplacementOfEnabledPluginStopsItUntilConfirmed() = runBlocking {
        assertTrue(ImportManager.import(app, Uri.fromFile(xipk("1.0.0"))) is ImportManager.ImportResult.Plugin)
        com.kingzcheung.xime.ui.settings.setToolPluginEnabled(app, id, true)
        assertTrue(PluginManager.getPluginInstance(id) != null)

        val result = ImportManager.import(app, Uri.fromFile(xipk("1.1.0")), confirmPluginActivation = true)
            as ImportManager.ImportResult.Plugin
        assertTrue(result.needsActivation)
        assertTrue(result.replaced)
        assertNull(PluginManager.getPluginInstance(id))
        assertFalse(SettingsPreferences.isPluginEnabled(app, id))
        assertEquals("1.1.0", PluginManager.getAllInstallPlugins().single { it.id == id }.version)
    }

    @Test fun failedSharedInstallKeepsPreviousSwitch() = runBlocking {
        assertTrue(ImportManager.import(app, Uri.fromFile(xipk("1.0.0"))) is ImportManager.ImportResult.Plugin)
        SettingsPreferences.setPluginEnabled(app, id, true)
        val result = ImportManager.import(app, Uri.fromFile(xipk("2.0.0", valid = false)), confirmPluginActivation = true)
        assertTrue(result is ImportManager.ImportResult.Failed)
        assertTrue(SettingsPreferences.isPluginEnabled(app, id))
    }

    @Test fun pickingAFileInsideTheAppStillEnablesAsBefore() = runBlocking {
        val result = ImportManager.import(app, Uri.fromFile(xipk("1.0.0"))) as ImportManager.ImportResult.Plugin
        assertFalse(result.needsActivation)
        assertTrue(SettingsPreferences.isPluginEnabled(app, id))
    }

    @Test fun dialogListsPrivacyRelevantAccess() {
        val info = com.kingzcheung.xime.plugin.core.model.PluginInfo(
            id = id, name = "x", iconResId = 0, versionCode = 0, versionName = "1", path = "", description = "",
            declaredHosts = listOf("api.example.com"), allowCustomHosts = true,
            capabilities = com.kingzcheung.xime.plugin.core.model.PluginCapabilities(candidateTransform = true, clipboardRead = true),
        )
        val lines = com.kingzcheung.xime.ui.settings.sharedPluginAccessLines(info)
        assertEquals(listOf("· 读取正在输入的内容", "· 读取剪贴板", "· 联网：api.example.com", "· 可以连接自己填写的网址"), lines)
    }
}
