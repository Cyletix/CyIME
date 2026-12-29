package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 设置里点指路跳到别的页（#1343）：停在要找的那一项上；原来那一页不动，返回时还在点的地方。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h760dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsJumpScrollTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private lateinit var from: LazyListState
    private lateinit var to: LazyListState
    private lateinit var nav: NavHostController

    private fun jumpTo(key: String, leavesPage: Boolean = false) =
        SettingsSearchFocus.open(SettingsSearchEntry(key, "测试", "to", anchor = key), leavesPage)

    @Composable
    private fun Page(state: LazyListState, target: Int, name: String, itemHeight: Int = 90) =
        LazyColumn(Modifier.fillMaxSize(), state = state) {
            items(60) { index ->
                Box(Modifier.fillMaxWidth().height(itemHeight.dp).then(
                    if (index == target) Modifier.settingsSearchAnchor(name) else Modifier))
            }
        }

    @Test fun thePageLeftBehindKeepsItsPlace() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MaterialTheme {
                nav = rememberNavController()
                NavHost(nav, "from") {
                    composable("from") { from = rememberSettingsSearchListState(); Page(from, 50, "本页的一项") }
                    composable("to") { to = rememberSettingsSearchListState(); Page(to, 40, "别页的一项") }
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        rule.runOnIdle { from.dispatchRawDelta(500f) }
        rule.mainClock.advanceTimeBy(500)
        val before = rule.runOnIdle { from.firstVisibleItemIndex to from.firstVisibleItemScrollOffset }
        assertTrue("先往下翻了一截", before.first > 0)

        rule.runOnIdle { jumpTo("别页的一项", leavesPage = true); nav.navigate("to") }
        rule.mainClock.advanceTimeBy(3_000)
        rule.waitForIdle()
        rule.onNodeWithTag("settings-search-anchor:别页的一项").assertIsDisplayed()
        assertNull(SettingsSearchFocus.request)

        rule.runOnIdle { nav.popBackStack() }
        rule.mainClock.advanceTimeBy(3_000)
        rule.waitForIdle()
        assertEquals("返回后还在点的地方", before, rule.runOnIdle { from.firstVisibleItemIndex to from.firstVisibleItemScrollOffset })
    }

    @Test fun aJumpWithinThePageStillScrolls() {
        rule.mainClock.autoAdvance = false
        rule.setContent { MaterialTheme { from = rememberSettingsSearchListState(); Page(from, 50, "本页的一项") } }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        rule.runOnIdle { jumpTo("本页的一项") }
        rule.mainClock.advanceTimeBy(3_000)
        rule.waitForIdle()
        rule.onNodeWithTag("settings-search-anchor:本页的一项").assertIsDisplayed()
        assertNull(SettingsSearchFocus.request)
    }

    /** 每翻一屏的八成；要找的那一项在哪个位置，都不能停在它上面。 */
    @Test fun stopsOnTheItemWhereverItIs() {
        rule.mainClock.autoAdvance = false
        val target = mutableIntStateOf(-1)
        rule.setContent {
            MaterialTheme {
                val index = target.intValue
                if (index >= 0) key(index) { to = rememberSettingsSearchListState(); Page(to, index, "第几项", itemHeight = 210) }
            }
        }
        for (index in 1..24) {
            rule.runOnIdle { jumpTo("第几项"); target.intValue = index }
            rule.mainClock.advanceTimeBy(3_000)
            rule.waitForIdle()
            rule.onNodeWithTag("settings-search-anchor:第几项").assertIsDisplayed()
            val item = rule.runOnIdle { to.layoutInfo.visibleItemsInfo.first { it.index == index } }
            val end = rule.runOnIdle { to.layoutInfo.viewportEndOffset }
            assertTrue("第 $index 项整个看得见：${item.offset}..${item.offset + item.size} / $end", item.offset >= 0 && item.offset + item.size <= end)
            assertNull(SettingsSearchFocus.request)
        }
    }
}
