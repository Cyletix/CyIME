package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.ui.theme.KeyShapes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import com.kingzcheung.xime.keyboard.GestureAction
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 日本手机十二键：点按あ段，向左/上/右/下选择い/う/え/お段，松手提交。 */
@Composable
fun JapaneseKanaKeyboardLayout(
    onKanaAction: (JapaneseKanaAction) -> Unit,
    onKeyPress: (String) -> Unit,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    specialKeyBackgroundColor: Color,
    specialKeyTextColor: Color = keyTextColor,
    keyboardBackgroundColor: Color = Color.Transparent,
    modifier: Modifier = Modifier,
    onKeyPressDown: ((String) -> Unit)? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    keyCornerRadius: Dp = 8.dp,
    keySpacingX: Dp? = null,
    keySpacingY: Dp? = null,
    bottomPaddingDp: Int = 0,
    hasKanaInput: Boolean = false,
    isFloatingMode: Boolean = false,
    numberMode: Boolean = false,
    /** 回车键动作名（换行、发送、搜索等），与其他键盘同一来源；以前这里写死「回车」。 */
    enterKeyText: String = "回车",
    /** 有它时 !@# 按住当 Ctrl：另一根手指点回车、或从 !@# 拖到回车上松手是 Ctrl+回车（发送），同 26 键和九键。 */
    onGestureAction: ((GestureAction, String) -> Unit)? = null,
    accentColor: Color = Color.Unspecified,
) {
    // 用户 11-09：日语十二键的回车和别的键盘不一样，什么手势都没有。照九键接上同一套 Ctrl 目标。
    val ctrlTargets = remember { ShiftSlideTargets() }
    val onCtrlShortcut: ((Char) -> Unit)? = onGestureAction?.let { action ->
        { letter: Char -> action(GestureAction.COMMAND, com.kingzcheung.xime.keyboard.CtrlShortcuts.command(letter)) }
    }
    val dragSpace = LocalKeyDragSpace.current
    KeyboardKeySpacingScope(modifier, columns = 5f, verticalInset = bottomPaddingDp.dp, gridBottomMargin = 0.dp,
        policy = KeyVisualPolicy.T9, allowShrink = isFloatingMode, applyGutter = true,
        growthSpacing = keySpacingX?.value to keySpacingY?.value) { bodyModifier ->
    CompositionLocalProvider(
        LocalKeyCornerRadius provides keyCornerRadius,
        LocalKeyVisualPadding provides PaddingValues(horizontal = (keySpacingX ?: 2.dp), vertical = (keySpacingY ?: 2.dp)),
    ) {
        Box(bodyModifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()
            .onGloballyPositioned { ctrlTargets.track(it, dragSpace) }
            .background(if (LocalKeyboardInputPreferences.current.frostedGlass.enabled) Color.Transparent else keyboardBackgroundColor)
            .padding(bottom = bottomPaddingDp.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (numberMode) {
                    val utilityKey = KanaFlickKey(listOf("+", "-", "*", "/", "=").map { KanaChoice(it, it) })
                    KanaFlickButton(utilityKey,
                        { if (it is JapaneseKanaAction.Input) onKeyPress(it.romaji) }, specialKeyBackgroundColor, specialKeyTextColor,
                        Modifier.weight(1f).testTag("kana-operators"),
                        onPress = { onKeyPressDown?.invoke(utilityKey.center.romaji) },
                        shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
                } else CompositionLocalProvider(LocalKeyboardPunctuation provides null) {
                    // One 無変換 hint, triggered like the nine-key delete key's 清空 (follows the corner-swipe direction setting).
                    SwipeableKeyButton(text = "変換", onClick = { onKeyPress("japanese_convert") },
                        backgroundColor = specialKeyBackgroundColor, textColor = specialKeyTextColor,
                        modifier = Modifier.weight(1f).testTag("kana-convert"),
                        swipeText = "無変換", onSwipe = { onKeyPress("japanese_undo") },
                        followSymbolSwipeDirection = true,
                        onPress = { onKeyPressDown?.invoke("japanese_convert") },
                        shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
                }
                SwipeableIconKeyButton(icon = rememberVectorPainter(Icons.AutoMirrored.Filled.KeyboardArrowLeft),
                    onClick = { onKeyPress("japanese_left") }, onLongClick = { onKeyPressDown?.invoke("japanese_left"); onKeyPress("japanese_left") },
                    backgroundColor = specialKeyBackgroundColor, iconColor = specialKeyTextColor, modifier = Modifier.weight(1f).testTag("kana-left"),
                    onPress = { onKeyPressDown?.invoke("japanese_left") }, shadowEnabled = shadowEnabled)
                // Mode names are UI labels, not literals affected by full-/half-width input.
                CompositionLocalProvider(LocalKeyboardPunctuation provides null) {
                    KeyButton(if (numberMode) "あいう" else "123", { onKeyPress(if (numberMode) "abc" else "mode_change_number") }, specialKeyBackgroundColor, specialKeyTextColor,
                        Modifier.weight(1f).testTag("kana-number"), onPress = { onKeyPressDown?.invoke("number") }, fontSize = 16.sp, shadowEnabled = shadowEnabled)
                    if (onCtrlShortcut != null) CtrlSymbolKeyButton(text = "!@#", targets = ctrlTargets,
                        holdMillis = LocalKeyboardInputPreferences.current.symbolKeyHoldMs,
                        onOpenSymbols = { onKeyPress("symbol") }, onShortcut = onCtrlShortcut,
                        onPressDown = { onKeyPressDown?.invoke("symbol") },
                        backgroundColor = specialKeyBackgroundColor, textColor = specialKeyTextColor,
                        modifier = Modifier.weight(1f).testTag("kana-symbol"),
                        shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
                    else KeyButton("!@#", { onKeyPress("symbol") }, specialKeyBackgroundColor, specialKeyTextColor,
                        Modifier.weight(1f).testTag("kana-symbol"), fontSize = 16.sp, onPress = { onKeyPressDown?.invoke("symbol") }, shadowEnabled = shadowEnabled)
                }
            }
            Column(Modifier.weight(3f).fillMaxHeight()) {
                // 数字页同数字键盘，跟「数字位置」走（见 [numberPadRows]）；假名页不受影响。
                val digitRows = numberPadRows(LocalKeyboardInputPreferences.current.numberPadTop789)
                for (row in 0..2) Row(Modifier.weight(1f).fillMaxWidth()) {
                    for (column in 0..2) {
                        if (numberMode) {
                            val digit = digitRows[row][column]
                            KeyButton(digit, { onKeyPress(digit) }, keyBackgroundColor, keyTextColor,
                                Modifier.weight(1f).testTag("kana-digit:$digit"), onPress = { onKeyPressDown?.invoke(digit) },
                                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
                        } else {
                            val key = japaneseKanaKeys[row * 3 + column]
                            // 按住 !@# 当 Ctrl：あ…ら 九个键和九键数字键同一张表（あ 是 1，ら 是 9），用户 11-17。
                            KanaFlickButton(key, onKanaAction, keyBackgroundColor, keyTextColor,
                                Modifier.weight(1f).testTag("kana-key:${key.center.romaji}"),
                                onPress = { onKeyPressDown?.invoke(key.center.label) },
                                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                                ctrlTargets = ctrlTargets.takeIf { onCtrlShortcut != null },
                                ctrlLetter = com.kingzcheung.xime.keyboard.CtrlShortcuts.t9Letter('1' + row * 3 + column))
                        }
                    }
                }
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    if (numberMode) KeyButton(".", { onKeyPress(".") }, keyBackgroundColor, keyTextColor,
                        Modifier.weight(1f).testTag("kana-decimal"), onPress = { onKeyPressDown?.invoke(".") },
                        shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
                    // 点按照旧轮换（小字、浊音、半浊音）；左滑直接浊音、右滑直接半浊音，同方向再滑一次回清音。
                    else if (hasKanaInput) KanaFlickButton(kanaModifierKey, onKanaAction, specialKeyBackgroundColor, specialKeyTextColor,
                        Modifier.weight(1f).testTag("kana-modifier"), onPress = { onKeyPressDown?.invoke("japanese_modify") },
                        shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                        directionAction = ::kanaModifierAction,
                        face = { color, inDisc, bold -> KanaModifierFace(color, inDisc, bold) })
                    else KanaFlickButton(japaneseKanaKeys.last(), onKanaAction, keyBackgroundColor, keyTextColor,
                        Modifier.weight(1f).testTag("kana-punctuation"), onPress = { onKeyPressDown?.invoke("symbol") },
                        shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
                    if (numberMode) KeyButton("0", { onKeyPress("0") }, keyBackgroundColor, keyTextColor,
                        Modifier.weight(1f).testTag("kana-digit:0"), onPress = { onKeyPressDown?.invoke("0") },
                        shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
                    else KanaFlickButton(japaneseKanaKeys[9], onKanaAction, keyBackgroundColor, keyTextColor,
                        Modifier.weight(1f).testTag("kana-key:wa"), onPress = { onKeyPressDown?.invoke("wa") },
                        shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
                    LanguageKeyButton(icon = rememberVectorPainter(Icons.Default.Language), onClick = { onKeyPress("ime_switch") },
                        backgroundColor = specialKeyBackgroundColor, iconColor = specialKeyTextColor,
                        modifier = Modifier.weight(1f).testTag("kana-language"),
                        onPress = { onKeyPressDown?.invoke("ime_switch") }, shadowEnabled = shadowEnabled)
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                SwipeableIconKeyButton(icon = rememberVectorPainter(Icons.AutoMirrored.Filled.Backspace),
                    onClick = { if (!ctrlTargets.ctrlBackspace()) onKeyPress("delete") },
                    onLongClick = { if (!ctrlTargets.ctrlBackspace()) onKeyPress("delete") }, distanceDelete = true,
                    // 清空、撤回同九键删除键（11-05「部分页面的删除键功能缺失」）。
                    followSymbolSwipeDirection = true,
                    upFeedback = KeyFlickFeedback.DELETE, swipeUpLabel = "上滑清空",
                    downFeedback = KeyFlickFeedback.UNDO, swipeDownLabel = "下滑撤回",
                    onSwipeUp = { onKeyPress("clear_all") }, onSwipeDown = { onKeyPress("undo_clear") },
                    backgroundColor = specialKeyBackgroundColor, iconColor = specialKeyTextColor,
                    modifier = Modifier.weight(1f).testTag("kana-delete"), onPress = { onKeyPressDown?.invoke("delete") },
                    shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
                SwipeableIconKeyButton(icon = rememberVectorPainter(Icons.AutoMirrored.Filled.KeyboardArrowRight),
                    onClick = { onKeyPress("japanese_right") }, onLongClick = { onKeyPressDown?.invoke("japanese_right"); onKeyPress("japanese_right") },
                    backgroundColor = specialKeyBackgroundColor, iconColor = specialKeyTextColor, modifier = Modifier.weight(1f).testTag("kana-right"),
                    onPress = { onKeyPressDown?.invoke("japanese_right") }, shadowEnabled = shadowEnabled)
                SpaceKeyButton(onClick = { onKeyPress("space") }, backgroundColor = keyBackgroundColor,
                    textColor = keyTextColor, schemaName = "日本語", modifier = Modifier.weight(1f).testTag("kana-space"), onPress = { onKeyPressDown?.invoke("space") },
                    shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
                // 回车登记成 Ctrl 目标（同九键）：位置一定下来就登记，目标换了一份时重组再登记一次。
                val enterTargetId = remember { Any() }
                var enterBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
                DisposableEffect(ctrlTargets) { onDispose { ctrlTargets.remove(enterTargetId) } }
                SideEffect { if (enterBounds != androidx.compose.ui.geometry.Rect.Zero) ctrlTargets.putEnter(enterTargetId, enterBounds) }
                ActionKeyButton(text = heldEnterText(enterKeyText, ctrlTargets.ctrlFaces), onClick = { if (!ctrlTargets.ctrlEnter()) onKeyPress("enter") },
                    backgroundColor = specialKeyBackgroundColor, textColor = specialKeyTextColor,
                    modifier = Modifier.weight(1f).testTag("kana-enter").onGloballyPositioned {
                        enterBounds = dragSpace.bounds(it)
                        ctrlTargets.putEnter(enterTargetId, enterBounds)
                    }, onPress = { onKeyPressDown?.invoke("enter") },
                    shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
            }
        }
        if (onCtrlShortcut != null) ShiftSlideLine(ctrlTargets, { ctrlTargets.keyboardBounds.topLeft },
            accentColor, Modifier.matchParentSize())
        }
    }
    }
}

@Composable
internal fun KanaFlickButton(
    key: KanaFlickKey,
    onAction: (JapaneseKanaAction) -> Unit,
    background: Color,
    foreground: Color,
    modifier: Modifier = Modifier,
    onPress: (() -> Unit)? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    /** 按住 !@# 当 Ctrl 时这个键发 Ctrl+[ctrlLetter]（同九键数字键）；null 时不是 Ctrl 目标。 */
    ctrlTargets: ShiftSlideTargets? = null,
    ctrlLetter: Char? = null,
    /** 各方向（含点按）发什么；null 时打这个方向的假名。小゛゜键用它把左右滑换成浊音、半浊音。 */
    directionAction: ((KanaFlickDirection) -> JapaneseKanaAction)? = null,
    /** 自己画的键面（小゛゜键），键上和方向盘中间都用它（inDisc；盘里选中时 bold）；null 时写点按的假名（和方向提示）。 */
    face: (@Composable (color: Color, inDisc: Boolean, bold: Boolean) -> Unit)? = null,
) {
    val currentAction by rememberUpdatedState(onAction)
    fun actionFor(direction: KanaFlickDirection, choice: KanaChoice): JapaneseKanaAction =
        directionAction?.invoke(direction) ?: JapaneseKanaAction.Input(choice.romaji)
    val dragSpace = LocalKeyDragSpace.current
    var ctrlBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val ctrlToken = remember { Any() }
    DisposableEffect(ctrlTargets, ctrlToken) { onDispose { ctrlTargets?.remove(ctrlToken) } }
    SideEffect {
        if (ctrlLetter != null && ctrlBounds != androidx.compose.ui.geometry.Rect.Zero) ctrlTargets?.putCtrl(ctrlToken, ctrlLetter, ctrlBounds)
        else ctrlTargets?.remove(ctrlToken)
    }
    // 快捷键键面同九键：按满时限或拖出 !@# 才渐变出来，松手立刻换回。
    val ctrlFace = ctrlLetter?.takeIf { ctrlTargets?.ctrlFaces == true }
    val ctrlFade = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(ctrlFace != null) {
        if (ctrlFace != null) ctrlFade.animateTo(1f, androidx.compose.animation.core.tween(CTRL_FACE_FADE_MS))
        else ctrlFade.snapTo(0f)
    }
    val currentPress by rememberUpdatedState(onPress)
    // 松手给「按键抬起震动」，和字母键一样（用户 11-23）。
    val release = keyReleaseOrShared(null, onPress != null)
    var pressed by remember { mutableStateOf(false) }
    val pressedLook = LocalKeyboardInputPreferences.current.keyHighlightEnabled && pressed
    var flickPreview by remember { mutableStateOf<KeyFlickPreview?>(null) }
    val density = LocalDensity.current
    val suppressCursorMove = LocalSuppressCursorMove.current
    val inputPreferences = LocalKeyboardInputPreferences.current
    val frostedGlass = inputPreferences.frostedGlass
    val shadow = remember(shadowEnabled, shadowElevation, shadowShapeRadius, KeyShapes.current, density, background, frostedGlass.enabled) {
        if (shadowEnabled && !frostedGlass.enabled) Modifier.drawBehind {
            drawRoundRect(crispShadowColor(background), topLeft = Offset(0f, shadowElevation.toPx()),
                size = size, cornerRadius = CornerRadius(KeyShapes.current.radius(shadowShapeRadius).toPx()))
        } else Modifier
    }
    val textScale = inputPreferences.keyTextScale
    fun choiceAction(direction: KanaFlickDirection): (() -> Unit)? = key.choice(direction)?.let { choice ->
        { currentAction(actionFor(direction, choice)) }
    }
    // Same recognizer as the nine-key flick letters: shared distance setting, free re-aim, release decides.
    val threshold = normalizeLetterSwipeDistance(inputPreferences.fourteenLetterSwipeDp)
    val gestureActions = KeyGestureActions(
        text = key.center.label,
        // 按住 !@# 时另一根手指点这个键：发 Ctrl+字母，不打假名。
        onTap = { if (ctrlLetter == null || ctrlTargets?.ctrlTap(ctrlLetter.toString()) != true)
            currentAction(actionFor(KanaFlickDirection.TAP, key.center)) },
        onPress = { pressed = true; suppressCursorMove.value = true; currentPress?.invoke() },
        onRelease = { pressed = false; suppressCursorMove.value = false; release?.invoke() },
        onPreview = { state ->
            // Kana labels sit at the middle of each edge, not in the corner-hint positions.
            flickPreview = state.keyFlick?.let { preview -> when (preview.origin) {
                KeyFlickOrigin.TOP_END -> preview.copy(origin = KeyFlickOrigin.TOP)
                KeyFlickOrigin.BOTTOM_START -> preview.copy(origin = KeyFlickOrigin.BOTTOM)
                else -> preview
            } }
        },
        leftText = key.choice(KanaFlickDirection.LEFT)?.label, onLeft = choiceAction(KanaFlickDirection.LEFT),
        upText = key.choice(KanaFlickDirection.UP)?.label,
        onUp = choiceAction(KanaFlickDirection.UP)?.let { action -> { _: String -> action() } },
        rightText = key.choice(KanaFlickDirection.RIGHT)?.label, onRight = choiceAction(KanaFlickDirection.RIGHT),
        downText = key.choice(KanaFlickDirection.DOWN)?.label,
        onDown = choiceAction(KanaFlickDirection.DOWN)?.let { action -> { _: String -> action() } },
        horizontalThresholdDp = threshold,
        verticalThresholdDp = threshold,
        reserveHorizontalSwipe = true,
        freeDirection = true,
        inlineVerticalPreview = true,
        inlineHorizontalPreview = true,
    )
    val currentActions by rememberUpdatedState(gestureActions)
    BoxWithConstraints(
        modifier.fillMaxSize()
            .onGloballyPositioned { ctrlBounds = dragSpace.bounds(it) }
            .semantics {
                contentDescription = key.center.label
                role = Role.Button
                onClick { currentAction(actionFor(KanaFlickDirection.TAP, key.center)); true }
                customActions = KanaFlickDirection.entries.drop(1).mapNotNull { direction ->
                    key.choice(direction)?.let { choice ->
                        CustomAccessibilityAction(choice.label) { currentAction(actionFor(direction, choice)); true }
                    }
                }
            }
            .pointerInput(Unit) { detectExclusiveKeyGestures { currentActions } }
            .padding(scaledKeyVisualPadding())
            .keyGlow(Modifier.then(shadow)
            .clip(RoundedCornerShape(LocalKeyCornerRadius.current))
            .background(frostedKeyColor(
                background, foreground, frostedGlass,
                legacyStateColor = if (pressedLook) background.copy(alpha = 0.7f) else background,
                pressed = pressedLook,
                opacityScale = glassFunctionKeyScale(background),
                functionDepth = glassFunctionKeyDepth(background),
            )).keyHeldHighlight(pressedLook)),
        contentAlignment = Alignment.Center,
    ) {
        val contentScale = keyContentScale(maxWidth.value, maxHeight.value)
        val fontSp = keyLabelSizeSp(key.center.label, KeyboardKeyMetrics.LabelSize.value,
            maxWidth.value, maxHeight.value, density.fontScale, textScale)
        val disc = inputPreferences.flickDirectionDisc
        val flickFade = rememberKeyFlickFade(flickPreview.takeIf { !disc })
        val direction = flickPreview?.takeIf { it.progress >= 1f }?.let { preview ->
            when (preview.origin) {
                KeyFlickOrigin.LEFT -> KanaFlickDirection.LEFT
                KeyFlickOrigin.RIGHT -> KanaFlickDirection.RIGHT
                KeyFlickOrigin.TOP, KeyFlickOrigin.TOP_END -> KanaFlickDirection.UP
                KeyFlickOrigin.BOTTOM, KeyFlickOrigin.BOTTOM_START -> KanaFlickDirection.DOWN
            }
        } ?: KanaFlickDirection.TAP
        if (pressed && disc) KanaDirectionIndicator(direction, MaterialTheme.colorScheme.primary.copy(alpha = .6f))
        val keyWidthDp = maxWidth.value
        val keyHeightDp = maxHeight.value
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = (1f - flickFade.strongest) * (1f - if (ctrlFace != null) ctrlFade.value else 0f) },
            contentAlignment = Alignment.Center) {
        if (face != null) face(foreground, false, false)
        else if (inputPreferences.kanaDirectionHints) {
            val centerSp = keyLabelSizeSp(key.center.label, KeyboardKeyMetrics.LabelSize.value,
                keyWidthDp * .5f, keyHeightDp * .52f, density.fontScale, textScale)
            val hintSp = minOf(centerSp * .46f, (keyHeightDp - 4f).coerceAtLeast(1f) * .22f / density.fontScale)
            KanaDirectionLabels(key, foreground, centerSp, hintSp)
        } else Text(punctuationKeyLabel(key.center.label), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            color = foreground, fontSize = fontSp.sp, lineHeight = (fontSp * 1.2f).sp,
            maxLines = 1, softWrap = false, fontFamily = AppFonts.keyFontFamily)
        }
        // Default: the chosen kana grows from its side into the key, as 26-key symbols do.
        KeyFlickLabels(flickFade, foreground, keyWidthDp, keyHeightDp, 10f * contentScale, fontSp)
        if (pressed && disc) KanaFlickPreview(key, direction, background, foreground, contentScale,
            centerFace = face?.let { draw -> { color: Color, selected: Boolean -> draw(color, true, selected) } })
        // 左上角写这个键的假名（九键写数字）。
        if (ctrlFace != null) Box(Modifier.matchParentSize().graphicsLayer { alpha = ctrlFade.value }) {
            CtrlShortcutFace(ctrlFace, foreground, frostedGlass, fontSp, (10f * contentScale).sp, true, keyWidthDp,
                AppFonts.keyFontFamily, cornerLabel = key.center.label)
        }
    }
}

/**
 * 小゛゜键面：上面 ゛゜，下面小一号的 小，两行一起在键里居中。键上字号和 123、!@# 一样从 16sp 起；
 * 方向盘中间那格（[inDisc]）只有 30dp，按墨迹填满约七成（最大 24sp，和盘里别的字一样），选中时和盘里别的字一样加粗（[bold]）。
 * ゛゜ 在字体里画在字框的上半截（是要贴在假名右上角的记号），按字框排会浮在上面，所以两个都按画出来的墨迹摆
 * （Paint.getTextBounds，键盘字体、当前语言）：各自左右居中，两块墨迹上下叠起来再整体居中。换字体也一样。
 */
@Composable
private fun KanaModifierFace(color: Color, inDisc: Boolean = false, bold: Boolean = false) {
    val density = LocalDensity.current
    val textScale = LocalKeyboardInputPreferences.current.keyTextScale
    val typeface = androidx.compose.ui.platform.LocalFontFamilyResolver.current
        .resolve(AppFonts.keyFontFamily, if (bold) FontWeight.Bold else FontWeight.Normal).value as? android.graphics.Typeface
    val locales = androidx.compose.material3.LocalTextStyle.current.localeList
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cellW = with(density) { maxWidth.toPx() }
        val cellH = with(density) { maxHeight.toPx() }
        val marksPx = if (inDisc) {
            // 量一次 100px 时两行墨迹多大，再缩到这一格的七成（゛゜ 本身扁，按字数算会太小）。
            val ref = 100f
            val probe = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.typeface = typeface }
            val marksInk = android.graphics.Rect().also { probe.textSize = ref; probe.getTextBounds(KANA_MARKS, 0, KANA_MARKS.length, it) }
            val smallInk = android.graphics.Rect().also { probe.textSize = ref * KANA_SMALL_RATIO; probe.getTextBounds(KANA_SMALL, 0, KANA_SMALL.length, it) }
            val blockH = (marksInk.height() + ref * KANA_GAP_RATIO + smallInk.height()).coerceAtLeast(1f)
            val blockW = maxOf(marksInk.width(), smallInk.width()).coerceAtLeast(1).toFloat()
            minOf(ref * minOf(cellH * .7f / blockH, cellW * .8f / blockW), with(density) { 24.sp.toPx() })
        } else with(density) {
            keyLabelSizeSp(KANA_MARKS, 16f, maxWidth.value, maxHeight.value / 2f, density.fontScale, textScale).sp.toPx()
        }
        val argb = color.toArgb()
        val layout = remember(typeface, locales, marksPx, argb) {
            fun paint(sizePx: Float) = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = typeface
                textSize = sizePx
                this.color = argb
                if (locales != null) textLocales = android.os.LocaleList.forLanguageTags(locales.joinToString(",") { it.toLanguageTag() })
            }
            val marks = paint(marksPx)
            val small = paint(marksPx * KANA_SMALL_RATIO)
            val marksInk = android.graphics.Rect().also { marks.getTextBounds(KANA_MARKS, 0, KANA_MARKS.length, it) }
            val smallInk = android.graphics.Rect().also { small.getTextBounds(KANA_SMALL, 0, KANA_SMALL.length, it) }
            KanaModifierFaceLayout(marks, small, marksInk, smallInk, gapPx = marksPx * KANA_GAP_RATIO)
        }
        Canvas(Modifier.fillMaxSize()) {
            val (marks, small, marksInk, smallInk, gap) = layout
            val top = (size.height - (marksInk.height() + gap + smallInk.height())) / 2f
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawText(KANA_MARKS, (size.width - marksInk.width()) / 2f - marksInk.left,
                    top - marksInk.top, marks)
                canvas.nativeCanvas.drawText(KANA_SMALL, (size.width - smallInk.width()) / 2f - smallInk.left,
                    top + marksInk.height() + gap - smallInk.top, small)
            }
        }
    }
}

private data class KanaModifierFaceLayout(
    val marks: android.text.TextPaint, val small: android.text.TextPaint,
    val marksInk: android.graphics.Rect, val smallInk: android.graphics.Rect, val gapPx: Float,
)

private const val KANA_MARKS = "゛゜"
private const val KANA_SMALL = "小"
/** 小 比 ゛゜ 小这么多。 */
private const val KANA_SMALL_RATIO = .68f
/** 两行墨迹之间的空，按 ゛゜ 的字号算。 */
private const val KANA_GAP_RATIO = .22f
