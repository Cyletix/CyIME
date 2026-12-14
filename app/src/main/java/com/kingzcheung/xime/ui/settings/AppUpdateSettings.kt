package com.kingzcheung.xime.ui.settings

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.twotone.NewReleases
import androidx.compose.material.icons.twotone.SystemUpdate
import androidx.compose.material.icons.twotone.Update
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.R
import com.kingzcheung.xime.update.AppRelease
import com.kingzcheung.xime.update.AppReleaseAsset
import com.kingzcheung.xime.update.AppUpdateCatalog
import com.kingzcheung.xime.update.AppUpdateState
import com.kingzcheung.xime.update.AppUpdater
import com.kingzcheung.xime.update.ReleaseNoteMarkdown
import com.kingzcheung.xime.update.ReleaseNotes

/** 按要下的安装包说是哪种版本：用户可能改下了和现在装的不一样的那种。 */
@Composable
private fun editionName(asset: AppReleaseAsset): String = stringResource(
    if (AppUpdateCatalog.isFullEdition(asset)) R.string.settings_about_update_edition_full
    else R.string.settings_about_update_edition_lite
)

/** 设置首页要提示的新版本：查到了、正在下或已下好但还没装。 */
internal fun pendingUpdate(state: AppUpdateState): AppRelease? = when (state) {
    is AppUpdateState.Available -> state.release
    is AppUpdateState.Downloading -> state.release
    is AppUpdateState.ReadyToInstall -> state.release
    else -> null
}

@Composable
private fun updateSubtitle(state: AppUpdateState): String {
    val current = BuildConfig.VERSION_NAME
    return when (state) {
        AppUpdateState.Idle -> stringResource(R.string.settings_about_update_idle_summary, current)
        AppUpdateState.Checking -> stringResource(R.string.settings_about_update_checking_summary)
        is AppUpdateState.UpToDate -> when (state.latest) {
            null -> stringResource(R.string.settings_about_update_no_stable_summary)
            else -> stringResource(R.string.settings_about_update_up_to_date_summary, current, state.latest)
        }
        is AppUpdateState.Available -> state.release.asset?.let { asset ->
            stringResource(
                R.string.settings_about_update_available_summary,
                state.release.version,
                editionName(asset),
                formatModelMegabytes(asset.sizeBytes),
            )
        } ?: if (AppUpdater.privateBuild) {
            stringResource(R.string.settings_about_update_available_private_summary, state.release.version)
        } else {
            stringResource(R.string.settings_about_update_available_no_pkg_summary, state.release.version)
        }
        is AppUpdateState.Downloading -> {
            val editionSuffix = state.release.asset?.let { " " + editionName(it) }.orEmpty()
            val downloaded = formatModelMegabytes(state.downloaded)
            if (state.total > 0) {
                stringResource(
                    R.string.settings_about_update_downloading_total_summary,
                    state.release.version,
                    editionSuffix,
                    downloaded,
                    formatModelMegabytes(state.total),
                )
            } else {
                stringResource(
                    R.string.settings_about_update_downloading_summary,
                    state.release.version,
                    editionSuffix,
                    downloaded,
                )
            }
        }
        is AppUpdateState.ReadyToInstall -> stringResource(
            R.string.settings_about_update_ready_summary,
            state.release.version,
            state.release.asset?.let { " " + editionName(it) }.orEmpty(),
        )
        is AppUpdateState.Failed -> stringResource(R.string.settings_about_update_failed_summary, state.message)
    }
}

@Composable
private fun updateStatus(state: AppUpdateState): Pair<String, SettingsStatusTone>? = when (state) {
    AppUpdateState.Idle -> null
    AppUpdateState.Checking -> stringResource(R.string.settings_about_update_status_checking) to SettingsStatusTone.NEUTRAL
    is AppUpdateState.UpToDate -> stringResource(R.string.settings_about_update_status_latest) to SettingsStatusTone.OK
    is AppUpdateState.Available -> stringResource(R.string.settings_about_update_status_new) to SettingsStatusTone.OK
    is AppUpdateState.Downloading ->
        (if (state.total > 0) "${(state.downloaded * 100 / state.total).coerceIn(0, 100)}%"
        else stringResource(R.string.settings_about_update_status_downloading)) to SettingsStatusTone.NEUTRAL
    is AppUpdateState.ReadyToInstall -> stringResource(R.string.settings_about_update_status_ready) to SettingsStatusTone.OK
    is AppUpdateState.Failed -> stringResource(R.string.settings_about_update_status_failed) to SettingsStatusTone.WARNING
}

/** 关于页「版本更新」：手动检查更新随时可点；自动检查默认开；更新后提示更新内容默认开（自用版默认关）。 */
@Composable
internal fun AppUpdateSection() {
    if (!AppUpdater.supported) return
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val state by AppUpdater.state.collectAsState()
    var autoCheck by remember { mutableStateOf(AppUpdater.isAutoCheckEnabled(context)) }
    val prompt = rememberAppUpdatePrompt()
    // 点「检查更新」查到新版本时直接弹出更新内容；自动检查查到的不弹，只在首页和这一行提示。
    var checkingByHand by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        when (val current = state) {
            AppUpdateState.Checking -> { checkingByHand = true }
            is AppUpdateState.Available -> {
                if (checkingByHand) prompt.notesFor = current.release
                checkingByHand = false
            }
            else -> { checkingByHand = false }
        }
    }

    SettingsSection(
        titleRes = R.string.settings_about_update_section,
        searchKey = SettingsAnchors.AboutUpdateSection,
    ) {
        val status = updateStatus(state)
        SettingsItem(
            icon = Icons.TwoTone.SystemUpdate,
            title = stringResource(R.string.settings_about_update_check_title),
            subtitle = updateSubtitle(state),
            status = status?.first,
            statusTone = status?.second ?: SettingsStatusTone.NEUTRAL,
            searchKey = SettingsAnchors.AboutCheckUpdate,
            onClick = {
                when (val current = state) {
                    AppUpdateState.Checking -> Unit
                    is AppUpdateState.Available -> { prompt.notesFor = current.release }
                    is AppUpdateState.Downloading -> AppUpdater.cancelDownload()
                    is AppUpdateState.ReadyToInstall -> if (!AppUpdater.install(context, current.file)) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.settings_about_update_install_perm_toast),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    is AppUpdateState.Failed -> current.release?.let { prompt.startDownload(context, uriHandler, it) } ?: AppUpdater.check(context)
                    else -> AppUpdater.check(context)
                }
            },
        )
        // 有新版时也可以改下另一种版本（完整版换轻量版省空间，或反过来）。两种包包名、签名相同，覆盖安装不丢数据。
        (state as? AppUpdateState.Available)?.release?.takeIf { it.asset != null && it.otherEdition != null }?.let { release ->
            val other = release.otherEdition!!
            val toFull = AppUpdateCatalog.isFullEdition(other)
            val otherName = editionName(other)
            val otherNote = stringResource(
                if (toFull) R.string.settings_about_update_edition_full_note
                else R.string.settings_about_update_edition_lite_note
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 56.dp),
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
            SettingsItem(
                icon = Icons.TwoTone.SystemUpdate,
                title = stringResource(R.string.settings_about_update_switch_edition_title, otherName),
                subtitle = stringResource(
                    R.string.settings_about_update_switch_edition_summary,
                    release.version,
                    otherName,
                    formatModelMegabytes(other.sizeBytes),
                    otherNote,
                ),
                searchKey = SettingsAnchors.AboutSwitchEdition,
                onClick = { prompt.startDownload(context, uriHandler, release.switchEdition()) },
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = 56.dp),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )
        SettingsToggleItem(
            icon = Icons.TwoTone.Update,
            titleRes = R.string.settings_about_update_auto_title,
            subtitleRes = R.string.settings_about_update_auto_summary,
            searchKey = SettingsAnchors.AboutAutoUpdate,
            checked = autoCheck,
            onCheckedChange = { enabled ->
                autoCheck = enabled
                AppUpdater.setAutoCheckEnabled(context, enabled)
            },
        )
    }

    AppUpdatePromptDialogs(prompt)
}

/** 更新内容弹窗和移动数据确认，关于页和设置首页共用。 */
@Stable
internal class AppUpdatePrompt {
    /** 正在给用户看更新内容的版本。 */
    var notesFor by mutableStateOf<AppRelease?>(null)
    var meteredFor by mutableStateOf<AppRelease?>(null)

    /** 开始下载：没有适合的安装包（或自用版）去发布页；用移动数据时先问。 */
    fun startDownload(context: android.content.Context, uriHandler: UriHandler, release: AppRelease) {
        if (release.asset == null) uriHandler.openUri(release.pageUrl)
        else if (AppUpdater.isMeteredNetwork(context)) meteredFor = release
        else AppUpdater.download(context, release)
    }
}

@Composable
internal fun rememberAppUpdatePrompt(): AppUpdatePrompt = remember { AppUpdatePrompt() }

@Composable
internal fun AppUpdatePromptDialogs(prompt: AppUpdatePrompt) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    prompt.notesFor?.let { release ->
        AppUpdateNotesDialog(
            release = release,
            onUpdate = {
                prompt.notesFor = null
                AppUpdater.clearSkip(context)
                prompt.startDownload(context, uriHandler, release)
            },
            onLater = { prompt.notesFor = null },
            onSkip = {
                prompt.notesFor = null
                AppUpdater.skip(context, release.version)
            },
        )
    }
    prompt.meteredFor?.let { release ->
        val editionSuffix = release.asset?.let { " " + editionName(it) }.orEmpty()
        AlertDialog(
            onDismissRequest = { prompt.meteredFor = null },
            title = { Text(stringResource(R.string.settings_about_update_metered_dialog_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.settings_about_update_metered_dialog_body,
                        release.version,
                        editionSuffix,
                        formatModelMegabytes(release.asset?.sizeBytes ?: 0L),
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    prompt.meteredFor = null
                    AppUpdater.download(context, release)
                }) { Text(stringResource(R.string.common_action_download)) }
            },
            dismissButton = {
                TextButton(onClick = { prompt.meteredFor = null }) { Text(stringResource(R.string.status_wait_wifi)) }
            }
        )
    }
}

/**
 * 下载前先看这一版（和中间跳过的几版）改了什么，再选「更新」「稍后」「跳过此版本」。
 * 说明取自发布页正文；取不到时给发布页链接。
 */
@Composable
private fun AppUpdateNotesDialog(release: AppRelease, onUpdate: () -> Unit, onLater: () -> Unit, onSkip: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val current = BuildConfig.VERSION_NAME
    val notes = release.notes
    AlertDialog(
        onDismissRequest = onLater,
        title = { Text(stringResource(R.string.settings_about_update_available_title, release.version)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    when {
                        notes.size > 1 -> stringResource(R.string.settings_about_update_notes_multi, current, notes.size - 1)
                        notes.isNotEmpty() -> stringResource(R.string.settings_about_update_notes_single, current)
                        else -> stringResource(R.string.settings_about_update_notes_none, current, release.version)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                release.asset?.let { asset ->
                    Text(
                        stringResource(R.string.settings_about_update_apk_size, formatModelMegabytes(asset.sizeBytes)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (notes.isEmpty()) {
                    Text(
                        stringResource(R.string.settings_about_update_notes_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { uriHandler.openUri(release.pageUrl) },
                    )
                }
                notes.forEachIndexed { index, note ->
                    ReleaseNoteCard(note, current, initiallyExpanded = index == 0)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onUpdate) {
                Text(
                    stringResource(
                        if (release.asset == null) R.string.settings_about_update_open_release_action
                        else R.string.common_action_update
                    )
                )
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onSkip) { Text(stringResource(R.string.settings_about_update_skip_action)) }
                TextButton(onClick = onLater) { Text(stringResource(R.string.settings_about_update_later_action)) }
            }
        },
    )
}

/**
 * 设置首页顶上的新版本提示。查到新版本时点了先看更新内容，在弹窗里选更新；正在下或已下好时点了去关于页。
 */
@Composable
internal fun AppUpdateHomeNotice(state: AppUpdateState, release: AppRelease, onShowNotes: () -> Unit, onOpenAbout: () -> Unit) {
    val summary = remember(release) { release.notes.firstOrNull()?.let { ReleaseNoteMarkdown.summary(it.markdown, maxChars = 40) }.orEmpty() }
    val subtitle = when (state) {
        is AppUpdateState.Downloading ->
            if (state.total > 0) stringResource(R.string.settings_about_update_home_downloading_pct, (state.downloaded * 100 / state.total).coerceIn(0, 100))
            else stringResource(R.string.settings_about_update_home_downloading)
        is AppUpdateState.ReadyToInstall -> stringResource(R.string.settings_about_update_home_ready)
        else -> if (summary.isNotEmpty()) stringResource(R.string.settings_about_update_home_whats_new, summary)
        else stringResource(R.string.settings_about_update_home_current, BuildConfig.VERSION_NAME)
    }
    SettingsSection(
        titleRes = R.string.settings_about_update_section,
        searchKey = SettingsAnchors.HomeUpdateNoticeSection,
    ) {
        SettingsItem(
            icon = Icons.TwoTone.SystemUpdate,
            title = stringResource(R.string.settings_about_update_available_title, release.version),
            subtitle = subtitle,
            status = stringResource(R.string.settings_about_update_status_new),
            statusTone = SettingsStatusTone.OK,
            searchKey = SettingsAnchors.HomeUpdateNotice,
            onClick = if (state is AppUpdateState.Available) onShowNotes else onOpenAbout,
            showArrow = true,
        )
    }
}

/** 更新后设置首页顶上的一次性提示：点了去「更新内容」，点 × 只关掉；两样都记成这一版已看过。 */
@Composable
internal fun ReleaseNotesHomeNotice(onOpen: () -> Unit, onDismiss: () -> Unit) {
    SettingsSection(
        titleRes = R.string.settings_about_release_notes_title,
        searchKey = SettingsAnchors.HomeReleaseNoticeSection,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                SettingsItem(
                    icon = Icons.TwoTone.NewReleases,
                    title = stringResource(R.string.settings_about_release_notes_home_title, BuildConfig.VERSION_NAME),
                    subtitle = stringResource(R.string.settings_about_release_notes_home_summary),
                    onClick = onOpen,
                    searchKey = SettingsAnchors.HomeReleaseNotice,
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.padding(end = 4.dp)) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.settings_about_release_notes_dismiss_content_desc),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
