package com.kingzcheung.xime.ocr

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.kingzcheung.xime.clipboard.ClipboardDraftSaveResult
import com.kingzcheung.xime.clipboard.ClipboardManager
import com.kingzcheung.xime.ui.keyboard.QuickSendFormArea

internal fun saveOcrDraft(context: Context, text: String): ClipboardDraftSaveResult {
    if (text.isBlank()) return ClipboardDraftSaveResult.EMPTY_TEXT
    val manager = ClipboardManager.getInstance(context)
    manager.copyToSystemClipboard(text)
    // 和别处复制同一条规矩：无痕、密码框里的字只放系统剪贴板，不记进历史。
    if (!com.kingzcheung.xime.settings.SettingsPreferences.isIncognito(context) &&
        !com.kingzcheung.xime.settings.IncognitoState.passwordField) manager.addItem(text)
    return ClipboardDraftSaveResult.ACCEPTED
}

/**
 * 拍照识字临时草稿（B08 / O01-O04）：
 * - 仅存内存，不落盘、不自动进剪贴板、不触发同步；
 * - 限时 5 分钟，仅允许在同一个安全宿主（packageName + fieldId）恢复；
 * - 取消、复制全文、插入、重拍、切换应用、密码框或无痕模式一律清空。
 */
internal object OcrTemporaryDraft {
    const val TTL_MS: Long = 5 * 60_000L

    data class Entry(
        val text: String,
        val packageName: String,
        val fieldId: Int,
        val savedAtMs: Long,
    )

    @Volatile
    private var current: Entry? = null

    @Synchronized
    fun stash(
        text: String,
        packageName: String?,
        fieldId: Int,
        secret: Boolean,
        incognito: Boolean,
        nowMs: Long = SystemClock.elapsedRealtime(),
    ) {
        if (text.isBlank() || secret || incognito || packageName.isNullOrEmpty()) {
            current = null
            return
        }
        current = Entry(text, packageName, fieldId, nowMs)
    }

    @Synchronized
    fun peek(
        packageName: String?,
        fieldId: Int,
        secret: Boolean,
        incognito: Boolean,
        nowMs: Long = SystemClock.elapsedRealtime(),
    ): String? {
        val entry = current ?: return null
        if (secret || incognito || packageName.isNullOrEmpty() ||
            entry.packageName != packageName || entry.fieldId != fieldId ||
            nowMs - entry.savedAtMs > TTL_MS || nowMs < entry.savedAtMs) {
            current = null
            return null
        }
        return entry.text
    }

    @Synchronized
    fun peekCurrent(
        incognito: Boolean,
        nowMs: Long = SystemClock.elapsedRealtime(),
    ): String? {
        val entry = current ?: return null
        if (incognito || nowMs - entry.savedAtMs > TTL_MS || nowMs < entry.savedAtMs) {
            current = null
            return null
        }
        return entry.text
    }

    @Synchronized
    fun onEditorBoundary(packageName: String?, fieldId: Int, secret: Boolean, incognito: Boolean) {
        val entry = current ?: return
        if (secret || incognito ||
            (!packageName.isNullOrEmpty() && (entry.packageName != packageName || entry.fieldId != fieldId))) {
            current = null
        }
    }

    @Synchronized
    fun clear() {
        current = null
    }
}

/**
 * 拍照识别从透明宿主（相册选图）返回原应用输入框时的待上屏队列：
 * - 仅存内存，不落盘；限时 8 秒，只上屏到发起前的同一外部应用的普通输入框；
 * - 回来时输入框还没好（没有类型、没有应用名，桌面也是这样）：先等着，不丢；
 * - 回到密码框、别的应用的输入框：这段字不再自动上屏。没上屏的都留给 [consumeIfUnconsumed]，由调用方复制并提示，不能一声不响就没了。
 */
internal object OcrPendingCommit {
    const val TTL_MS: Long = 8_000L

    data class Entry(
        val token: Long,
        val text: String,
        val expectedPackage: String?,
        val armedAtMs: Long,
        /** 回到过密码框、别的应用的输入框：不再自动上屏，免得落进接着点开的别的框。 */
        val blocked: Boolean = false,
    )

    private var nextToken: Long = 0L

    @Volatile
    private var current: Entry? = null

    @Synchronized
    fun arm(
        text: String,
        expectedPackage: String?,
        nowMs: Long = SystemClock.elapsedRealtime(),
    ): Long {
        if (text.isBlank()) {
            current = null
            return 0L
        }
        val token = ++nextToken
        current = Entry(
            token = token,
            text = text,
            expectedPackage = expectedPackage?.takeIf { it.isNotBlank() },
            armedAtMs = nowMs,
        )
        return token
    }

    @Synchronized
    fun consumeIfReady(
        packageName: String?,
        ownPackage: String,
        secret: Boolean,
        editorReady: Boolean = true,
        nowMs: Long = SystemClock.elapsedRealtime(),
    ): String? {
        val entry = current ?: return null
        // 过了时限（点完上屏马上锁屏，醒来时定时器还没轮到）：不再上屏，字留给调用方复制。
        if (nowMs - entry.armedAtMs > TTL_MS || nowMs < entry.armedAtMs) {
            current = entry.copy(blocked = true)
            return null
        }
        if (packageName == ownPackage || packageName.isNullOrBlank() || !editorReady || entry.blocked) return null
        if (secret || (entry.expectedPackage != null && entry.expectedPackage != packageName)) {
            current = entry.copy(blocked = true)
            return null
        }
        current = null
        return entry.text
    }

    @Synchronized
    fun consumeIfUnconsumed(token: Long): String? {
        val entry = current ?: return null
        if (token == 0L || entry.token != token) return null
        current = null
        return entry.text
    }

    @Synchronized
    fun clear() {
        current = null
    }
}

/**
 * 拍照识别确认与编辑表单：
 * 明确标注「复制」与「上屏」（有效宿主输入框内直接提交到正文，不碰剪贴板），
 * 选中文字时仍保留选区「全选 / 复制 / 剪切 / 粘贴」以及「重拍 / 取消」。
 */
@Composable
internal fun OcrReviewEditor(
    text: String,
    textColor: Color,
    background: Color,
    accent: Color,
    onFocus: (Boolean) -> Unit,
    onSave: (String) -> Unit,
    onCancel: () -> Unit,
    onRetake: () -> Unit,
    onInsert: ((String) -> Unit)? = null,
) {
    QuickSendFormArea(
        backgroundColor = Color.Transparent,
        textColor = textColor,
        accentColor = accent,
        isFocused = true,
        initialText = text,
        cardBgColor = background,
        onClose = { edited, _ -> onSave(edited) },
        onCancel = onCancel,
        onFocusChange = onFocus,
        onCodeFocusChange = {},
        title = null,
        showCode = false,
        onRetake = onRetake,
        saveText = "复制",
        onInsert = onInsert,
        insertText = "上屏",
    )
}
