package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import com.kingzcheung.xime.ui.theme.BackgroundImageSlot
import com.kingzcheung.xime.ui.theme.BackgroundMotionPath
import com.kingzcheung.xime.ui.theme.KeyboardBackgroundMotion
import com.kingzcheung.xime.ui.theme.LocalGlassTopFeather
import com.kingzcheung.xime.ui.theme.LocalKeyboardBackdropBottomExtensionDp
import com.kingzcheung.xime.ui.theme.liveWindowPosition
import com.kingzcheung.xime.ui.theme.maskTopFeather

/**
 * 动态背景时键盘本体的背景图：放在键盘内容最底下的一层，图由 [slot] 提供（keyboardBackground 在原来的位置不再画图）。
 *
 * 每帧只在 graphicsLayer 块里读 [motion] 改这层的缩放和位移，不重组、不重画：按键、候选、键盘自己的底色都不动，
 * 渲染线程把这层的图按新的位置合成一遍。外面一层不跟着变形，负责裁边、分体中缝挖空和玻璃的柔化上沿，
 * 和原来画在键盘本体上的效果一样。
 */
@Composable
internal fun BoxScope.KeyboardBackgroundMotionLayer(
    slot: BackgroundImageSlot,
    motion: KeyboardBackgroundMotion,
    splitGap: SplitKeyboardGap?,
    glass: Boolean,
    /** 悬浮键盘：往下多画到拖动条底，见 [FloatingBackgroundBleed]。 */
    bleedPx: Int = 0,
) {
    val view = LocalView.current
    val root = view.rootView
    val feather = LocalGlassTopFeather.current?.takeIf { glass && it.windowRoot === root }
    val windowLoc = remember { IntArray(2) }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    val featherActive = feather?.top?.value != null
    // 图往下接着铺到导航条底（keyboardBackgroundBelowCard），缩放要绕着整张图的中心：只绕键盘这一截的中心，放大时接缝上下错开。
    val stripPx = with(LocalDensity.current) { LocalKeyboardBackdropBottomExtensionDp.current.toPx() }.coerceAtLeast(0f)
    Box(
        Modifier.matchParentSize()
            .bleedBottomOut(bleedPx)
            .onGloballyPositioned { rootOrigin = it.positionInRoot() }
            .clipToBounds()
            .graphicsLayer {
                compositingStrategy = if (featherActive) androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                    else androidx.compose.ui.graphics.CompositingStrategy.Auto
            }
            .drawWithContent {
                drawContent()
                val featherTop = feather?.localTop(view, rootOrigin.y, windowLoc)
                if (featherTop != null) maskTopFeather(featherTop, feather.heightPx)
                // 与 splitGapCutout 一样清掉中缝；那边清的是图层下面的底色，这里清图层画上来的图。
                val origin = view.liveWindowPosition(rootOrigin, windowLoc)
                splitGap?.cutout(origin.y + size.height)?.let { cutout ->
                    cutout.translate(Offset(-origin.x, -origin.y))
                    drawPath(cutout, Color.Transparent, blendMode = BlendMode.Clear)
                }
            }
    ) {
        // 换图时旧图垫在下面，新图在自己的一层里淡入；淡完旧图就丢掉。两层各用各的样子：轮播换图时旧图停在走到头的
        // 地方，不跟着新图回到开头（#1417）；换主题等别的换图照旧一起动。
        // 始终保留底层节点在绘制阶段读 previousDraw：SideEffect 同步置 previousDraw 与 fade=0f 时，
        // 当帧即可画出旧图，不再出现「新图 alpha=0 且旧图节点尚未入树」的整帧空白闪白。
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    val pose = if (motion.slideFade < 1f) motion.outgoingPose else motion.transform
                    applyMotionPose(pose, slot.previousFrame() ?: Rect(0f, 0f, size.width, size.height + stripPx))
                }
                .drawBehind { slot.previousDraw?.invoke(this) }
        )
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    // 新图还没到手（没赶上换图）：旧图接着停住，不套新图的样子。
                    val waiting = motion.slideFade < 1f && slot.key != motion.slideSource
                    applyMotionPose(if (waiting) motion.outgoingPose else motion.transform, slot.frame() ?: Rect(0f, 0f, size.width, size.height + stripPx))
                    alpha = when {
                        slot.previousDraw == null -> 1f
                        motion.slideFade < 1f -> motion.slideFade
                        else -> slot.fade.floatValue
                    }
                }
                .drawBehind { slot.draw?.invoke(this) }
        )
        // 放大、缩小走到头后渐变回起点：起点的样子在这一层淡入（平时不透明度 0，渲染线程直接跳过不画）。
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    val t = motion.transform
                    val pose = t.fadeTo
                    alpha = if (pose == null) 0f else t.fadeAlpha.coerceIn(0f, 1f)
                    applyMotionPose(pose ?: t, slot.frame() ?: Rect(0f, 0f, size.width, size.height + stripPx))
                }
                .drawBehind { slot.draw?.invoke(this) }
        )
    }
    val fadeToken = slot.fadeToken
    val clock by rememberUpdatedState(motion)
    LaunchedEffect(fadeToken) {
        if (slot.previousDraw == null) return@LaunchedEffect
        if (clock.slideFade < 1f) {
            // 轮播换图：淡入跟着共用的钟走，和导航条、两侧留空同一帧；钟停住（面板盖住、收起键盘）时也一起停。
            slot.fade.floatValue = 1f
            snapshotFlow { clock.slideFade }.first { it >= 1f }
        }
        if (slot.fade.floatValue >= 1f) { slot.previousDraw = null; return@LaunchedEffect }
        val start = withFrameMillis { it }
        while (true) {
            delay(BackgroundMotionPath.FRAME_INTERVAL_MS - 10)
            val progress = ((withFrameMillis { it } - start).toFloat() / SLIDE_FADE_MS).coerceIn(0f, 1f)
            slot.fade.floatValue = progress
            if (progress >= 1f) break
        }
        slot.previousDraw = null
    }
}

private fun androidx.compose.ui.graphics.GraphicsLayerScope.applyMotionPose(
    pose: com.kingzcheung.xime.ui.theme.BackgroundMotionTransform, frame: Rect,
) {
    scaleX = pose.scale
    scaleY = pose.scale
    translationX = pose.shiftX * frame.width
    translationY = pose.shiftY * frame.height
    transformOrigin = TransformOrigin(
        if (size.width > 0f) frame.center.x / size.width else .5f,
        if (size.height > 0f) frame.center.y / size.height else .5f,
    )
}

/** 换主题等不跟着轮播的钟换图时的淡入时长。 */
private const val SLIDE_FADE_MS = 800f
