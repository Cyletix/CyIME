package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.WordLookup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 已删除（永久屏蔽）的字词列表：包含查词页「删除」写入的全部键盘隐藏列表（cyime-hidden）与旧版九键屏蔽列表（t9-suppressed）。
 * 支持搜索与一键放回恢复。
 */
@Composable
internal fun T9SuppressionPanel() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    // word -> true 为仅九键屏蔽列表，false 为全部键盘隐藏列表
    var words by remember { mutableStateOf<List<Pair<String, Boolean>>>(emptyList()) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val readFailed = stringResource(R.string.settings_smart_dict_deleted_error)
    val restoreFailed = stringResource(R.string.settings_smart_dict_restore_failed)
    LaunchedEffect(context) {
        try {
            words = withContext(Dispatchers.IO) { WordLookup.deletedEntries(context) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = readFailed
        } finally { busy = false }
    }
    val needle = searchQuery.trim()
    val filtered = remember(words, needle) {
        if (needle.isEmpty()) words else words.filter { (word, _) -> word.contains(needle, ignoreCase = true) }
    }
    val listState = rememberLazyListState()
    val t9Label = stringResource(R.string.settings_smart_dict_keyboard_t9)
    val allKeyboardsLabel = stringResource(R.string.settings_smart_dict_keyboard_all)
    LazyColumn(state = listState, modifier = Modifier.settingsGutterScroll(listState).fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        if (words.isNotEmpty()) {
            item {
                DictionarySearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = stringResource(R.string.settings_smart_dict_deleted_search_hint),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    shape = RoundedCornerShape(28.dp),
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = if (searchQuery.isEmpty()) null else {
                        {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.common_content_desc_clear_search))
                            }
                        }
                    },
                )
            }
        }
        error?.let { item { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 16.dp)) } }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 16.dp)) }
        if (!busy && words.isEmpty() && error == null) item {
            DictionaryEmptyLine(stringResource(R.string.settings_smart_dict_deleted_empty))
        } else if (!busy && filtered.isEmpty() && error == null) item {
            DictionaryEmptyLine(stringResource(R.string.settings_smart_dict_no_results))
        }
        itemsIndexed(filtered, key = { _, (word, t9) -> (if (t9) "t9:" else "all:") + word }) { row, (word, t9) ->
            SettingsGroupRow(row, filtered.size) { SettingsListRow(word, if (t9) t9Label else allKeyboardsLabel) {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val restored = withContext(Dispatchers.IO) { WordLookup.restore(context, word) }
                            if (restored) { words = words.filterNot { it.first == word }; error = null }
                            else error = restoreFailed
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            error = restoreFailed
                        } finally { busy = false }
                    }
                }) { Text(stringResource(R.string.settings_smart_dict_put_back_action)) }
            } }
        }
    }
}
