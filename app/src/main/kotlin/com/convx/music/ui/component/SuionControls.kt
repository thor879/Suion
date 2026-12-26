/**
 * Suion, a modified version of Convx (2026)
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.convx.music.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import com.convx.music.playback.audio.SuionPulse
import com.convx.music.ui.component.backdrop.Backdrop
import com.convx.music.ui.component.backdrop.backdrops.layerBackdrop
import com.convx.music.ui.component.backdrop.backdrops.rememberBackdrop
import com.convx.music.ui.component.backdrop.backdrops.rememberCombinedBackdrop
import com.convx.music.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.convx.music.ui.component.backdrop.catalog.utils.DampedDragAnimation
import com.convx.music.ui.component.backdrop.catalog.utils.InteractiveHighlight
import com.convx.music.ui.component.backdrop.drawBackdrop
import com.convx.music.ui.component.backdrop.effects.blur
import com.convx.music.ui.component.backdrop.effects.lens
import com.convx.music.ui.component.backdrop.effects.vibrancy
import com.convx.music.ui.component.backdrop.highlight.Highlight
import com.convx.music.ui.component.backdrop.shadow.InnerShadow
import com.convx.music.ui.component.backdrop.shadow.Shadow
import com.convx.music.ui.component.floatingtabbar.FoldingTabCell
import com.convx.music.ui.component.floatingtabbar.FoldingTabGroup
import com.convx.music.ui.component.shapes.ContinuousCapsule
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

/** Clear glass over the player's artwork colours. [ink] is the colour of the glyphs on top. */
@Composable
internal fun Modifier.suionGlass(
    backdrop: Backdrop,
    shape: CornerBasedShape,
    ink: Color,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
): Modifier {
    if (!isGlassAllowed()) {
        return then(if (layerBlock != null) Modifier.graphicsLayer(layerBlock) else Modifier)
            .clip(shape)
            .background(ink.copy(alpha = 0.14f))
    }
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(3.dp.toPx())
            lens(14.dp.toPx(), 22.dp.toPx(), depthEffect = true)
        },
        highlight = { Highlight.Default },
        shadow = { Shadow(radius = 16.dp, color = Color.Black.copy(alpha = 0.12f)) },
        layerBlock = layerBlock,
        onDrawSurface = { drawRect(ink.copy(alpha = 0.1f)) },
    )
}

/** Round glass button that stretches towards the finger and lights up under it. */
@Composable
internal fun SuionGlassButton(
    onClick: () -> Unit,
    size: Dp,
    ink: Color,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    reactsToBass: Boolean = false,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val touch = remember(scope) { InteractiveHighlight(animationScope = scope) }
    val stretch: GraphicsLayerScope.() -> Unit = remember(touch, reactsToBass) {
        val follow = elasticStretchLayerBlock(touch)
        val block: GraphicsLayerScope.() -> Unit = {
            follow()
            if (reactsToBass) {
                val swell = 1f + 0.05f * SuionPulse.bass
                scaleX *= swell
                scaleY *= swell
            }
        }
        block
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .suionGlass(backdrop, CircleShape, ink, stretch)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .then(if (enabled) touch.modifier.then(touch.gestureModifier) else Modifier),
    ) {
        Box(Modifier.alpha(if (enabled) 1f else 0.35f), contentAlignment = Alignment.Center, content = content)
    }
}

/**
 * Slider with a glass thumb. The thumb rests as a small solid pill; while held it opens into a
 * lens that magnifies the track. It can be dragged from anywhere on the track, and a tap jumps.
 */
@Composable
internal fun SuionSlider(
    value: () -> Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    ink: Color,
    backdrop: Backdrop,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val change by rememberUpdatedState(onValueChange)
    val finish by rememberUpdatedState(onValueChangeFinished)
    val current by rememberUpdatedState(value)
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    var held by remember { mutableStateOf(false) }
    val thumb = remember(scope) {
        DampedDragAnimation(
            animationScope = scope,
            initialValue = current().fastCoerceIn(0f, 1f),
            valueRange = 0f..1f,
            visibilityThreshold = 0.0005f,
            initialScale = 1f,
            pressedScale = 1.5f,
            onDragStarted = {},
            onDragStopped = {},
            onDrag = { _, _ -> },
        )
    }
    LaunchedEffect(thumb) {
        snapshotFlow { current() }.collectLatest { if (!held) thumb.snapValue(it) }
    }

    val track = rememberLayerBackdrop()
    val magnifiedTrack = rememberBackdrop(track) { drawTrack ->
        val open = thumb.pressProgress
        scale(lerp(2f / 3f, 1f, open), lerp(0f, 1f, open)) { drawTrack() }
    }
    val behindThumb = rememberCombinedBackdrop(backdrop, magnifiedTrack)

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .semantics {
                contentDescription = label
                val shown = (current().fastCoerceIn(0f, 1f) * 100).roundToInt() / 100f
                progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
                if (enabled) {
                    setProgress { target ->
                        change(target.coerceIn(0f, 1f))
                        finish()
                        true
                    }
                }
            }
            .pointerInput(enabled, direction, thumb) {
                if (!enabled) return@pointerInput
                val travel = { (size.width - ThumbWidth.toPx()).coerceAtLeast(1f) }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    thumb.press()
                    try {
                        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { event, _ -> event.consume() }
                        if (drag != null) {
                            held = true
                            var position = current().coerceIn(0f, 1f)
                            horizontalDrag(drag.id) { event ->
                                position = (position + event.positionChange().x * direction / travel()).coerceIn(0f, 1f)
                                thumb.updateValue(position)
                                change(position)
                                event.consume()
                            }
                            finish()
                        } else {
                            val up = currentEvent.changes.firstOrNull { it.id == down.id }
                            if (up != null && !up.pressed && !up.isConsumed) {
                                val x = if (direction > 0f) up.position.x else size.width - up.position.x
                                change(((x - ThumbWidth.toPx() / 2f) / travel()).coerceIn(0f, 1f))
                                finish()
                            }
                        }
                    } finally {
                        held = false
                        thumb.release()
                    }
                }
            },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(24.dp)
                .layerBackdrop(track)
                .drawBehind {
                    val height = lerp(6.dp.toPx(), 8.dp.toPx(), thumb.pressProgress)
                    val top = (size.height - height) / 2f
                    val radius = CornerRadius(height / 2f)
                    val thumbWidth = ThumbWidth.toPx()
                    val filled = thumbWidth / 2f + (size.width - thumbWidth) * thumb.progress
                    drawRoundRect(ink.copy(alpha = 0.22f), Offset(0f, top), Size(size.width, height), radius)
                    drawRoundRect(
                        ink.copy(alpha = 0.92f),
                        Offset(if (direction > 0f) 0f else size.width - filled, top),
                        Size(filled, height),
                        radius,
                    )
                },
        )
        Box(
            // The full-width layer carries the thumb, so its travel is known without measuring.
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationX = (size.width - ThumbWidth.toPx()) * thumb.progress * direction
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val settle: GraphicsLayerScope.() -> Unit = {
                val velocity = thumb.velocity / 10f
                scaleX = thumb.scaleX / (1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f))
                scaleY = thumb.scaleY * (1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f))
            }
            if (isGlassAllowed()) {
                Box(
                    Modifier
                        .size(ThumbWidth, ThumbHeight)
                        .drawBackdrop(
                            backdrop = behindThumb,
                            shape = { ContinuousCapsule },
                            effects = {
                                val open = thumb.pressProgress
                                blur(6.dp.toPx() * (1f - open.fastCoerceIn(0f, 1f)))
                                lens(8.dp.toPx() * open, 12.dp.toPx() * open, chromaticAberration = true)
                            },
                            highlight = { Highlight.Default.copy(alpha = thumb.pressProgress.fastCoerceIn(0f, 1f)) },
                            shadow = { Shadow(radius = 6.dp, color = Color.Black.copy(alpha = 0.18f)) },
                            innerShadow = {
                                val open = thumb.pressProgress.fastCoerceIn(0f, 1f)
                                InnerShadow(radius = 4.dp * open, alpha = open)
                            },
                            layerBlock = settle,
                            onDrawSurface = {
                                drawRect(Color.White.copy(alpha = 1f - 0.94f * thumb.pressProgress.fastCoerceIn(0f, 1f)))
                            },
                        ),
                )
            } else {
                Box(
                    Modifier
                        .size(ThumbWidth, ThumbHeight)
                        .graphicsLayer(settle)
                        .background(Color.White, CircleShape),
                )
            }
        }
    }
}

/** Glass capsule with a draggable slot, used to switch between the player's pages. */
@Composable
internal fun SuionPageBar(
    selected: Int,
    onSelect: (Int) -> Unit,
    ink: Color,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    height: Dp = 56.dp,
    pages: List<@Composable (Color) -> Unit>,
) {
    val surface = rememberLayerBackdrop()
    val selectedPage = rememberUpdatedState(selected)
    Box(modifier.height(height)) {
        Box(
            Modifier
                .matchParentSize()
                .layerBackdrop(surface)
                .suionGlass(backdrop, CircleShape, ink),
        )
        FoldingTabGroup(
            selectedTabIndex = { selectedPage.value },
            onTabSelected = onSelect,
            backdrop = backdrop,
            surfaceBackdrop = surface,
            tabsCount = pages.size,
            accentColor = ink,
            // Fades out while the slot opens into a lens.
            containerColor = ink.copy(alpha = 0.16f),
            height = height,
        ) {
            pages.forEachIndexed { index, glyph ->
                FoldingTabCell(onClick = { onSelect(index) }, onLongClick = null) {
                    glyph(ink.copy(alpha = 0.72f))
                }
            }
        }
    }
}

private val ThumbWidth = 34.dp
private val ThumbHeight = 22.dp
