package com.kingzcheung.xime.rime

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 部署失败的原因存进 SharedPreferences 再读出来要还是同一个（换语言后按资源重新拼）。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class DeployFailureTest {
    @Test
    fun `typed failure survives json`() {
        val failure = DeployFailure(
            headline = DeployFailure.Headline.SCHEMAS_PARTIAL,
            schemas = listOf(
                BrokenSchema("wanxiang", "万象", SchemaDeployProblem.MissingArtifact("rime_ice.prism.bin")),
                BrokenSchema("t9_pinyin", "九键", SchemaDeployProblem.NotInSchemaList),
                BrokenSchema("numbers", "数字", SchemaDeployProblem.SchemaFileMissing),
                BrokenSchema("rime_ice", "拼音", SchemaDeployProblem.NoTranslator),
                BrokenSchema("double_pinyin", "双拼", SchemaDeployProblem.NoDictionary),
                BrokenSchema("sogou", "搜狗双拼", SchemaDeployProblem.NotCompiled),
            ),
            advice = DeployFailure.Advice.DISABLE,
            freeMb = 88,
            detail = "detail",
        )
        assertEquals(failure, DeployFailure.parse(failure.toJson()))
        assertEquals(DeployFailure(DeployFailure.Headline.NO_ENABLED_SCHEMA),
            DeployFailure.parse(DeployFailure(DeployFailure.Headline.NO_ENABLED_SCHEMA).toJson()))
    }

    @Test
    fun `empty and foreign text is no failure`() {
        assertNull(DeployFailure.parse(""))
        assertNull(DeployFailure.parse("部署失败：没有启用的输入方案"))
        assertNull(DeployFailure.parse("""{"headline":"NOPE"}"""))
    }
}
