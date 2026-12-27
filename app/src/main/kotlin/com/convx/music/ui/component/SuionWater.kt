/**
 * Suion, a modified version of Convx (2026)
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.convx.music.ui.component

import android.content.res.Resources
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.convx.music.R
import com.convx.music.designsystem.ConvxDesignTokens
import com.convx.music.ui.ios.foundation.IosTheme
import kotlin.math.max
import kotlin.math.roundToInt

private val DeepWater = ConvxDesignTokens.Colors.Background
private val ShallowWater = ConvxDesignTokens.Colors.BackgroundLight

/**
 * Page background. The two theme base colours are drawn as water; every other colour
 * (artwork tints, a colour the user picked, pure black) stays the flat fill it was.
 */
@Composable
fun Modifier.suionWater(base: Color): Modifier {
    val picture = when (base) {
        DeepWater -> R.drawable.suion_water_dark
        ShallowWater -> R.drawable.suion_water_light
        else -> return background(base)
    }
    val water = WaterPictures.get(LocalResources.current, picture)
    return drawBehind {
        // Fill the page, anchored to the top where the light comes in.
        val scale = max(size.width / water.width, size.height / water.height)
        val width = (water.width * scale).roundToInt()
        drawImage(
            image = water,
            dstOffset = IntOffset(((size.width - width) / 2f).roundToInt(), 0),
            dstSize = IntSize(width, (water.height * scale).roundToInt()),
            filterQuality = FilterQuality.Low,
        )
    }
}

/** What a strip along the top edge has to blend into: the water is lighter there than its base. */
fun suionTop(base: Color): Color = when (base) {
    DeepWater -> Color(0xFF0B4766)
    ShallowWater -> Color(0xFFD9F2FC)
    else -> base
}

/** Card on the water: lets the light through and catches it along the upper edge. */
@Composable
fun Modifier.suionPane(shape: Shape): Modifier {
    val card = IosTheme.colors.secondarySystemGroupedBackground
    val edge = if (IosTheme.colors.isDark) 0.24f else 0.9f
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val fill = Brush.verticalGradient(listOf(card.copy(alpha = 0.78f), card.copy(alpha = 0.6f)))
        val rim = Brush.verticalGradient(listOf(Color.White.copy(alpha = edge), Color.White.copy(alpha = edge * 0.2f)))
        val stroke = Stroke(1.dp.toPx())
        onDrawBehind {
            drawOutline(outline, fill)
            drawOutline(outline, rim, style = stroke)
        }
    }
}

/** The polished highlight of a glass button: bright cap, soft light collecting at the bottom. */
fun Modifier.aeroGloss(shape: Shape, strength: Float = 1f): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val body = Path().apply { addOutline(outline) }
    val cap = Path().apply {
        lineTo(size.width, 0f)
        lineTo(size.width, size.height * 0.42f)
        quadraticTo(size.width / 2f, size.height * 0.56f, 0f, size.height * 0.42f)
        close()
    }
    val shine = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.5f * strength), Color.White.copy(alpha = 0.1f * strength)),
        endY = size.height * 0.52f,
    )
    val glow = Brush.radialGradient(
        listOf(Color.White.copy(alpha = 0.38f * strength), Color.Transparent),
        center = Offset(size.width / 2f, size.height * 1.05f),
        radius = max(size.width * 0.62f, size.height * 0.55f),
    )
    val rim = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.6f * strength), Color.White.copy(alpha = 0.1f * strength)))
    val stroke = Stroke(1.dp.toPx())
    onDrawBehind {
        clipPath(body) {
            drawRect(glow)
            drawPath(cap, shine)
        }
        drawOutline(outline, rim, style = stroke)
    }
}

/** Every page shares one decoded picture per theme. */
private object WaterPictures {
    private val loaded = mutableMapOf<Int, ImageBitmap>()

    @Synchronized
    fun get(resources: Resources, @DrawableRes id: Int): ImageBitmap = loaded.getOrPut(id) {
        BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false }).asImageBitmap()
    }
}
