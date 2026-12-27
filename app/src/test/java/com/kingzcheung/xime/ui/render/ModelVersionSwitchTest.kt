package com.kingzcheung.xime.ui.render

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.model.CandidateModelCatalog
import com.kingzcheung.xime.model.ModelAutoUpdater
import com.kingzcheung.xime.model.ModelDownloadState
import com.kingzcheung.xime.ui.settings.ModelTrailingButton
import com.kingzcheung.xime.ui.settings.ModelVersionDownloadButton
import com.kingzcheung.xime.ui.theme.XimeTheme
import com.kingzcheung.xime.viewmodel.ModelItemState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w360dp-h680dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ModelVersionSwitchTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val ngramModel = CandidateModelCatalog.models.first { it.id == CandidateModelCatalog.NGRAM }
    // 同一代里的两种：不带、带停一下再问的第二个模型（默认）。
    private val plain = ngramModel.downloadableVersions.first { it.version == "v11b-r6pro" }
    private val newest = ngramModel.downloadableVersions.first { it.version == "v11b-r6pro-s2" }

    @After fun cleanUp() {
        app.getSharedPreferences("model_auto_update", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun marketCardShowsSwitchWhenSelectingTheOtherOne() {
        var clicked = false
        val item = ModelItemState(
            model = ngramModel,
            isDownloaded = true,
            installedVersion = plain.version,
        )
        rule.setContent {
            XimeTheme {
                ModelTrailingButton(
                    item = item,
                    selectedVersion = newest.version,
                    onDownload = { clicked = true },
                )
            }
        }
        rule.onNodeWithText("切换").assertIsDisplayed().performClick()
        assertTrue(clicked)
        rule.onNodeWithText(plain.version).assertIsDisplayed()
    }

    @Test fun marketCardShowsInstalledWhenSelectedVersionMatchesInstalled() {
        val plainItem = ModelItemState(
            model = ngramModel,
            isDownloaded = true,
            installedVersion = plain.version,
        )
        rule.setContent {
            XimeTheme {
                ModelTrailingButton(
                    item = plainItem,
                    selectedVersion = plain.version,
                    onDownload = {},
                )
            }
        }
        rule.onNodeWithText("已安装").assertIsDisplayed()
    }

    @Test fun marketCardShowsInstalledForThePinnedOne() {
        val newestItem = ModelItemState(
            model = ngramModel,
            isDownloaded = true,
            installedVersion = newest.version,
            isPinned = true,
        )
        rule.setContent {
            XimeTheme {
                ModelTrailingButton(
                    item = newestItem,
                    selectedVersion = newest.version,
                    onDownload = {},
                )
            }
        }
        rule.onNodeWithText("已安装").assertIsDisplayed()
    }

    @Test fun marketCardShowsUpdateForPinnedLegacyWhenDefaultSelected() {
        val legacy = ngramModel.versions.first { it.version == "v3-ls-tri-jue1105-c3" }
        val legacyItem = ModelItemState(
            model = ngramModel,
            isDownloaded = true,
            installedVersion = legacy.version,
            isPinned = true,
        )
        var clicked = false
        rule.setContent {
            XimeTheme {
                ModelTrailingButton(
                    item = legacyItem,
                    selectedVersion = newest.version,
                    onDownload = { clicked = true },
                )
            }
        }
        rule.onNodeWithText("更新").assertIsDisplayed().performClick()
        assertTrue(clicked)
    }

    @Test fun marketCardShowsUpdateForUnpinnedOlderVersion() {
        val legacy = ngramModel.versions.first { it.version == "v3-ls-tri-jue1105-c3" }
        val legacyItem = ModelItemState(
            model = ngramModel,
            isDownloaded = true,
            installedVersion = legacy.version,
            isPinned = false,
        )
        var clicked = false
        rule.setContent {
            XimeTheme {
                ModelTrailingButton(
                    item = legacyItem,
                    selectedVersion = legacy.version,
                    onDownload = { clicked = true },
                )
            }
        }
        rule.onNodeWithText("更新").assertIsDisplayed().performClick()
        assertTrue(clicked)
    }

    @Test fun detailButtonShowsInstalledForTheDefaultAndSwitchForTheOther() {
        var switchedToPlain = false
        val item = ModelItemState(
            model = ngramModel,
            isDownloaded = true,
            installedVersion = newest.version,
            downloadState = ModelDownloadState.Idle,
        )
        rule.setContent {
            XimeTheme {
                androidx.compose.foundation.layout.Column {
                    ModelVersionDownloadButton(item = item, version = plain, onDownload = { switchedToPlain = true })
                    ModelVersionDownloadButton(item = item, version = newest, onDownload = {})
                }
            }
        }
        rule.onNodeWithText("已安装").assertIsDisplayed()
        rule.onNodeWithText("切换").assertIsDisplayed().performClick()
        assertTrue(switchedToPlain)
    }

    @Test fun detailButtonShowsInstalledForTheOtherAndSwitchForTheDefault() {
        var switchedToNewest = false
        val item = ModelItemState(
            model = ngramModel,
            isDownloaded = true,
            installedVersion = plain.version,
            downloadState = ModelDownloadState.Idle,
        )
        rule.setContent {
            XimeTheme {
                androidx.compose.foundation.layout.Column {
                    ModelVersionDownloadButton(item = item, version = plain, onDownload = {})
                    ModelVersionDownloadButton(item = item, version = newest, onDownload = { switchedToNewest = true })
                }
            }
        }
        rule.onNodeWithText("已安装").assertIsDisplayed()
        rule.onNodeWithText("切换").assertIsDisplayed().performClick()
        assertTrue(switchedToNewest)
    }

    @Test fun detailButtonShowsDownloadWhenNotInstalled() {
        val item = ModelItemState(
            model = ngramModel,
            isDownloaded = false,
            installedVersion = null,
            downloadState = ModelDownloadState.Idle,
        )
        rule.setContent {
            XimeTheme {
                ModelVersionDownloadButton(item = item, version = newest, onDownload = {})
            }
        }
        rule.onNodeWithText("下载").assertIsDisplayed()
    }

    @Test fun installingR5PinsVersionSoAutoUpdaterDoesNotRevertToR6() {
        ModelAutoUpdater.onUserInstalled(app, ngramModel, plain)
        val pinned = ModelAutoUpdater.pinnedVersion(app, ngramModel.id)
        assertEquals(plain.version, pinned)
        assertNull(ModelAutoUpdater.pendingUpdate(ngramModel, plain, pinned))

        ModelAutoUpdater.onUserInstalled(app, ngramModel, newest)
        assertNull(ModelAutoUpdater.pinnedVersion(app, ngramModel.id))
    }
}
