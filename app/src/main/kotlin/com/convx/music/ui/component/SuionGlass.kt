/**
 * Suion, a modified version of Convx (2026)
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.convx.music.ui.component

import android.animation.ValueAnimator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.convx.music.LocalPlayerConnection
import com.convx.music.playback.audio.SuionPulse

/** Feeds [SuionPulse] once per frame while music plays. Place it once, next to the glass bar. */
@Composable
fun SuionPulseDriver() {
    val connection = LocalPlayerConnection.current ?: return
    val playing by connection.isPlaying.collectAsStateWithLifecycle()
    LaunchedEffect(playing) {
        val animate = playing && ValueAnimator.areAnimatorsEnabled()
        do {
            withFrameNanos { SuionPulse.advance(System.nanoTime(), animate) }
        } while (animate || SuionPulse.bass > 0f || SuionPulse.treble > 0f)
    }
}

/** Swells slightly with the bass. Apply before the glass, so the whole surface moves. */
fun Modifier.suionSwell(): Modifier = graphicsLayer {
    val bass = SuionPulse.bass
    scaleX = 1f + 0.012f * bass
    scaleY = 1f + 0.035f * bass
}

/** Bass glows up from below, treble sparkles along the rim. Apply after the glass. */
fun Modifier.suionShine(shape: Shape, tint: Color): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val glow = Brush.verticalGradient(
        listOf(Color.Transparent, tint.copy(alpha = 0.34f)),
        startY = size.height * 0.25f,
        endY = size.height,
    )
    val rim = Brush.linearGradient(
        0f to Color.White,
        0.3f to Color.White.copy(alpha = 0.1f),
        0.5f to tint,
        0.7f to Color.White.copy(alpha = 0.1f),
        1f to Color.White,
        start = Offset.Zero,
        end = Offset(size.width, size.height),
    )
    val stroke = Stroke(1.5.dp.toPx())
    onDrawWithContent {
        val bass = SuionPulse.bass
        val treble = SuionPulse.treble
        if (bass > 0f) drawOutline(outline, glow, alpha = bass)
        drawContent()
        if (treble > 0f) drawOutline(outline, rim, alpha = treble * 0.8f, style = stroke, blendMode = BlendMode.Plus)
    }
}
