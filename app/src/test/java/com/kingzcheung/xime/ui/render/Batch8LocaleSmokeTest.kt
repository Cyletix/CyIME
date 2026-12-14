package com.kingzcheung.xime.ui.render

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.R
import com.kingzcheung.xime.ocr.OcrHint
import com.kingzcheung.xime.ocr.OcrTableLayout
import com.kingzcheung.xime.rime.PreparationProgress
import com.kingzcheung.xime.ui.caption.CallCaptionBar
import com.kingzcheung.xime.ui.caption.CallRoute
import com.kingzcheung.xime.ui.caption.CaptionActions
import com.kingzcheung.xime.ui.caption.CaptionChat
import com.kingzcheung.xime.ui.caption.CaptionController
import com.kingzcheung.xime.ui.caption.CaptionDisplay
import com.kingzcheung.xime.ui.caption.CaptionLanguage
import com.kingzcheung.xime.ui.caption.CaptionSelection
import com.kingzcheung.xime.ui.caption.CaptionSelectionBars
import com.kingzcheung.xime.ui.caption.CaptionSource
import com.kingzcheung.xime.ui.caption.LanguagePickerCard
import com.kingzcheung.xime.ui.caption.OnlySpeakerBanner
import com.kingzcheung.xime.ui.caption.SegmentUi
import com.kingzcheung.xime.ui.caption.SpeakerNames
import com.kingzcheung.xime.ui.caption.SpeakerUi
import com.kingzcheung.xime.ui.caption.TurnAction
import com.kingzcheung.xime.ui.settings.CaptionSettingsSection
import com.kingzcheung.xime.ui.settings.CaptionStatusText
import com.kingzcheung.xime.ui.settings.captionFontLabelRes
import com.kingzcheung.xime.ui.settings.captionSpeakerNameRes
import com.kingzcheung.xime.ui.settings.captionTelevisionNameRes
import com.kingzcheung.xime.ui.settings.handwritingUnavailableMessage
import com.kingzcheung.xime.ui.settings.hintRes
import com.kingzcheung.xime.ui.settings.labelRes
import com.kingzcheung.xime.ui.settings.localizedLockMessage
import com.kingzcheung.xime.ui.settings.preparationDetailText
import com.kingzcheung.xime.ui.settings.preparationDurationText
import com.kingzcheung.xime.ui.settings.preparationSlowReportText
import com.kingzcheung.xime.ui.settings.deployFailureText
import com.kingzcheung.xime.ui.settings.TranslateModelLine
import com.kingzcheung.xime.ui.settings.translateModelLineText
import com.kingzcheung.xime.ui.settings.airInputErrorText
import com.kingzcheung.xime.clipboard.sync.RemoteTypingError
import com.kingzcheung.xime.rime.BrokenSchema
import com.kingzcheung.xime.rime.DeployFailure
import com.kingzcheung.xime.rime.SchemaDeployProblem
import com.kingzcheung.xime.ui.settings.textRes
import com.kingzcheung.xime.ui.settings.CornerInputIllustration
import com.kingzcheung.xime.ui.settings.DeleteSkipsAssociationLegend
import com.kingzcheung.xime.ui.settings.KeyboardSwipeCursorLegend
import com.kingzcheung.xime.ui.settings.SpaceHoldChoiceIllustration
import com.kingzcheung.xime.ui.keyboard.CornerInputChoice
import com.kingzcheung.xime.ui.keyboard.InputGestureLock
import com.kingzcheung.xime.ui.keyboard.InputGestureLocks
import com.kingzcheung.xime.ui.keyboard.SpaceHoldAction
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.ocr.labelRes as ocrLabelRes
import com.kingzcheung.xime.ocr.ocrHintRes
import com.kingzcheung.xime.ocr.textRes as ocrTextRes
import com.kingzcheung.xime.ui.theme.XimeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Batch 8A1：字幕页、字幕设置和通话字幕条的英文冒烟。字幕正文、说话人的名字和文件名是用户数据，照原样显示；
 * 状态词、按钮、说明与说话人默认名都走 strings_caption.xml。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w420dp-h2600dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Batch8LocaleSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val res get() = ApplicationProvider.getApplicationContext<Context>().resources

    /** 字幕设置：分组标题、三行开关和后台浮窗的说明都是英文，中文原文一个都不留。 */
    @Test fun captionSettingsSectionShowsEnglishResources() {
        rule.setContent {
            XimeTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { CaptionSettingsSection() }
            }
        }
        rule.onNodeWithText("Captions").assertIsDisplayed()
        rule.onNodeWithText("Uses the downloaded models automatically.").assertIsDisplayed()
        rule.onNodeWithText("Show “Captions” icon on home screen").assertIsDisplayed()
        rule.onNodeWithText("Add a captions shortcut to the home screen").assertIsDisplayed()
        rule.onNodeWithText("Save captions automatically").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Keep captions for 3 days only").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Vibrate when someone says my name").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Background floating captions").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("字幕").assertDoesNotExist()
        rule.onNodeWithText("自动保存字幕").assertDoesNotExist()
        rule.onNodeWithText("后台浮窗").assertDoesNotExist()
    }

    /** 通话字幕条：耳机提示、关闭按钮的无障碍名字和空状态都是英文。 */
    @Test fun callCaptionBarShowsEnglishResources() {
        val controller = CaptionController(ApplicationProvider.getApplicationContext<Context>())
        rule.setContent {
            XimeTheme { CallCaptionBar(controller, CallRoute.Earpiece, onDrag = {}, onClose = {}) }
        }
        rule.onNodeWithText("Turn on speaker and the other person's words will show here").assertIsDisplayed()
        rule.onNodeWithContentDescription("Close the captions bar").assertIsDisplayed()
        rule.onNodeWithText("开免提后，这里会显示对方说的话").assertDoesNotExist()
    }

    /** 字幕正文：空状态和「第 N 个人」按资源写；字幕正文本身照旧。 */
    @Test fun captionChatShowsEnglishNamesAndEmptyState() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val names = SpeakerNames(context)
        val controller = CaptionController(context)
        controller.speakers.add(SpeakerUi(1, 1, names))
        controller.speakers.add(SpeakerUi(2, 2, names))
        fun line(text: String, who: Int, at: Long) = SegmentUi(at, at).apply {
            this.text = text; confirmed = true; reveal.showAll(); speakerId = who
        }
        controller.segments.add(line("周末回来吃饭吗？", 1, 1_000L))
        controller.segments.add(line("回来的，周六中午到。", 2, 2_000L))
        rule.setContent {
            XimeTheme {
                CaptionChat(controller, 20, continuous = false, CaptionSelection(), onSpeakerTap = {},
                    onMessageTap = {}, onMessageLongPress = {})
            }
        }
        rule.onNodeWithText("Person 1").assertIsDisplayed()
        rule.onNodeWithText("Person 2").assertIsDisplayed()
        rule.onNodeWithText("周末回来吃饭吗？").assertIsDisplayed()
        rule.onNodeWithText("第 1 个人").assertDoesNotExist()
    }

    /** 语言卡片：语言名和「先下载」都是英文。 */
    @Test fun languagePickerShowsEnglishResources() {
        rule.setContent {
            XimeTheme {
                LanguagePickerCard(CaptionLanguage.CHINESE, { if (it == CaptionLanguage.JAPANESE) "153 MB" else null },
                    onPick = {}, onDismiss = {})
            }
        }
        rule.onNodeWithText("Which language should captions listen for?").assertIsDisplayed()
        rule.onNodeWithText("✓ Chinese").assertIsDisplayed()
        rule.onNodeWithText("Japanese (download 153 MB first)").assertIsDisplayed()
        rule.onNodeWithText("English").assertIsDisplayed()
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        rule.onNodeWithText("字幕听哪种语言？").assertDoesNotExist()
    }

    /** 映射表：状态词、语言、来源、显示方式、字号、说话人默认名和「电视」都是英文。 */
    @Test fun captionStringsMapEnglish() {
        assertEquals("Listening", res.getString(CaptionStatusText.Listening.textRes()))
        assertEquals("Paused. Tap here to resume", res.getString(CaptionStatusText.PausedResume.textRes()))
        assertEquals("Getting ready…", res.getString(CaptionStatusText.Preparing.textRes()))
        assertEquals("Microphone in use by another app. Speech recognition is temporarily unavailable",
            res.getString(CaptionStatusText.MicTaken.textRes()))
        assertEquals("The phone's microphone is off; ask a family member to check",
            res.getString(CaptionStatusText.MicMuted.textRes(), res.getString(R.string.caption_device_phone)))
        assertEquals("The tablet isn't playing any sound right now",
            res.getString(CaptionStatusText.Quiet.textRes(), res.getString(R.string.caption_device_tablet)))
        assertEquals("Speaking", res.getString(CaptionStatusText.Speaking.textRes()))

        assertEquals("Chinese", res.getString(CaptionLanguage.CHINESE.labelRes()))
        assertEquals("Japanese", res.getString(CaptionLanguage.JAPANESE.labelRes()))
        assertEquals("English", res.getString(CaptionLanguage.ENGLISH.labelRes()))

        assertEquals("Around", res.getString(CaptionSource.Mic.labelRes()))
        assertEquals("Phone sound", res.getString(CaptionSource.Playback.labelRes()))
        assertEquals("Sound playing on the phone", res.getString(R.string.caption_source_playback_choice,
            res.getString(R.string.caption_device_phone)))

        assertEquals("Continuous", res.getString(CaptionDisplay.CONTINUOUS.labelRes()))
        assertEquals("Timeline", res.getString(CaptionDisplay.TIMELINE.labelRes()))
        assertEquals("Like a chat log, one message each", res.getString(CaptionDisplay.CHAT.hintRes()))

        assertEquals(listOf("Small", "Medium", "Large", "Extra large", "Huge"),
            (0..4).map { res.getString(captionFontLabelRes(it)) })

        assertEquals("Me (typed)", res.getString(captionSpeakerNameRes(CaptionController.REPLY_SPEAKER)))
        assertEquals("Me (holding the phone)", res.getString(captionSpeakerNameRes(CaptionController.SELF_SPEAKER)))
        assertEquals("Speaker", res.getString(captionSpeakerNameRes(CaptionController.SINGLE_SPEAKER)))
        assertEquals("Person 3", res.getString(captionSpeakerNameRes(3), 3))
        assertEquals("TV", res.getString(captionTelevisionNameRes()))
    }

    /** 动作名与句数提示：句子动作条的按钮和 Toast 都按资源写。 */
    @Test fun captionActionsMapEnglish() {
        assertEquals(listOf("Copy", "Share", "Edit text", "Read aloud", "Translate", "Select", "Who said it",
            "Split here", "Join above", "Delete"), TurnAction.entries.map { res.getString(it.labelRes) })
        assertEquals("Copied 1 line", res.getQuantityString(R.plurals.caption_action_copied_many, 1, 1))
        assertEquals("Copied 3 lines", res.getQuantityString(R.plurals.caption_action_copied_many, 3, 3))
        assertEquals("Deleted 2 lines", res.getQuantityString(R.plurals.caption_action_deleted, 2, 2))
        assertEquals("2 selected", res.getQuantityString(R.plurals.caption_action_selected_count, 2, 2))
        assertEquals("Copy this line", res.getString(R.string.caption_action_copy_this))
        assertEquals("Undo", res.getString(R.string.caption_action_undo))
        assertEquals("Only: Person 2", res.getString(R.string.caption_action_only_speaker, "Person 2"))
        assertEquals("Who said the second half?", res.getString(R.string.caption_whodialog_title_second_half))
        assertEquals("Split at cursor", res.getString(R.string.caption_action_split_at_cursor))
    }

    /** 控制器的启动状态、失败原因和说话人默认名都是英文；更名与 forgetSelf 之后仍按资源说。 */
    @Test fun captionControllerMessagesAndSpeakerDefaults() {
        assertEquals("Loading the voice model…", res.getString(R.string.caption_status_loading_model))
        assertEquals("Tap “Start” in the system prompt", res.getString(R.string.caption_status_grant_capture))
        assertEquals("Keyboard dictation is in use; captions continue when you finish",
            res.getString(R.string.caption_status_dictation_hold))
        assertEquals("Can't reach the speech service", res.getString(R.string.caption_error_service_unreachable))
        assertEquals("Couldn't start the microphone", res.getString(R.string.caption_error_mic_start))
        assertEquals("Couldn't start capturing the phone's sound",
            res.getString(R.string.caption_error_capture_start, res.getString(R.string.caption_device_phone)))
        assertEquals("The speech service stopped. Tap “Restart”", res.getString(R.string.caption_error_service_lost))
        assertEquals("(TV sound)", res.getString(R.string.caption_status_tv_sound))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val names = SpeakerNames(context)
        assertEquals("Me (typed)", SpeakerUi(CaptionController.REPLY_SPEAKER, 0, names).name)
        assertEquals("Me (holding the phone)", SpeakerUi(CaptionController.SELF_SPEAKER, 3, names).name)
        assertEquals("Person 4", SpeakerUi(4, 4, names).name)

        val controller = CaptionController(context)
        val self = SpeakerUi(CaptionController.SELF_SPEAKER, 3, names)
        controller.speakers.add(self)
        controller.forgetSelf()
        assertEquals("Person 3", self.name)
        assertFalse(self.name.any { c -> c in '\u4e00'..'\u9fff' })
    }

    /** 多选条：取消、已选句数、全选都是英文。 */
    @Test fun multiSelectBarShowsEnglishResources() {
        val controller = CaptionController(ApplicationProvider.getApplicationContext<Context>())
        val line = SegmentUi(1L, 0L).apply { text = "周末回来吃饭吗？"; confirmed = true; reveal.showAll(); speakerId = 1 }
        controller.segments.add(line)
        val selection = CaptionSelection()
        val actions = CaptionActions(controller, selection)
        selection.startMulti()
        selection.ids.add(1L)
        rule.setContent { XimeTheme { CaptionSelectionBars(actions) } }
        rule.onNodeWithText("Select all").assertIsDisplayed()
        rule.onNodeWithText("1 selected").assertIsDisplayed()
        rule.onNodeWithText("Give to someone").assertIsDisplayed()
        rule.onNodeWithText("全选").assertDoesNotExist()
        rule.onNodeWithText("已选 1 句").assertDoesNotExist()
    }

    /** 「只看这个人」条：人名照原样，说明和「显示全部人」是英文。 */
    @Test fun onlySpeakerBannerShowsEnglishResources() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = CaptionController(context)
        controller.speakers.add(SpeakerUi(2, 2, SpeakerNames(context)))
        controller.showOnly(2)
        rule.setContent { XimeTheme { OnlySpeakerBanner(controller) } }
        rule.onNodeWithText("Only: Person 2").assertIsDisplayed()
        rule.onNodeWithText("Show everyone").assertIsDisplayed()
        rule.onNodeWithText("只看：第 2 个人").assertDoesNotExist()
    }

    /** 悬浮字幕的采集通知与 Toast：渠道名、说明、标题、正文和「停止」都是英文。 */
    @Test fun captionCaptureStringsAreEnglish() {
        assertEquals("Floating captions", res.getString(R.string.caption_float_short_label))
        assertEquals("Shows while floating captions listen to the phone's sound; tap “Stop” to turn it off",
            res.getString(R.string.caption_capture_channel_description))
        assertEquals("Listening to the phone's sound; words only, nothing recorded",
            res.getString(R.string.caption_capture_notification_text))
        assertEquals("Stop", res.getString(R.string.caption_action_stop))
        assertEquals("Captions can't hear without microphone access; allow it in phone settings",
            res.getString(R.string.caption_capture_mic_denied))
        assertEquals("Couldn't open the system prompt: busy", res.getString(R.string.caption_capture_dialog_failed, "busy"))
        assertEquals("Captions paused: turn on “CyIME call captions” in system accessibility to keep them in the background",
            res.getString(R.string.caption_paused_needs_call_service))
        assertEquals("Captions paused. To keep them after leaving: More → Keep showing after leaving",
            res.getString(R.string.caption_paused_background_hint))
    }

    /** 拍照识别：相机面板的提示、格式菜单、按钮和内容描述都是英文；表格模式换成「整张表格」那一句。 */
    @Test fun ocrStringsAreEnglish() {
        assertEquals("Aim the text at the center frame", res.getString(ocrHintRes(OcrHint.AimText, table = false)))
        assertEquals("Fit the whole table inside the frame", res.getString(ocrHintRes(OcrHint.AimText, table = true)))
        assertEquals("Recognition timed out; shoot again", res.getString(OcrHint.TimeoutReshoot.ocrTextRes()))
        assertEquals("No table text in the frame; move or zoom the image", res.getString(OcrHint.NoTableImage.ocrTextRes()))
        assertEquals("Can't open the camera; close it and try again", res.getString(OcrHint.CameraFailed.ocrTextRes()))
        assertEquals(listOf("Text", "Table · Markdown", "Table · CSV", "Table · space-separated"),
            listOf(null, OcrTableLayout.Format.MARKDOWN, OcrTableLayout.Format.CSV, OcrTableLayout.Format.SPACES)
                .map { res.getString(it.ocrLabelRes()) })
        assertEquals("Take photo", res.getString(R.string.settings_misc_ocr_action_shoot))
        assertEquals("Gallery", res.getString(R.string.settings_misc_ocr_action_gallery))
        assertEquals("Back to camera", res.getString(R.string.settings_misc_ocr_action_back_to_camera))
        assertEquals("Invalid frame", res.getString(R.string.settings_misc_ocr_error_invalid_frame))
    }

    /** 准备词库的通知：渠道名、说明、标题、步骤和空闲正文都是英文，步骤名与向导共用资源。 */
    @Test fun preparationNotificationIsEnglish() {
        assertEquals("Preparing the dictionary", res.getString(R.string.settings_misc_prepare_channel_name))
        assertEquals("Prepares the dictionary on first use; the notification goes away when done",
            res.getString(R.string.settings_misc_prepare_channel_description))
        assertEquals("Preparing the dictionary", res.getString(R.string.settings_misc_prepare_notification_title))
        assertEquals("The first time takes a few minutes; it keeps going when you switch apps",
            res.getString(R.string.settings_misc_prepare_notification_idle))
        assertEquals("Copying bundled dictionary files", res.getString(PreparationProgress.Step.COPY.labelRes()))
        assertEquals("Compiling dictionaries", res.getString(PreparationProgress.Step.COMPILE.labelRes()))
        assertEquals("Preparing the dictionary: step 3/3, Compiling dictionaries",
            res.getString(R.string.settings_misc_prepare_notification_step, 3, 3,
                res.getString(PreparationProgress.Step.COMPILE.labelRes())))
        assertEquals("Preparing the dictionary: step 3/3, Compiling dictionaries (1/3)",
            res.getString(R.string.settings_misc_prepare_notification_step_count, 3, 3,
                res.getString(PreparationProgress.Step.COMPILE.labelRes()), 1, 3))
    }

    /** 准备进度的步骤说明、耗时长和加载页定位行都是英文。 */
    @Test fun preparationProgressTextsAreEnglish() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Writing rime_ice.table.bin (38 MB)",
            preparationDetailText(context, PreparationProgress.Detail.WritingFile("rime_ice.table.bin", 38L * 1024 * 1024)))
        assertEquals("Copying rime_ice/41448.dict.yaml",
            preparationDetailText(context, PreparationProgress.Detail.Copying("rime_ice/41448.dict.yaml")))
        assertEquals("59 sec", preparationDurationText(context, 59))
        assertEquals("1 min 35 sec", preparationDurationText(context, 95))

        val detail = PreparationProgress.Detail.WritingFile("rime_ice.prism.bin", 3L * 1024 * 1024)
        val state = PreparationProgress.State(PreparationProgress.Step.COMPILE, detail,
            done = 1, total = 3, stepStartedAt = 10_000, lastChangeAt = 40_000)
        assertEquals("CyIME 1.16.9 · Step 3/3 Compiling dictionaries · dictionaries 1/3 · " +
            "Writing rime_ice.prism.bin (3 MB) · waited 1 min 35 sec · no change for 1 min 0 sec",
            preparationSlowReportText(context, PreparationProgress.slowReport(state, "1.16.9", 5_000, 100_000)))
        assertEquals("CyIME 1.16.9 · no progress recorded yet · waited 1 min 0 sec",
            preparationSlowReportText(context, PreparationProgress.slowReport(state, "1.16.9", 50_000, 110_000)))
    }

    /**
     * 部署失败的原因、隔空输入提示和翻译模型行（Batch 8F1）：方案名、方案 id、缺的文件名、电脑名和 MB
     * 都是参数，其余按资源写；原因、建议、空间不足各占一行。
     */
    @Test fun deployAirInputAndTranslateTextsAreEnglish() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val broken = listOf(
            BrokenSchema("wanxiang", "Wanxiang", SchemaDeployProblem.MissingArtifact("rime_ice.prism.bin")),
            BrokenSchema("t9_pinyin", "9-key", SchemaDeployProblem.NotInSchemaList),
        )
        assertEquals("These schemes didn't compile and can't be used yet: Wanxiang (wanxiang, Missing rime_ice.prism.bin); " +
            "9-key (t9_pinyin, It isn't in the deployment result). Other schemes still work.\n" +
            "Tap “Redeploy (repair)” under “Installed schemes” to retry.",
            deployFailureText(context, DeployFailure(DeployFailure.Headline.SCHEMAS_PARTIAL, broken,
                advice = DeployFailure.Advice.REDEPLOY)))
        assertEquals("Deployment failed: wanxiang (wanxiang, wanxiang.schema.yaml wasn't compiled).\n" +
            "Only 88 MB is left on the phone; compiling dictionaries may not fit. " +
            "Free up space, then tap “Redeploy (repair)” under “Installed schemes”.",
            deployFailureText(context, DeployFailure(DeployFailure.Headline.SCHEMAS_UNUSABLE,
                listOf(BrokenSchema("wanxiang", "wanxiang", SchemaDeployProblem.NotCompiled)), freeMb = 88)))
        assertEquals("Deployment failed: no input scheme is turned on",
            deployFailureText(context, DeployFailure(DeployFailure.Headline.NO_ENABLED_SCHEMA)))

        assertEquals("Air input: what you say goes to DESKTOP-AB",
            res.getString(R.string.settings_misc_air_input_target, "DESKTOP-AB"))
        assertEquals("Air input: what you say goes to the computer",
            res.getString(R.string.settings_misc_air_input_target_any))
        assertEquals("The computer isn't in a CyIME text field right now; the sentence is on the computer's " +
            "clipboard, press Ctrl+V to paste", res.getString(R.string.settings_misc_air_input_copied_unknown))
        assertEquals("Didn't reach the computer: can't reach the computer. The sentence is on the phone's clipboard",
            res.getString(R.string.settings_misc_air_input_failed, res.getString(R.string.settings_misc_air_input_unreachable)))

        assertEquals("English → Chinese: downloading 37%",
            translateModelLineText(context, TranslateModelLine.Downloading("English → Chinese", 37)))
        assertEquals("English → Chinese: not downloaded (about 52 MB)",
            translateModelLineText(context, TranslateModelLine.Missing("English → Chinese", 52)))
        assertEquals("English → Chinese: offline translation isn't available on this phone, needs 64-bit",
            translateModelLineText(context, TranslateModelLine.Unsupported("English → Chinese", "needs 64-bit")))
    }

    /** 示意图里的手势、光标和说明是英文；键面与示例词照原样。 */    @Test fun illustrationLabelsAreEnglish() {
        rule.setContent {
            XimeTheme {
                Column {
                    CornerInputIllustration(CornerInputChoice.SWIPE, reversed = false)
                    SpaceHoldChoiceIllustration(SpaceHoldAction.CURSOR)
                    KeyboardSwipeCursorLegend(true)
                    DeleteSkipsAssociationLegend(false)
                }
            }
        }
        rule.onNodeWithText("↓Swipe down", substring = true).assertExists()
        rule.onNodeWithText("↑Swipe up", substring = true).assertExists()
        rule.onNodeWithText("Hold and drag left or right").assertExists()
        rule.onNodeWithText("Cursor").assertExists()
        rule.onNodeWithText("Only the suggestion was removed").assertExists()
        rule.onNodeWithText("按住左右拖").assertDoesNotExist()
        rule.onNodeWithText("只去掉了联想词").assertDoesNotExist()
    }

    /** 手势被别的设置锁住时的 Toast，以及手写不可用的说明，都按资源写。 */
    @Test fun lockAndHandwritingMessagesAreEnglish() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val lock = InputGestureLock(InputGestureLock.Option.T9_FLICK_LETTERS, true, InputGestureLocks.T9_GLIDE_LOCK)
        assertEquals("Locked by “9-key glide typing”", localizedLockMessage(context, lock))
        assertEquals("This scheme doesn't say which language it uses; pick one under “Installed schemes” " +
            "and try handwriting again", handwritingUnavailableMessage(context, InputLanguage.UNSPECIFIED))
        assertEquals("Korean handwriting isn't supported yet; switch to Chinese first",
            handwritingUnavailableMessage(context, InputLanguage.KOREAN))
    }

    /** 键盘长按卡片、剪贴板表单与搜索、释义词典状态、方案应用结果和隔空输入失败原因（Batch 8F2）。 */
    @Test fun keyboardCardsClipboardGlossAndAirInputAreEnglish() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Forget learning", res.getString(R.string.settings_misc_ime_forget_title))
        assertEquals("Delete the learning record for “OneDrive”? Dictionary words return to their original places; " +
            "words you created are removed.", res.getString(R.string.settings_misc_ime_forget_message, "OneDrive"))
        assertEquals("Forget the handwriting learned for “好”? Built-in strokes and training samples still work.",
            res.getString(R.string.settings_misc_ime_forget_handwriting_message, "好"))
        assertEquals("Pinned at position 2", res.getString(R.string.settings_misc_ime_pinned_place, 2))
        assertEquals("Pin at position 3", res.getString(R.string.settings_misc_ime_pin_at_place, 3))
        assertEquals("Tap a character for a homophone", res.getString(R.string.settings_misc_ime_swap_char_hint))
        assertEquals("Undo", res.getString(R.string.common_action_undo))

        assertEquals("Add to “Work”", res.getString(R.string.settings_clipboard_form_title_add_to_group, "Work"))
        assertEquals("Search emoji", res.getString(R.string.settings_clipboard_search_title_emoji))
        assertEquals("Text or pinyin initials", res.getString(R.string.settings_clipboard_search_hint_text))
        assertEquals("Turn on incognito?", res.getString(R.string.settings_clipboard_incognito_confirm_title))

        assertEquals("The glossary isn't downloaded yet (about 38 MB).",
            res.getString(R.string.settings_language_gloss_missing, "38 MB"))
        assertEquals("Applied", res.getString(R.string.settings_schema_apply_applied))
        assertEquals("Not applied yet; applying automatically", res.getString(R.string.settings_schema_apply_pending))

        assertEquals("DESKTOP-AB removed the pairing; pair it again and resend",
            airInputErrorText(context, RemoteTypingError.PairingRevoked, "DESKTOP-AB"))
        assertEquals("This sentence is too long; 64 KiB at most",
            airInputErrorText(context, RemoteTypingError.TooLong, null))
        assertEquals("can't reach the computer", airInputErrorText(context, RemoteTypingError.Unreachable, null))
        assertEquals("Can't reach DESKTOP-AB", airInputErrorText(context, RemoteTypingError.Unreachable, "DESKTOP-AB"))
        assertEquals("DESKTOP-AB can't type right now (500)", airInputErrorText(context, RemoteTypingError.Refused(500), "DESKTOP-AB"))
        assertEquals("No computer takes air input (turn on phone sync and update CyIME on the computer)",
            airInputErrorText(context, RemoteTypingError.NoTarget, null))
    }

    /** OCR / 准备词库 / ImageAccess 的资源全部是英文：新增 key 全扫一遍。 */
    @Test fun everyMiscResourceIsEnglish() {
        val strings = R.string::class.java.fields
            .filter { it.name.startsWith("settings_misc_") && it.type == Int::class.javaPrimitiveType }
            .also { assertTrue("没有找到 settings_misc_ 资源", it.size > 30) }
            .map { it.name to it.getInt(null) }
        assertFalse(strings.joinToString("\n") { (name, id) -> "$name: ${res.getString(id)}" },
            strings.any { (_, id) -> res.getString(id).any { c -> c in '\u4e00'..'\u9fff' } })
    }

    /** 这一批的资源全部是英文：新增 key 全扫一遍，免得漏掉一条。 */
    @Test fun everyCaptionResourceIsEnglish() {
        val strings = R.string::class.java.fields
            .filter { it.name.startsWith("caption_") && it.type == Int::class.javaPrimitiveType }
            .also { assertTrue("没有找到字幕资源", it.size > 100) }
            .map { it.name to it.getInt(null) }
        assertFalse(strings.joinToString("\n") { (name, id) ->
            "$name: ${res.getString(id)}"
        }, strings.any { (_, id) -> res.getString(id).any { c -> c in '\u4e00'..'\u9fff' } })

        val plurals = R.plurals::class.java.fields.filter { it.name.startsWith("caption_") }
        assertTrue("没有找到字幕复数资源", plurals.isNotEmpty())
        assertFalse(plurals.joinToString("\n") { field ->
            "${field.name}: ${res.getQuantityString(field.getInt(null), 2, 2)}"
        }, plurals.any { field ->
            res.getQuantityString(field.getInt(null), 2, 2).any { c -> c in '\u4e00'..'\u9fff' }
        })
    }
}
