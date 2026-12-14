package com.kingzcheung.xime.ui.render

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.R
import com.kingzcheung.xime.clipboard.ClipboardImportResult
import com.kingzcheung.xime.clipboard.ClipboardTestReset
import com.kingzcheung.xime.clipboard.sync.LanSyncHint
import com.kingzcheung.xime.clipboard.sync.SyncStatus
import com.kingzcheung.xime.plugin.core.runtime.PluginManager
import com.kingzcheung.xime.ui.settings.ClipboardGroupSettingsContent
import com.kingzcheung.xime.ui.settings.ClipboardPanelSettingsContent
import com.kingzcheung.xime.ui.settings.MarketHubContent
import com.kingzcheung.xime.ui.settings.PluginsSettingsContent
import com.kingzcheung.xime.ui.settings.WebDavSettingsContent
import com.kingzcheung.xime.ui.settings.BackupSettingsContent
import com.kingzcheung.xime.ui.settings.PerformanceSettingsContent
import com.kingzcheung.xime.ui.settings.clipboardImportMessage
import com.kingzcheung.xime.ui.settings.SyncStatusText
import com.kingzcheung.xime.ui.settings.WindowsDevicesPanelContent
import com.kingzcheung.xime.ui.theme.XimeTheme
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Batch 7A1：剪贴板设置页的英文冒烟。顶栏、四组标题、外观/保存/粘贴/隐私的每一行和面板预览都来自资源，
 * 预览里的示例内容（地址、会议、验证码）是用户数据，照原样显示中文。
 * Batch 7A2 加分组页和同步页的资源断言；同步页的设备/网盘状态来自数据层，只查资源本身。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w420dp-h2600dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Batch7LocaleSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    // 剪贴板单例带着上一个测试的旧库连接进来（Illegal connection pointer）：每个测试开始前清一次。
    // 不在 @After 里关库：那时上一个页面的 composition 还没销毁，它再用一次连接就会撞上「Connection pool is closed」。
    @Before fun dropStaleClipboard() = ClipboardTestReset.reset()

    companion object {
        @JvmStatic
        @AfterClass fun closeClipboardDatabase() = ClipboardTestReset.reset()
    }

    @Test fun clipboardPageShowsEnglishResources() {
        rule.setContent {
            XimeTheme {
                ClipboardPanelSettingsContent(onBack = {}, onNavigateToGroups = {})
            }
        }
        rule.onNodeWithText("Clipboard").assertIsDisplayed()
        rule.onNodeWithContentDescription("Clipboard preview").assertIsDisplayed()
        rule.onNodeWithText("Appearance").assertIsDisplayed()
        rule.onNodeWithText("Layout").assertIsDisplayed()
        rule.onNodeWithText("Text size").assertIsDisplayed()
        rule.onNodeWithText("Recent images").assertIsDisplayed()
        rule.onNodeWithText("Clipboard groups").assertIsDisplayed()
        rule.onNodeWithText("Paste").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Keep suggestions on Backspace").assertIsDisplayed()
        rule.onNodeWithText("Show the latest copy in the candidate bar").assertIsDisplayed()
        rule.onNodeWithText("Save").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Item limit").assertIsDisplayed()
        rule.onNodeWithText("Keep for").assertIsDisplayed()
        rule.onNodeWithText("Image storage limit").assertIsDisplayed()
        rule.onNodeWithText("Privacy").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Auto-copy codes from new SMS").assertIsDisplayed()
        rule.onNodeWithText("Record passwords and other sensitive content").assertIsDisplayed()
        rule.onNodeWithText("Sync & backup").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Clipboard sync").assertIsDisplayed()
        rule.onNodeWithTag("clipboard-usage").performScrollTo().assertIsDisplayed()
        // 迁移后这一页不再经过 en.tsv，中文界面文案一个都不留。
        rule.onNodeWithText("外观").assertDoesNotExist()
        rule.onNodeWithText("数量上限").assertDoesNotExist()
        rule.onNodeWithText("退格不删建议条").assertDoesNotExist()
        rule.onNodeWithText("同步与备份").assertDoesNotExist()
    }

    /** 保存上限的档位、删除确认、用量行和验证码状态行都是资源；计数走复数。 */
    @Test fun clipboardStringsAreEnglish() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("Unlimited", res.getString(R.string.settings_clipboard_count_unlimited))
        assertEquals("Never", res.getString(R.string.settings_clipboard_days_never))
        assertEquals("1 day", res.getQuantityString(R.plurals.settings_clipboard_days_label, 1, 1))
        assertEquals("30 days", res.getQuantityString(R.plurals.settings_clipboard_days_label, 30, 30))
        assertEquals("2 unfixed text items saved",
            res.getQuantityString(R.plurals.settings_clipboard_usage_text, 2, 2))
        assertEquals("1 unfixed text item saved",
            res.getQuantityString(R.plurals.settings_clipboard_usage_text, 1, 1))
        assertEquals("2 unfixed text items saved; images use 200 MB", res.getString(
            R.string.settings_clipboard_usage_images,
            res.getQuantityString(R.plurals.settings_clipboard_usage_text, 2, 2), "200 MB"))
        assertEquals("Delete 3 items?", res.getQuantityString(R.plurals.settings_clipboard_delete_title, 3, 3))
        assertEquals("With these settings, the oldest 3 items will be deleted; fixed and grouped items stay.",
            res.getQuantityString(R.plurals.settings_clipboard_delete_body, 3, 3))
        assertEquals("1 group", res.getQuantityString(R.plurals.settings_clipboard_groups_count, 1, 1))
        assertEquals("4 lines", res.getQuantityString(R.plurals.settings_clipboard_preview_lines_option, 4, 4))
        assertEquals("Last SMS received: 12-14 10:20, code recognized",
            res.getString(R.string.settings_clipboard_sms_receive_recognized, "12-14 10:20"))
        assertEquals("Last code failed (12-14 10:20): couldn't reach the other device",
            res.getString(R.string.settings_clipboard_sms_send_failed_fallback, "12-14 10:20"))
        val all = listOf(
            R.string.settings_clipboard_look_section,
            R.string.settings_clipboard_paste_section,
            R.string.settings_clipboard_history_section,
            R.string.settings_clipboard_privacy_section,
            R.string.settings_clipboard_sync_section,
            R.string.settings_clipboard_layout_summary_list,
            R.string.settings_clipboard_layout_summary_grid,
            R.string.settings_clipboard_preview_lines_summary_auto,
            R.string.settings_clipboard_text_size_summary,
            R.string.settings_clipboard_recent_images_summary_off,
            R.string.settings_clipboard_recent_images_summary_screenshots,
            R.string.settings_clipboard_recent_images_summary_photos,
            R.string.settings_clipboard_preview_content_desc,
            R.string.settings_clipboard_preview_screenshot,
            R.string.settings_clipboard_preview_photo,
            R.string.settings_clipboard_max_count_summary,
            R.string.settings_clipboard_keep_days_summary,
            R.string.settings_clipboard_image_cache_summary,
            R.string.settings_clipboard_keep_bar_summary,
            R.string.settings_clipboard_show_in_bar_summary,
            R.string.settings_clipboard_close_after_paste_summary,
            R.string.settings_clipboard_paste_to_top_summary,
            R.string.settings_clipboard_sms_code_summary,
            R.string.settings_clipboard_sms_not_received,
            R.string.settings_clipboard_sms_blocked_hint,
            R.string.settings_clipboard_sms_permission_denied,
            R.string.settings_clipboard_sms_send_summary,
            R.string.settings_clipboard_sms_send_lock_sms,
            R.string.settings_clipboard_sms_send_lock_sync,
            R.string.settings_clipboard_sms_send_none,
            R.string.settings_clipboard_sms_send_delivered,
            R.string.settings_clipboard_sensitive_summary,
            R.string.settings_clipboard_sensitive_dialog_title,
            R.string.settings_clipboard_sensitive_dialog_body,
            R.string.settings_clipboard_sync_summary,
        ).map { res.getString(it) }
        assertFalse(all.joinToString("\n"), all.any { text -> text.any { it in '\u4e00'..'\u9fff' } })
    }

    /** 分组页：顶栏、分组标题、自带分类、新建分组和说明都是资源，用户分组名照旧。 */
    @Test fun clipboardGroupPageShowsEnglishResources() {
        rule.setContent {
            XimeTheme {
                ClipboardGroupSettingsContent(onBack = {})
            }
        }
        rule.onNodeWithText("Clipboard groups").assertIsDisplayed()
        rule.onNodeWithText("Groups").assertIsDisplayed()
        rule.onNodeWithText("Text").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("All text items").assertIsDisplayed()
        rule.onNodeWithText("New group").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Like phrases, work or family").assertIsDisplayed()
        rule.onNodeWithText("分组").assertDoesNotExist()
        rule.onNodeWithText("新建分组").assertDoesNotExist()
        rule.onNodeWithText("所有文字记录").assertDoesNotExist()
    }

    /** 同步页和导出导入的资源（这几行要装插件和网盘账号才画得出来，直接查字符串）。 */
    @Test fun clipboardSyncAndTransferStringsAreEnglish() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("Clipboard sync", res.getString(R.string.settings_clipboard_sync_title))
        assertEquals("10 s", res.getQuantityString(R.plurals.settings_clipboard_sync_pull_option, 10, 10))
        assertEquals("3 devices remembered; sync on this phone is paused and can be turned on below.",
            res.getQuantityString(R.plurals.settings_clipboard_sync_devices_hint_paused, 3, 3))
        assertEquals("2 devices remembered; connects to whichever is reachable on this network.",
            res.getQuantityString(R.plurals.settings_clipboard_sync_devices_hint_many, 2, 2))
        assertEquals("home-pc remembered; reconnects when the device is available.",
            res.getString(R.string.settings_clipboard_sync_devices_hint_saved, "home-pc"))
        assertEquals("home-pc · connection code",
            res.getString(R.string.settings_clipboard_sync_devices_code_title, "home-pc"))
        assertEquals("Valid for 120 seconds, single use",
            res.getQuantityString(R.plurals.settings_clipboard_sync_host_code_validity, 120, 120))
        assertEquals("Scan to connect home-pc",
            res.getString(R.string.settings_clipboard_sync_host_dialog_title, "home-pc"))
        assertEquals("Can't reach the cloud drive (HTTP 503). Try again shortly.",
            res.getString(R.string.settings_clipboard_sync_relay_error_http, 503))
        assertEquals("2 items", res.getQuantityString(R.plurals.settings_clipboard_group_count, 2, 2))
        assertEquals("1 item", res.getQuantityString(R.plurals.settings_clipboard_group_count, 1, 1))
        assertEquals("Delete group “工作”?", res.getString(R.string.settings_clipboard_group_delete_title, "工作"))
        assertEquals("Its 3 items are kept and stay in All.",
            res.getQuantityString(R.plurals.settings_clipboard_group_delete_body, 3, 3))
        assertEquals("Group names can be at most 10 characters",
            res.getQuantityString(R.plurals.settings_clipboard_group_name_too_long, 10, 10))
        assertEquals("A group named “工作” already exists",
            res.getString(R.string.settings_clipboard_group_name_duplicate, "工作"))
        assertEquals("Exported 3 items", res.getQuantityString(R.plurals.settings_clipboard_export_done, 3, 3))
        assertEquals("Imported 5 items, 1 fixed, 2 already here",
            res.getQuantityString(R.plurals.settings_clipboard_import_added, 5, 5) +
                res.getQuantityString(R.plurals.settings_clipboard_import_added_pinned, 1, 1) +
                res.getQuantityString(R.plurals.settings_clipboard_import_existing, 2, 2))
        val all = listOf(
            R.string.settings_clipboard_sync_advanced_show,
            R.string.settings_clipboard_sync_advanced_hint,
            R.string.settings_clipboard_sync_services_preparing,
            R.string.settings_clipboard_sync_enable_failed,
            R.string.settings_clipboard_sync_webdav_summary,
            R.string.settings_clipboard_sync_enable_summary,
            R.string.settings_clipboard_sync_select_first,
            R.string.settings_clipboard_sync_pull_summary,
            R.string.settings_clipboard_sync_keep_pulling_summary,
            R.string.settings_clipboard_sync_devices_hint_auto,
            R.string.settings_clipboard_sync_devices_state_active_offline,
            R.string.settings_clipboard_sync_devices_scan_hint,
            R.string.settings_clipboard_sync_host_hint,
            R.string.settings_clipboard_sync_relay_summary,
            R.string.settings_clipboard_sync_relay_code_hint,
            R.string.settings_clipboard_sync_relay_error,
            R.string.settings_clipboard_sync_scan_hint,
            R.string.settings_clipboard_sync_scan_not_pairing,
            R.string.settings_clipboard_sync_scan_no_qr_in_image,
            R.string.settings_clipboard_sync_scan_camera_failed,
            R.string.settings_clipboard_group_note,
            R.string.settings_clipboard_group_name_invalid,
            R.string.settings_clipboard_group_category_image,
            R.string.settings_clipboard_export_summary,
            R.string.settings_clipboard_export_failed,
            R.string.settings_clipboard_import_summary,
            R.string.settings_clipboard_import_failed,
            R.string.settings_clipboard_import_empty,
        ).map { res.getString(it) }
        assertFalse(all.joinToString("\n"), all.any { text -> text.any { it in '\u4e00'..'\u9fff' } })
    }

    /** Batch 7F2：同步状态行和失败提示按 Kind 取英文资源；设备名、状态码只做参数。 */
    @Test fun clipboardSyncStatusStringsAreEnglish() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Looking for nearby computers", SyncStatusText.status(context,
            SyncStatus(SyncStatus.Kind.SEARCHING)))
        assertEquals("Connected to home-pc · Computer allows two-way sync", SyncStatusText.status(context,
            SyncStatus(SyncStatus.Kind.CONNECTED, "home-pc")))
        assertEquals("home-pc isn't on this network; switched to office-pc", SyncStatusText.status(context,
            SyncStatus(SyncStatus.Kind.SWITCHED, "home-pc", "office-pc")))
        assertEquals("3 devices paired; reconnect automatically on the same network", SyncStatusText.status(context,
            SyncStatus(SyncStatus.Kind.PAIRED_MANY, "3")))
        assertEquals("Cloud drive sync failed (HTTP 503)", SyncStatusText.status(context,
            SyncStatus(SyncStatus.Kind.RELAY_ERROR_HTTP, "503")))
        assertTrue(SyncStatusText.hint(context, LanSyncHint.NETWORK_BLOCKED).contains("isolates"))
        assertTrue(SyncStatusText.hint(context, LanSyncHint.CERT_CHANGED).contains("certificate"))

        val all = SyncStatus.Kind.entries.map { kind ->
            SyncStatusText.status(context, SyncStatus(kind, "home-pc", "office-pc"))
        } + LanSyncHint.entries.map { SyncStatusText.hint(context, it) }
        assertFalse(all.joinToString("\n"), all.any { text -> text.any { it in '\u4e00'..'\u9fff' } })
        assertEquals("", SyncStatusText.status(context, SyncStatus(SyncStatus.Kind.IDLE)))
    }

    /** Batch 7F2：设备面板把数据层的 Kind 画成英文状态行和失败提示。 */
    @Test fun windowsDevicesPanelShowsEnglishStatus() {
        rule.setContent {
            XimeTheme {
                WindowsDevicesPanelContent(
                    status = SyncStatus(SyncStatus.Kind.SEARCHING_HINT),
                    paired = null, devices = emptyList(), enabled = true, confirmation = null, error = null,
                    onScan = {}, onRetry = {}, onConnect = {}, onForget = {}, onEnabled = {},
                    onConfirm = {}, failureHint = LanSyncHint.NETWORK_BLOCKED,
                )
            }
        }
        rule.onNodeWithText("Looking for nearby computers · Turn on phone link in CyIME for Windows and join the same Wi-Fi")
            .assertIsDisplayed()
        rule.onNodeWithText("Possible causes: 1) campus, lab or public Wi-Fi isolates devices; 2) the computer is set to a " +
            "“Public” network and blocked by Windows Firewall; 3) the computer is asleep or off. If a direct connection " +
            "doesn't work, turn on “Sync through a cloud drive” below.", substring = true).assertIsDisplayed()
        rule.onNodeWithText("正在寻找附近电脑").assertDoesNotExist()
    }

    /** 导入结果那一行按复数拼：到手几条、其中固定、已有、放不下、按上限清掉。 */
    @Test fun clipboardImportSummaryComesFromResources() {
        var text = ""
        rule.setContent {
            text = clipboardImportMessage(ClipboardImportResult(5, 1, 2, 0, trimmed = 3))
        }
        assertEquals("Imported 5 items, 1 fixed, 2 already here, 3 older items removed by the limits", text)
    }

    /** Batch 7B：备份页的顶栏、五组标题、每一行和两个按钮都来自资源。 */
    @Test fun backupPageShowsEnglishResources() {
        rule.setContent { XimeTheme { BackupSettingsContent(onBack = {}) } }
        rule.onNodeWithText("Backup and restore").assertIsDisplayed()
        rule.onNodeWithText("Backup contents").assertIsDisplayed()
        rule.onNodeWithText("Include dictionaries and learning data").assertIsDisplayed()
        rule.onNodeWithText("Include clipboard history").assertIsDisplayed()
        rule.onNodeWithText("Phone backup (ZIP)").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Export backup").assertIsDisplayed()
        rule.onNodeWithText("Restore from backup").assertIsDisplayed()
        rule.onNodeWithText("Custom key backup").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Export keys").assertIsDisplayed()
        rule.onNodeWithText("Import keys").assertIsDisplayed()
        rule.onNodeWithText("Manage symbol presets").assertIsDisplayed()
        rule.onNodeWithText("Cross-device backup (JSON)").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Export JSON").assertIsDisplayed()
        rule.onNodeWithText("Import JSON").assertIsDisplayed()
        rule.onNodeWithText("Cloud").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("WebDAV cloud backup").assertIsDisplayed()
        rule.onNodeWithText("Not set up").assertIsDisplayed()
        rule.onNodeWithText("备份与恢复").assertDoesNotExist()
        rule.onNodeWithText("自定义按键备份").assertDoesNotExist()
        rule.onNodeWithText("管理符号预设").assertDoesNotExist()
    }

    /** WebDAV 页：顶栏、两组标题、输入框标签和云端备份按钮都是资源（不联网，按钮置灰）。 */
    @Test fun webDavPageShowsEnglishResources() {
        rule.setContent { XimeTheme { WebDavSettingsContent(onBack = {}) } }
        rule.onNodeWithText("WebDAV sync & backup").assertIsDisplayed()
        rule.onNodeWithText("Server").assertIsDisplayed()
        rule.onNodeWithText("Server address").assertIsDisplayed()
        rule.onNodeWithText("Account").assertIsDisplayed()
        rule.onNodeWithText("App password").assertIsDisplayed()
        rule.onNodeWithText("Folder on the drive").assertIsDisplayed()
        rule.onNodeWithText("Save and test").assertIsDisplayed()
        rule.onNodeWithText("Cloud backup").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Upload ZIP").assertIsDisplayed()
        rule.onNodeWithText("Restore from cloud").assertIsDisplayed()
        rule.onNodeWithText("Upload cross-device backup (JSON)").assertIsDisplayed()
        rule.onNodeWithText("WebDAV 同步与备份").assertDoesNotExist()
        rule.onNodeWithText("保存并测试").assertDoesNotExist()
        rule.onNodeWithText("上传 ZIP").assertDoesNotExist()
    }

    /** 备份与 WebDAV 的对话框、提示和失败原因都是资源，计数走复数。 */
    @Test fun backupAndWebDavStringsAreEnglish() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("Backup exported", res.getString(R.string.settings_backup_export_done))
        assertEquals("Backup exported with personal dictionaries and learning data",
            res.getString(R.string.settings_backup_export_done_personal))
        assertEquals("1 backup in the cloud",
            res.getQuantityString(R.plurals.settings_backup_webdav_count, 1, 1))
        assertEquals("3 backups in the cloud",
            res.getQuantityString(R.plurals.settings_backup_webdav_count, 3, 3))
        assertEquals("2 incompatible phrases skipped",
            res.getQuantityString(R.plurals.settings_backup_skipped_phrases, 2, 2).trim(',', ' '))
        assertEquals("1 unsupported or disabled item will be skipped.",
            res.getQuantityString(R.plurals.settings_backup_merge_skipped, 1, 1))
        assertEquals("1 dictionary added; apply it in Dictionary management",
            res.getQuantityString(R.plurals.settings_backup_merge_added, 1, 1).trim(',', ' '))
        assertEquals("3 pinyin dictionaries, 5 phrases and 2 Rime selection databases.",
            res.getString(R.string.settings_backup_merge_counts, 3, 5, 2))
        assertEquals("View, save and load symbol presets in “Customize keys”",
            res.getString(R.string.settings_backup_manage_presets_detail, "Customize keys"))
        assertEquals("Uploaded “CyIME-Android-1.json”",
            res.getString(R.string.settings_backup_webdav_uploaded, "CyIME-Android-1.json"))
        assertEquals("Settings and dictionaries in “a.zip” replace the current ones; clipboard items are merged.",
            res.getString(R.string.settings_backup_webdav_restore_dialog_body, "a.zip"))
        assertEquals("Cannot reach the cloud drive (HTTP 507). Try again shortly.",
            res.getString(R.string.settings_backup_webdav_error_http, 507))
        val all = listOf(
            R.string.settings_backup_contents_section,
            R.string.settings_backup_zip_section,
            R.string.settings_backup_keys_section,
            R.string.settings_backup_portable_section,
            R.string.settings_backup_include_personal_summary,
            R.string.settings_backup_include_clipboard_summary,
            R.string.settings_backup_zip_note,
            R.string.settings_backup_zip_note_local,
            R.string.settings_backup_export_failed,
            R.string.settings_backup_restore_done,
            R.string.settings_backup_restore_failed,
            R.string.settings_backup_import_invalid,
            R.string.settings_backup_restore_zip,
            R.string.settings_backup_restore_dialog_body,
            R.string.settings_backup_restore_dialog_confirm,
            R.string.settings_backup_keys_note,
            R.string.settings_backup_keys_export_done,
            R.string.settings_backup_restore_keys_dialog_title,
            R.string.settings_backup_restore_keys_dialog_body,
            R.string.settings_backup_restore_keys_done,
            R.string.settings_backup_keys_recognized,
            R.string.settings_backup_keys_recognized_failed,
            R.string.settings_backup_key_error_empty,
            R.string.settings_backup_key_error_too_large,
            R.string.settings_backup_key_error_format,
            R.string.settings_backup_key_error_version,
            R.string.settings_backup_key_error_layout,
            R.string.settings_backup_key_error_invalid,
            R.string.settings_backup_key_error_read,
            R.string.settings_backup_key_error_restore,
            R.string.settings_backup_portable_note,
            R.string.settings_backup_portable_exporting,
            R.string.settings_backup_portable_importing,
            R.string.settings_backup_portable_export_done,
            R.string.settings_backup_portable_recognized,
            R.string.settings_backup_portable_invalid,
            R.string.settings_backup_error_too_large,
            R.string.settings_backup_error_open,
            R.string.settings_backup_error_cell_count,
            R.string.settings_backup_error_invalid,
            R.string.settings_backup_write_failed,
            R.string.settings_backup_merge_dialog_title,
            R.string.settings_backup_merge_dialog_body,
            R.string.settings_backup_merge_input_summary,
            R.string.settings_backup_merge_display_summary,
            R.string.settings_backup_merge_personal_summary,
            R.string.settings_backup_merge_learning,
            R.string.settings_backup_merge_confirm,
            R.string.settings_backup_merge_done,
            R.string.settings_backup_merge_partial,
            R.string.settings_backup_cloud_entry_summary,
            R.string.settings_backup_webdav_jianguoyun_note,
            R.string.settings_backup_webdav_saved_ok,
            R.string.settings_backup_webdav_connect_failed,
            R.string.settings_backup_webdav_need_url,
            R.string.settings_backup_webdav_location_note,
            R.string.settings_backup_webdav_busy,
            R.string.settings_backup_webdav_empty,
            R.string.settings_backup_webdav_deleted,
            R.string.settings_backup_webdav_delete_dialog_title,
            R.string.settings_backup_webdav_delete_dialog_body,
            R.string.settings_backup_webdav_restore_item,
            R.string.settings_backup_webdav_error_auth,
            R.string.settings_backup_webdav_error_not_found,
            R.string.settings_backup_webdav_error_conflict,
            R.string.settings_backup_webdav_error_busy,
            R.string.settings_backup_webdav_error,
        ).map { res.getString(it) }
        assertFalse(all.joinToString("\n"), all.any { text -> text.any { it in '\u4e00'..'\u9fff' } })
    }

    /** 数据层只给原因和条数：界面把失败原因、跳过的短语和新增词库拼成一句。 */
    @Test fun backupFailureAndCountsComeFromResources() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("The cross-device backup exceeds 32 MB. Export dictionaries and learning data separately.",
            res.getString(com.kingzcheung.xime.ui.settings.backupFailureRes(
                com.kingzcheung.xime.settings.BackupFailure.Reason.TOO_LARGE)))
        assertEquals("Not a CyIME custom key backup.",
            res.getString(com.kingzcheung.xime.ui.settings.keyBackupFailureRes(
                com.kingzcheung.xime.settings.KeyBackupFailure.Reason.NOT_KEY_BACKUP)))
        assertEquals("The account or app password is wrong.", res.getString(
            com.kingzcheung.xime.ui.settings.webDavFailureMessage(401).textRes))
        assertEquals("Cannot reach the cloud drive (HTTP 500). Try again shortly.", res.getString(
            com.kingzcheung.xime.ui.settings.webDavFailureMessage(500).textRes, 500))
    }

    /** Batch 7C1：扩展页外壳（插件那一页）的顶栏、三个标签和插件市场段标题来自资源。 */
    @Test fun marketHubShowsEnglishResources() {
        PluginManager.initialize(ApplicationProvider.getApplicationContext<Application>())
        rule.setContent { XimeTheme { MarketHubContent(onBack = {}, initialTab = 2) } }
        rule.onNodeWithText("Extensions").assertIsDisplayed()
        rule.onNodeWithText("Installed").assertIsDisplayed()
        rule.onNodeWithText("Schemes").assertIsDisplayed()
        rule.onNodeWithText("Models").assertIsDisplayed()
        rule.onNodeWithText("Plugins").assertIsDisplayed()
        rule.onNodeWithText("扩展").assertDoesNotExist()
        rule.onNodeWithText("已安装").assertDoesNotExist()
        rule.onNodeWithText("插件市场").assertDoesNotExist()
    }

    /** 卡片、详情和提示都是资源；方案名、插件名等市场数据照原样带进占位。 */
    @Test fun marketStringsAreEnglish() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("Requires app 2.9.0 or later",
            res.getString(R.string.settings_extensions_market_requires_app, "2.9.0"))
        assertEquals("3 schemes (Source: index.ximei.me)",
            res.getQuantityString(R.plurals.settings_extensions_market_schemes_footer, 3, 3,
                "Source: index.ximei.me"))
        assertEquals("1 scheme (Source: index.ximei.me)",
            res.getQuantityString(R.plurals.settings_extensions_market_schemes_footer, 1, 1,
                "Source: index.ximei.me"))
        assertEquals("2 models · run on device, use extra battery",
            res.getQuantityString(R.plurals.settings_extensions_market_models_footer, 2, 2))
        assertEquals("“Xiaohe” didn't install: broken zip", res.getString(
            R.string.settings_extensions_market_downloaded_not_installed, "Xiaohe", "broken zip"))
        assertEquals("Requires CyIME 2.7.0 or later",
            res.getString(R.string.settings_extensions_plugin_market_requires, "2.7.0"))
        assertEquals("Catalog source · index.ximei.me",
            res.getString(R.string.settings_extensions_plugin_market_source, "index.ximei.me"))
        assertEquals("Uninstall “AI 改写”? The plugin files and its settings are deleted.",
            res.getString(R.string.settings_extensions_plugin_uninstall_body, "AI 改写"))
        assertEquals("“AI 改写” installed; open it from the keyboard menu",
            res.getString(R.string.settings_extensions_plugin_market_install_done_tool, "AI 改写"))
        assertEquals("No schemes found (source: index.ximei.me). Check the connection and refresh",
            res.getString(R.string.settings_extensions_market_schemes_empty_error, "index.ximei.me"))
        val all = listOf(
            R.string.settings_extensions_market_tab_schemes,
            R.string.settings_extensions_market_tab_models,
            R.string.settings_extensions_market_tab_plugins,
            R.string.settings_extensions_market_schemes_page_title,
            R.string.settings_extensions_market_models_page_title,
            R.string.settings_extensions_market_schemes_loading,
            R.string.settings_extensions_market_models_loading,
            R.string.settings_extensions_market_load_failed,
            R.string.settings_extensions_market_schemes_empty,
            R.string.settings_extensions_market_models_empty,
            R.string.settings_extensions_market_section_installed,
            R.string.settings_extensions_market_section_available,
            R.string.settings_extensions_market_scheme_author,
            R.string.settings_extensions_market_source,
            R.string.settings_extensions_market_source_default,
            R.string.settings_extensions_market_footer_updated,
            R.string.settings_extensions_market_builtin_title,
            R.string.settings_extensions_market_builtin_summary,
            R.string.settings_extensions_market_builtin_action,
            R.string.settings_extensions_market_action_get,
            R.string.settings_extensions_market_action_redownload,
            R.string.settings_extensions_market_version,
            R.string.settings_extensions_market_version_select,
            R.string.settings_extensions_market_version_current,
            R.string.settings_extensions_market_approx_size,
            R.string.settings_extensions_market_download_failed_retry,
            R.string.settings_extensions_market_category_all,
            R.string.settings_extensions_market_scheme_detail_title,
            R.string.settings_extensions_market_model_detail_title,
            R.string.settings_extensions_market_scheme_not_found,
            R.string.settings_extensions_market_model_not_found,
            R.string.settings_extensions_market_scheme_dependencies,
            R.string.settings_extensions_market_version_history,
            R.string.settings_extensions_market_no_versions,
            R.string.settings_extensions_market_meta_app_version,
            R.string.settings_extensions_market_meta_license,
            R.string.settings_extensions_market_meta_homepage,
            R.string.settings_extensions_market_meta_size,
            R.string.settings_extensions_market_refresh_empty_kept,
            R.string.settings_extensions_market_refreshed,
            R.string.settings_extensions_market_load_failed_toast,
            R.string.settings_extensions_market_refresh_failed_kept,
            R.string.settings_extensions_market_download_busy,
            R.string.settings_extensions_market_update_busy,
            R.string.settings_extensions_market_checksum_failed,
            R.string.settings_extensions_market_download_failed,
            R.string.settings_extensions_market_unknown_reason,
            R.string.settings_extensions_market_installed_applying,
            R.string.settings_extensions_market_update_checksum_failed,
            R.string.settings_extensions_market_updated,
            R.string.settings_extensions_market_install_failed,
            R.string.settings_extensions_plugin_category_emoji,
            R.string.settings_extensions_plugin_category_speech,
            R.string.settings_extensions_plugin_category_prediction,
            R.string.settings_extensions_plugin_category_clipboard_sync,
            R.string.settings_extensions_plugin_category_tool,
            R.string.settings_extensions_plugin_category_other,
            R.string.settings_extensions_plugin_fallback,
            R.string.settings_extensions_plugin_detail_title,
            R.string.settings_extensions_plugin_not_found,
            R.string.settings_extensions_plugin_detail_version,
            R.string.settings_extensions_plugin_detail_settings,
            R.string.settings_extensions_plugin_network_access,
            R.string.settings_extensions_plugin_uninstall_title,
            R.string.settings_extensions_plugin_retired_ai_translate,
            R.string.settings_extensions_plugin_retired_ai_write,
            R.string.settings_extensions_plugin_retired_online_asr,
            R.string.settings_extensions_plugin_retired_typing_stats,
            R.string.settings_extensions_plugin_retired_kaomoji,
            R.string.settings_extensions_plugin_retired_generic,
            R.string.settings_extensions_plugin_market_title,
            R.string.settings_extensions_plugin_market_catalog_unavailable,
            R.string.settings_extensions_plugin_market_installing,
            R.string.settings_extensions_plugin_market_incompatible,
            R.string.settings_extensions_plugin_market_open_settings,
            R.string.settings_extensions_plugin_market_install_version,
            R.string.settings_extensions_plugin_market_note_caption,
            R.string.settings_extensions_plugin_market_note_japanese,
            R.string.settings_extensions_plugin_market_note_japanese_download,
            R.string.settings_extensions_plugin_market_note_japanese_no_download,
            R.string.settings_extensions_plugin_market_note_tool,
            R.string.settings_extensions_plugin_market_note_installed,
            R.string.settings_extensions_plugin_market_source_bundled,
            R.string.settings_extensions_plugin_market_install_done,
            R.string.settings_extensions_plugin_market_catalog_failed,
        ).map { res.getString(it) }
        assertFalse(all.joinToString("\n"), all.any { text -> text.any { it in '\u4e00'..'\u9fff' } })
    }

    /** Batch 7C2：已安装插件页的顶栏、空状态和去插件市场的入口都是资源。 */
    @Test fun pluginsPageShowsEnglishResources() {
        PluginManager.initialize(ApplicationProvider.getApplicationContext<Application>())
        rule.setContent { XimeTheme { PluginsSettingsContent(onBack = {}) } }
        rule.onNodeWithText("Plugin management").assertIsDisplayed()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("No plugins installed").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("No plugins installed").assertIsDisplayed()
        rule.onNodeWithText("Go to plugin market").assertIsDisplayed()
        rule.onNodeWithText("插件管理").assertDoesNotExist()
        rule.onNodeWithText("暂未安装插件").assertDoesNotExist()
        rule.onNodeWithText("去插件市场").assertDoesNotExist()
    }

    /** 插件配置表单、条目编辑器和入口提示：资源带占位，插件名/字段名是数据。 */
    @Test fun pluginSettingsStringsAreEnglish() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("Fill in the required settings",
            res.getString(R.string.settings_extensions_plugin_page_config_required))
        assertEquals("Settings saved", res.getString(R.string.settings_extensions_plugin_page_config_saved))
        assertEquals("2 domains pending",
            res.getString(R.string.settings_extensions_plugin_page_network_pending_count, 2))
        assertEquals("Plugin “AI rewrite” isn't marked as official (Third-party).",
            res.getString(R.string.settings_extensions_plugin_page_untrusted_source, "AI rewrite", "Third-party"))
        assertEquals("Nothing here yet: tap “Add” below",
            res.getString(R.string.settings_extensions_plugin_entry_empty))
        assertEquals("Entry: keyboard menu › AI rewrite",
            res.getString(R.string.settings_extensions_plugin_entry_hint_menu, "AI rewrite"))
        assertEquals("Entry: bottom keyboard buttons › AI rewrite",
            res.getString(R.string.settings_extensions_plugin_entry_hint_bottom, "AI rewrite"))
        val all = listOf(
            R.string.settings_extensions_plugin_page_title,
            R.string.settings_extensions_plugin_page_market,
            R.string.settings_extensions_plugin_page_install_file,
            R.string.settings_extensions_plugin_page_empty,
            R.string.settings_extensions_plugin_page_go_market,
            R.string.settings_extensions_plugin_page_load_failed,
            R.string.settings_extensions_plugin_page_has_errors,
            R.string.settings_extensions_plugin_page_network_pending,
            R.string.settings_extensions_plugin_page_incompatible,
            R.string.settings_extensions_plugin_page_incompatible_body,
            R.string.settings_extensions_plugin_page_requires_host,
            R.string.settings_extensions_plugin_page_active,
            R.string.settings_extensions_plugin_page_inactive,
            R.string.settings_extensions_plugin_page_choose,
            R.string.settings_extensions_plugin_page_trust_official,
            R.string.settings_extensions_plugin_page_trust_third_party,
            R.string.settings_extensions_plugin_page_trust_unknown,
            R.string.settings_extensions_plugin_page_untrusted_title,
            R.string.settings_extensions_plugin_page_untrusted_body,
            R.string.settings_extensions_plugin_page_untrusted_confirm,
            R.string.settings_extensions_plugin_page_network_access,
            R.string.settings_extensions_plugin_page_network_denied,
            R.string.settings_extensions_plugin_page_network_allowed,
            R.string.settings_extensions_plugin_page_network_revoke,
            R.string.settings_extensions_plugin_page_network_not_allowed,
            R.string.settings_extensions_plugin_page_network_allow,
            R.string.settings_extensions_plugin_page_network_dialog_title,
            R.string.settings_extensions_plugin_page_network_dialog_body,
            R.string.settings_extensions_plugin_page_network_dialog_confirm,
            R.string.settings_extensions_plugin_page_error_log_title,
            R.string.settings_extensions_plugin_page_error_log_clear,
            R.string.settings_extensions_plugin_page_config_section,
            R.string.settings_extensions_plugin_page_config_no_options,
            R.string.settings_extensions_plugin_page_config_no_action,
            R.string.settings_extensions_plugin_page_config_working,
            R.string.settings_extensions_plugin_page_config_failed,
            R.string.settings_extensions_plugin_page_config_result,
            R.string.settings_extensions_plugin_page_config_result_success,
            R.string.settings_extensions_plugin_page_config_hide_secret,
            R.string.settings_extensions_plugin_page_config_show_secret,
            R.string.settings_extensions_plugin_page_version,
            R.string.settings_extensions_plugin_page_plugin_section,
            R.string.settings_extensions_plugin_page_enable,
            R.string.settings_extensions_plugin_page_network_section,
            R.string.settings_extensions_plugin_page_network_configured_only,
            R.string.settings_extensions_plugin_page_uninstall_from_app_info,
            R.string.settings_extensions_plugin_page_caption_label,
            R.string.settings_extensions_plugin_page_install_invalid_file,
            R.string.settings_extensions_plugin_page_install_done,
            R.string.settings_extensions_plugin_page_install_failed,
            R.string.settings_extensions_plugin_page_install_failed_unknown,
            R.string.settings_extensions_plugin_page_settings_title,
            R.string.settings_extensions_plugin_page_not_found,
            R.string.settings_extensions_plugin_page_load_error,
            R.string.settings_extensions_plugin_page_load_error_plain,
            R.string.settings_extensions_plugin_page_open_settings_failed,
            R.string.settings_extensions_plugin_page_no_options,
            R.string.settings_extensions_plugin_entry_empty,
            R.string.settings_extensions_plugin_entry_unnamed,
            R.string.settings_extensions_plugin_entry_prompt_empty,
            R.string.settings_extensions_plugin_entry_drag,
            R.string.settings_extensions_plugin_entry_reset_dialog_title,
            R.string.settings_extensions_plugin_entry_reset_dialog_body,
            R.string.settings_extensions_plugin_entry_name_label,
            R.string.settings_extensions_plugin_entry_name_hint,
            R.string.settings_extensions_plugin_entry_prompt_label,
            R.string.settings_extensions_plugin_entry_hint_disabled,
            R.string.settings_extensions_plugin_entry_hint_toolbar,
            R.string.settings_extensions_plugin_entry_hint_menu,
            R.string.settings_extensions_plugin_entry_hint_bottom,
            R.string.settings_extensions_plugin_entry_hint_arrange,
            R.string.settings_extensions_plugin_entry_hint_japanese_on,
            R.string.settings_extensions_plugin_entry_hint_japanese_off,
        ).map { res.getString(it) }
        assertFalse(all.joinToString("\n"), all.any { text -> text.any { it in '\u4e00'..'\u9fff' } })
    }

    /** Batch 7D1：性能与省电页的顶栏、配置行、档位组、自定义和性能检测都是资源。 */
    @Test fun performancePageShowsEnglishResources() {
        rule.setContent { XimeTheme { PerformanceSettingsContent(onBack = {}) } }
        rule.onNodeWithText("Performance and battery").assertIsDisplayed()
        rule.onNodeWithText("Tier").assertIsDisplayed()
        rule.onNodeWithText("Auto (recommended)").assertIsDisplayed()
        rule.onNodeWithText("Custom").assertIsDisplayed()
        rule.onNodeWithText("Performance check").performScrollTo().assertIsDisplayed()
        // 档位名在行里和刻度条上各出现一次。
        rule.onAllNodesWithText("High-end").fetchSemanticsNodes().let { assertTrue("没有 High-end 档位", it.isNotEmpty()) }
        rule.onNodeWithText("性能与省电").assertDoesNotExist()
        rule.onNodeWithText("自动(推荐)").assertDoesNotExist()
        rule.onNodeWithText("性能检测").assertDoesNotExist()
    }

    /** 本机配置、自动档说明、档位说明、性能检测和厂商后台引导都按资源拼。 */
    @Test fun performanceStringsAreEnglish() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        val device = com.kingzcheung.xime.runtime.adaptation.DeviceCapabilities(0, 34, listOf("arm64-v8a"), false,
            8L * com.kingzcheung.xime.runtime.adaptation.DeviceCapabilities.GIB, 8, 2_400_000)
        assertEquals("This device: 8 GB memory · 8 cores · Up to 2.4 GHz",
            com.kingzcheung.xime.ui.settings.PerformanceSettingsStrings.deviceLine(res, device))
        assertEquals("This device: Specs unknown", com.kingzcheung.xime.ui.settings.PerformanceSettingsStrings.deviceLine(
            res, com.kingzcheung.xime.runtime.adaptation.DeviceCapabilities(0, 34, emptyList(), null, null, null)))
        assertEquals("Choose by this device's specs: Mid-range (Performance not checked)",
            com.kingzcheung.xime.ui.settings.PerformanceSettingsStrings.autoLine(res,
                com.kingzcheung.xime.runtime.adaptation.PerformanceTiers.Verdict(
                    com.kingzcheung.xime.runtime.adaptation.PerformanceTier.MEDIUM,
                    com.kingzcheung.xime.runtime.adaptation.PerformanceTiers.Limit.UNMEASURED, null), null))
        assertEquals("Highlight, bounce and glow\n" +
            "Keep the main speech model loaded and unload correction after 30 minutes idle",
            com.kingzcheung.xime.ui.settings.PerformanceSettingsStrings.tierHint(res,
                com.kingzcheung.xime.runtime.adaptation.PerformanceTier.HIGH, speech = true, hasSecondPass = true))
        assertEquals("Mid-range · Single-thread 12.0 ms · Dual-thread 15.0 ms · Just retested",
            com.kingzcheung.xime.ui.settings.PerformanceSettingsStrings.cpuLine(res,
                com.kingzcheung.xime.runtime.adaptation.CpuMeasurement(12_000_000, 15_000_000), null,
                running = false, retested = true))
        assertEquals("1 minute", res.getQuantityString(R.plurals.settings_performance_page_idle_minutes, 1, 1))
        assertEquals("30 minutes", res.getQuantityString(R.plurals.settings_performance_page_idle_minutes, 30, 30))
        val all = com.kingzcheung.xime.platform.OemBackgroundGuide.Step.entries.map {
            res.getString(com.kingzcheung.xime.ui.settings.PerformanceSettingsStrings.backgroundStepRes(it)) } +
            R.string::class.java.fields
                .filter { it.name.startsWith("settings_performance_page_") && it.type == Int::class.javaPrimitiveType }
                .map { it.name to it.getInt(null) }
                .also { assertTrue("没有找到性能页资源", it.size > 40) }
                .map { (name, id) ->
                    res.getString(id).also { text ->
                        assertFalse("$name 仍是中文: $text", text.any { c -> c in '\u4e00'..'\u9fff' })
                    }
                } +
            R.plurals::class.java.fields
                .filter { it.name.startsWith("settings_performance_page_") }
                .map { field ->
                    res.getQuantityString(field.getInt(null), 2, 2).also { text ->
                        assertFalse("${field.name} 仍是中文: $text", text.any { c -> c in '\u4e00'..'\u9fff' })
                    }
                }
        assertFalse(all.joinToString("\n"), all.any { text -> text.any { it in '\u4e00'..'\u9fff' } })
    }

    /** Batch 7D2：打字统计页的顶栏、各卡片、开关和隐私说明都来自资源，数字由资源拼。 */
    @Test fun typingStatsPageShowsEnglishResources() {
        rule.setContent {
            XimeTheme {
                com.kingzcheung.xime.ui.settings.TypingStatsContent(
                    com.kingzcheung.xime.stats.TypingStatsData(), enabled = true, onBack = {}, onEnabledChange = {})
            }
        }
        rule.onNodeWithText("Typing stats").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").assertIsDisplayed()
        // 「今天」既是卡片标题也是近 30 天的右端刻度。
        rule.onAllNodesWithText("Today").fetchSemanticsNodes().let {
            assertTrue("没有「Today」", it.isNotEmpty())
        }
        rule.onNodeWithText("Characters per day").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Last 30 days").assertIsDisplayed()
        rule.onNodeWithText("By hour").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Efficiency").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Speed by input method").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("No data yet. Counted separately by language, scheme and layout.").assertIsDisplayed()
        rule.onNodeWithText("Correction").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Totals").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Record typing stats").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("打字统计").assertDoesNotExist()
        rule.onNodeWithText("记录打字统计").assertDoesNotExist()
        rule.onNodeWithText("每日字数").assertDoesNotExist()
        rule.onNodeWithText("折合 800 字作文").assertDoesNotExist()
    }

    /** 称号、进位、速度、码长、天数和分享句子都按资源拼；数还是那个数。 */
    @Test fun typingStatsStringsAreEnglish() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("999", com.kingzcheung.xime.ui.settings.TypingStatsStrings.count(res, 999))
        assertEquals("1.2K", com.kingzcheung.xime.ui.settings.TypingStatsStrings.count(res, 1_234))
        assertEquals("34K", com.kingzcheung.xime.ui.settings.TypingStatsStrings.count(res, 34_000))
        assertEquals("1.2M", com.kingzcheung.xime.ui.settings.TypingStatsStrings.count(res, 1_200_000))
        assertEquals("3 min", com.kingzcheung.xime.ui.settings.TypingStatsStrings.duration(res, 180_000))
        assertEquals("1 h 20 min", com.kingzcheung.xime.ui.settings.TypingStatsStrings.duration(res, 4_800_000))
        assertEquals("Phone", com.kingzcheung.xime.ui.settings.TypingStatsShare.deviceName(
            ApplicationProvider.getApplicationContext<Context>()))

        // 输入方式的名字按 id 现拼，不显示统计文件里存的中文；认不出的记法才照抄存盘的名字。
        assertEquals("Voice", com.kingzcheung.xime.ui.settings.TypingStatsStrings.comboLabel(res, "voice", "语音"))
        assertEquals("Chinese · Pinyin · QWERTY", com.kingzcheung.xime.ui.settings.TypingStatsStrings.comboLabel(
            res, "kb/zh/pinyin/qwerty", "中文 · 拼音 · 26键"))
        assertEquals("English · 14-key", com.kingzcheung.xime.ui.settings.TypingStatsStrings.comboLabel(
            res, "kb/en/direct/qwerty_14", "英文 · 14键"))
        assertEquals("English · Custom layout", com.kingzcheung.xime.ui.settings.TypingStatsStrings.comboLabel(
            res, "kb/en/direct/custom", "英文 · 自定义布局"))
        assertEquals("Chinese · Handwriting", com.kingzcheung.xime.ui.settings.TypingStatsStrings.comboLabel(
            res, "hand/zh", "中文 · 手写"))
        assertEquals("English · Physical keyboard", com.kingzcheung.xime.ui.settings.TypingStatsStrings.comboLabel(
            res, "hw/en", "英文 · 实体键盘"))
        assertEquals("Chinese · Pinyin · Physical keyboard",
            com.kingzcheung.xime.ui.settings.TypingStatsStrings.comboLabel(res, "hw/zh/pinyin", "中文 · 拼音 · 实体键盘"))
        assertEquals("中文 · 拼音 · 26键", com.kingzcheung.xime.ui.settings.TypingStatsStrings.comboLabel(
            res, "kb/xx/yy", "中文 · 拼音 · 26键"))

        val data = com.kingzcheung.xime.stats.TypingStatsData()
        val zh = data.combo("kb/zh/pinyin/qwerty", "中文 · 拼音 · 26键")!!.apply {
            counts[com.kingzcheung.xime.stats.TypingStatsData.Combo.CHARS] = 34_000
            counts[com.kingzcheung.xime.stats.TypingStatsData.Combo.TYPE_MS] = 60_000
            counts[com.kingzcheung.xime.stats.TypingStatsData.Combo.TYPE_CHARS] = 62
            counts[com.kingzcheung.xime.stats.TypingStatsData.Combo.KEYS] = 300
            counts[com.kingzcheung.xime.stats.TypingStatsData.Combo.DELETES] = 20
            counts[com.kingzcheung.xime.stats.TypingStatsData.Combo.KEY_CHARS] = 100
            counts[com.kingzcheung.xime.stats.TypingStatsData.Combo.DAYS] = 12
        }
        assertEquals("62 chars/min", com.kingzcheung.xime.ui.settings.TypingStatsStrings.speedText(res, zh))
        assertEquals("Keys/char 2.8 · Used 12 days · 34K chars",
            com.kingzcheung.xime.ui.settings.TypingStatsStrings.comboDetail(res, zh))
        val en = data.combo("kb/en/direct/qwerty", "英文 · 26键")!!.apply {
            counts[com.kingzcheung.xime.stats.TypingStatsData.Combo.CHARS] = 2_000
            counts[com.kingzcheung.xime.stats.TypingStatsData.Combo.TYPE_MS] = 60_000
            counts[com.kingzcheung.xime.stats.TypingStatsData.Combo.TYPE_CHARS] = 180
            counts[com.kingzcheung.xime.stats.TypingStatsData.Combo.DAYS] = 3
        }
        assertEquals("180 letters/min", com.kingzcheung.xime.ui.settings.TypingStatsStrings.speedText(res, en))
        data.combo("voice", "语音")!!.apply {
            counts[com.kingzcheung.xime.stats.TypingStatsData.Combo.CHARS] = 900
            counts[com.kingzcheung.xime.stats.TypingStatsData.Combo.DAYS] = 2
        }
        val text = com.kingzcheung.xime.ui.settings.TypingStatsStrings.shareText(res, data, "Phone", "1.15.40")
        assertTrue(text.startsWith("My CyIME typing speed (Phone)\n"))
        assertTrue(text, text.contains("Chinese · Pinyin · QWERTY: "))
        assertTrue(text, text.contains("English · QWERTY: "))
        assertTrue(text, text.contains("Voice: "))
        assertTrue(text, text.contains("62 chars/min, Keys/char 2.8, Used 12 days, 34K chars"))
        assertTrue(text, text.contains("180 letters/min, Used 3 days, 2K letters"))
        assertTrue(text.endsWith("Statistics only, no typed content · CyIME 1.15.40"))

        val all = R.string::class.java.fields
            .filter { it.name.startsWith("settings_performance_stats_") && it.type == Int::class.javaPrimitiveType }
            .map { it.name to it.getInt(null) }
            .also { assertTrue("没有找到统计页资源", it.size > 40) }
            .map { (name, id) ->
                res.getString(id).also { value ->
                    assertFalse("$name 仍是中文: $value", value.any { c -> c in '\u4e00'..'\u9fff' })
                }
            } +
            R.plurals::class.java.fields
                .filter { it.name.startsWith("settings_performance_stats_") }
                .map { field ->
                    res.getQuantityString(field.getInt(null), 2, 2).also { value ->
                        assertFalse("${field.name} 仍是中文: $value", value.any { c -> c in '\u4e00'..'\u9fff' })
                    }
                }
        assertFalse(all.joinToString("\n"), all.any { value -> value.any { it in '\u4e00'..'\u9fff' } })
    }

    /** Batch 7F3：安装、下载、导入失败按 Reason 取英文资源；异常原文、HTTP 状态码不进界面。 */
    @Test fun failureReasonsComeFromResources() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val res = context.resources
        assertEquals("Archive doesn't exist",
            res.getString(com.kingzcheung.xime.ui.settings.schemaFailureRes(
                com.kingzcheung.xime.settings.SchemaFailure.Reason.ARCHIVE_MISSING)))
        assertEquals("download.schema.yaml must be named example.schema.yaml",
            com.kingzcheung.xime.ui.settings.schemaFailureText(context,
                com.kingzcheung.xime.settings.SchemaFailure(
                    com.kingzcheung.xime.settings.SchemaFailure.Reason.SCHEMA_INVALID,
                    detail = "kaml: line 3",
                    parseIssues = listOf(com.kingzcheung.xime.settings.SchemaFailure.ParseIssue(
                        "download.schema.yaml",
                        com.kingzcheung.xime.settings.SchemaFailure.ParseIssue.Issue.MISNAMED,
                        "example.schema.yaml")))))
        assertEquals("Import failed: Unpack “a.rar” and zip the Rime folder that contains .schema.yaml, " +
            "together with its dictionaries and Lua subfolders",
            res.getString(R.string.settings_extensions_model_import_failed_toast,
                com.kingzcheung.xime.ui.settings.importFailureText(context,
                    com.kingzcheung.xime.settings.ImportManager.ImportResult.Failed(
                        com.kingzcheung.xime.settings.ImportManager.ImportResult.Failed.Reason.UNPACK_FIRST,
                        "a.rar"))))
        assertEquals("Can't reach the download server. Check the connection and retry",
            com.kingzcheung.xime.ui.settings.modelErrorText(context,
                com.kingzcheung.xime.model.ModelDownloadState.Error(
                    com.kingzcheung.xime.model.ModelFailureReason.NETWORK, "UnknownHostException: x")))
        assertEquals("A file with the same name in an unknown version is in the IME folder; it wasn't replaced. " +
            "Tap Retry to replace it",
            res.getString(com.kingzcheung.xime.ui.settings.modelErrorRes(
                com.kingzcheung.xime.model.ModelFailureReason.UNKNOWN_FILE)))
        assertEquals("The file is incomplete. Download it again",
            res.getString(com.kingzcheung.xime.ui.settings.schemaFailureRes(
                com.kingzcheung.xime.settings.SchemaFailure.Reason.CHECKSUM_FAILED)))

        val all = com.kingzcheung.xime.settings.SchemaFailure.Reason.entries.map {
            res.getString(com.kingzcheung.xime.ui.settings.schemaFailureRes(it))
        } + com.kingzcheung.xime.settings.ImportManager.ImportResult.Failed.Reason.entries.map {
            com.kingzcheung.xime.ui.settings.importFailureText(context,
                com.kingzcheung.xime.settings.ImportManager.ImportResult.Failed(it, "x.rar"))
        } + com.kingzcheung.xime.model.ModelFailureReason.entries.map {
            res.getString(com.kingzcheung.xime.ui.settings.modelErrorRes(it))
        }
        assertFalse(all.joinToString("\n"), all.any { value -> value.any { it in '\u4e00'..'\u9fff' } })
    }
}
