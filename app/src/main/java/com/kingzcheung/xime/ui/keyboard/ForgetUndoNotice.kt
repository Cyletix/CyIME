package com.kingzcheung.xime.ui.keyboard

import android.view.View
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.zIndex
import com.kingzcheung.xime.ui.theme.CyMotion
import kotlin.math.abs
import kotlinx.coroutines.launch

/** 这条提示水平方向滑走多远算「滑走」（12-11）：跟手走到这里就收起，不到就弹回原位。 */
private const val FORGET_UNDO_SWIPE_DISMISS_DP = 48

/** 收起以后浮窗先透明着留这么久再拆：直接拆，系统会拿最后一帧放退出动画，残影往候选栏上沉（同 [PreeditBubbleHost]）。 */
private const val FORGET_NOTICE_CLOSE_MS = 300L

/**
 * 长按删除候选后的一行：说删掉了什么，右边「撤销」（12-07）。按键、选字就收起，见 CandidateForgetUndo。
 * 12-11：这一行能像通知一样左右滑走，向左向右都算；滑走只收起提示，刚删的词库结果不动。
 *
 * 01-02（#1444）：浮在键盘上沿的外面，编码小签、气泡在的时候再往上让开它。以前盖在候选栏上，
 * 忘掉一个词以后看不见、也点不到别的候选，要等它自己收起。悬浮键盘转过角度时仍画在键盘里（浮窗不跟着转）。
 * [message] 为 null：没有提示。
 */
@Composable
internal fun BoxScope.KeyboardForgetUndoLayer(
    message: String?, keyTextColor: Color, keyboardBgColor: Color, onUndo: (() -> Unit)?,
    onDismiss: (() -> Unit)? = null,
) {
    var last by remember { mutableStateOf<String?>(null) }
    if (message != null) SideEffect { last = message }
    else if (last != null) LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(FORGET_NOTICE_CLOSE_MS)
        last = null
    }
    val text = message ?: last ?: return
    val hidden = message == null
    if (isFloatingRotated(LocalFloatingKeyboardRotation.current)) {
        // 手势挂在这一行上，不挂外面 matchParentSize 的 Box：那层是整块键盘的覆盖层，挂上去会吃掉下面按键的点击和滑动。
        if (!hidden) Box(Modifier.matchParentSize().then(Modifier.zIndex(21f)), contentAlignment = Alignment.TopCenter) {
            ForgetUndoRow(text, keyTextColor, keyboardBgColor, onUndo, onDismiss, Modifier.padding(8.dp))
        }
        return
    }
    val root = LocalView.current.rootView
    val density = LocalDensity.current
    val margin = with(density) { 8.dp.roundToPx() }
    // 浮窗比这一行左右各宽出这么多（屏幕放得下的话）：跟手滑走时不被浮窗的边切掉。
    val slack = with(density) { FORGET_UNDO_SWIPE_DISMISS_DP.dp.roundToPx() }
    val gap = with(density) { 4.dp.roundToPx() }
    val preeditTop = PreeditWindowTop.of(root)
    val position = remember(gap, preeditTop) { ForgetNoticePosition(gap, preeditTop) }
    // 锚点是调用处的父布局：铺满键盘的这个空 Box，只用来量，不接触摸。
    Box(Modifier.matchParentSize()) {
        ImeChildWindow(position, preeditWindowFlags(hidden), hidden) {
            Box(Modifier.layout { measurable, constraints ->
                val room = root.width.takeIf { it > 0 } ?: constraints.maxWidth
                val row = measurable.measure(Constraints(maxWidth = (room - 2 * margin).coerceAtLeast(0)))
                val width = minOf(row.width + 2 * slack, maxOf(room, row.width))
                layout(width, row.height) { row.place((width - row.width) / 2, 0) }
            }) {
                ForgetUndoRow(text, keyTextColor, keyboardBgColor, onUndo, onDismiss, Modifier.heightIn(min = 36.dp), hidden)
            }
        }
    }
}

/**
 * 提示摆在键盘上沿（有编码小签、气泡、编辑条时是它的上沿）再往上 [gap]，左右居中。
 * 上面不够高（悬浮键盘拖到屏幕顶上）就摆到键盘下面；下面也放不下才顶到窗口最上面。
 */
internal class ForgetNoticePosition(private val gap: Int, private val preeditTop: Int?) :
    PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
        layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val above = minOf(anchorBounds.top, preeditTop ?: anchorBounds.top)
        val x = anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2
        val top = above - gap - popupContentSize.height
        val below = anchorBounds.bottom + gap
        return IntOffset(
            x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),  // p0-ok: 上界至少是 0
            if (top >= 0) top else if (below + popupContentSize.height <= windowSize.height) below else 0)
    }
}

/**
 * 编码小签、气泡、编辑条浮窗现在的上沿（输入法窗口坐标），给要摆在它上面的提示用。
 * 只登记一个取数的函数：没有提示时谁也不读，打字时不多做事。[root] 只记标识，不留住窗口。
 */
internal object PreeditWindowTop {
    private class Entry(val root: Int, val top: () -> Int?)

    private var entry by mutableStateOf<Entry?>(null)

    fun of(root: View): Int? = entry?.takeIf { it.root == System.identityHashCode(root) }?.top?.invoke()

    /** 登记；返回注销用的函数，只注销自己这一份。 */
    fun register(root: View, top: () -> Int?): () -> Unit {
        val mine = Entry(System.identityHashCode(root), top)
        entry = mine
        return { if (entry === mine) entry = null }
    }
}

/** 放在小签、气泡、编辑条里：看得见时登记它的上沿，藏起来或拆掉就注销。 */
@Composable
internal fun ReportPreeditWindowTop(hidden: Boolean, top: () -> Int?) {
    val root = LocalView.current.rootView
    val current = rememberUpdatedState(top)
    if (!hidden) DisposableEffect(root) {
        val unregister = PreeditWindowTop.register(root) { current.value() }
        onDispose { unregister() }
    }
}

@Composable
private fun ForgetUndoRow(message: String, keyTextColor: Color, keyboardBgColor: Color, onUndo: (() -> Unit)?,
    onDismiss: (() -> Unit)?, modifier: Modifier,
    /** 收起以后透明的那一会儿：不挂标签，测试和读屏都当它已经没了。 */
    hidden: Boolean = false) {
    // 跟手时只改平移、不淡出（用户 12-11：滑到后半段发涩，也不要透明度）；没滑够松手弹回原位。
    val swipeScope = rememberCoroutineScope()
    val dismissOnSwipe: () -> Unit = onDismiss ?: {}
    val dismissAtPx = with(LocalDensity.current) { FORGET_UNDO_SWIPE_DISMISS_DP.dp.toPx() }
    var swipeOffsetPx by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(message) { settleJob?.cancel(); swipeOffsetPx = 0f }
    Row(modifier
        // 只改 graphicsLayer 的平移：每帧只重画，不重新测量/重新放置，也不加透明图层（12-11 用户：后半段发涩）。
        .graphicsLayer { translationX = swipeOffsetPx }
        .background(keyboardBgColor.copy(alpha = 0.95f), RoundedCornerShape(8.dp))
        .then(if (onDismiss == null) Modifier else Modifier.pointerInput(onDismiss) {
            detectHorizontalDragGestures(
                // 起滑时先停掉上一次的回弹，免得动画和跟手抢着写同一个位置。
                onDragStart = { settleJob?.cancel() },
                onDragCancel = {
                    settleJob = swipeScope.launch {
                        animate(swipeOffsetPx, 0f, animationSpec = CyMotion.move()) { value, _ -> swipeOffsetPx = value }
                    }
                },
                onDragEnd = {
                    // 滑够阈值：收回提示（和到时、按键收起同一条路，dismiss() 本身幂等）。
                    if (abs(swipeOffsetPx) >= dismissAtPx) {
                        dismissOnSwipe()
                    } else {
                        settleJob = swipeScope.launch {
                            animate(swipeOffsetPx, 0f, animationSpec = CyMotion.move()) { value, _ -> swipeOffsetPx = value }
                        }
                    }
                },
                onHorizontalDrag = { change, dragAmount ->
                    change.consume()
                    swipeOffsetPx += dragAmount
                },
            )
        })
        .padding(start = 12.dp)
        .then(if (hidden) Modifier.clearAndSetSemantics {} else Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("forget-undo")),
        verticalAlignment = Alignment.CenterVertically) {
        Text(message, color = keyTextColor, fontSize = 13.sp, maxLines = 2, modifier = Modifier.weight(1f, fill = false))
        if (onUndo != null && !hidden) TextButton(onClick = onUndo, modifier = Modifier.testTag("forget-undo-action")) {
            Text("撤销", color = keyTextColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        } else Spacer(Modifier.width(12.dp))
    }
}
