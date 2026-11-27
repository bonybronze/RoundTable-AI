package com.ui.common.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** 全站建筑感圆角体系：利落的方圆比例，取代臃肿的软糖大圆角。 */
val UIRadiusCard = 20.dp
val UIRadiusSheet = 24.dp
val UIRadiusBubble = 18.dp
val UIRadiusBubbleTail = 5.dp
val UIRadiusControl = 12.dp
val UIRadiusTab = 12.dp

/** 宣纸 / 曜石 / 星辰玻璃层与结构描边。 */
val UIGlassBar: Color
    @Composable @ReadOnlyComposable get() = when {
        UIIsStarryTheme -> Color(0xED070D1E)
        UIIsDarkTheme -> Color(0xF5171310)
        else -> Color(0xF7FAF6EE)
    }
val UIGlassSurface: Color
    @Composable @ReadOnlyComposable get() = when {
        UIIsStarryTheme -> Color(0xCC131D38)
        UIIsDarkTheme -> Color(0xFF251F1A)
        else -> Color(0xFFF1ECE1)
    }
val UIGlassSurfaceStrong: Color
    @Composable @ReadOnlyComposable get() = when {
        UIIsStarryTheme -> Color(0xDB0E162B)
        UIIsDarkTheme -> Color(0xFF1D1815)
        else -> Color(0xFFFFFDF9)
    }
val UIGlassStroke: Color
    @Composable @ReadOnlyComposable get() = when {
        UIIsStarryTheme -> Color(0x3D56CCF2)
        UIIsDarkTheme -> Color(0x2BF5E8D8)
        else -> Color(0x21241C14)
    }
val UIGlassHighlight: Color
    @Composable @ReadOnlyComposable get() = when {
        UIIsStarryTheme -> Color(0x337DD3FC)
        UIIsDarkTheme -> Color(0x24F5E8D8)
        else -> Color(0xCCFFFDF9)
    }

/** 输入框与内嵌区域底色。 */
val UIFieldFill: Color
    @Composable @ReadOnlyComposable get() = when {
        UIIsStarryTheme -> Color(0x1E60A5FA)
        UIIsDarkTheme -> Color(0x16F5E8D8)
        else -> Color(0x0E241C14)
    }

/** 输入条的基准高度：输入框和发送按钮严格等高对齐。 */
val UIComposerHeight = 42.dp

val UIShadowSoft: Color
    @Composable @ReadOnlyComposable get() = when {
        UIIsStarryTheme -> Color(0x70020617)
        UIIsDarkTheme -> Color(0x52000000)
        else -> Color(0x161F170F)
    }
val UISeparator: Color
    @Composable @ReadOnlyComposable get() = when {
        UIIsStarryTheme -> Color(0x2B56CCF2)
        UIIsDarkTheme -> Color(0x1CF5E8D8)
        else -> Color(0x14241C14)
    }

val UIGradientTop: Color
    @Composable @ReadOnlyComposable get() = when {
        UIIsStarryTheme -> Color(0xFF070C1D)
        UIIsDarkTheme -> Color(0xFF151210)
        else -> Color(0xFFF8F5EE)
    }
val UIGradientMid: Color
    @Composable @ReadOnlyComposable get() = when {
        UIIsStarryTheme -> Color(0xFF091229)
        UIIsDarkTheme -> Color(0xFF110E0C)
        else -> Color(0xFFF4EFE6)
    }
val UIGradientBottom: Color
    @Composable @ReadOnlyComposable get() = when {
        UIIsStarryTheme -> Color(0xFF040712)
        UIIsDarkTheme -> Color(0xFF0C0A08)
        else -> Color(0xFFECE5D8)
    }

/** 光晕投影与微光（星辰模式下转为量子青与极光紫微光）。 */
val UIBlobBlue: Color
    @Composable @ReadOnlyComposable get() = when {
        UIIsStarryTheme -> Color(0x4522D3EE)
        UIIsDarkTheme -> Color(0x24E06B47)
        else -> Color(0x30C84B2A)
    }
val UIBlobViolet: Color
    @Composable @ReadOnlyComposable get() = when {
        UIIsStarryTheme -> Color(0x2EA78BFA)
        UIIsDarkTheme -> Color(0x1CE5B869)
        else -> Color(0x1FD4953B)
    }
private val UIWarmWash = Color(0x18D87B56)
private val UIAmberWash = Color(0x14D4A048)

/** 用户气泡渐变。 */
val UIBubbleUserBrush: Brush
    @Composable @ReadOnlyComposable get() = when {
        UIIsStarryTheme -> Brush.linearGradient(listOf(Color(0xFF1D4ED8), Color(0xFF0E7490)))
        UIIsDarkTheme -> Brush.linearGradient(listOf(Color(0xFFB44324), Color(0xFF8C2F16)))
        else -> Brush.linearGradient(listOf(Color(0xFF28231E), Color(0xFF191512)))
    }

/** 主按钮渐变：宣纸/曜石为朱砂暖陶，星辰科技为量子青到钴蓝脉冲渐变。 */
val UIActionBrush: Brush
    @Composable @ReadOnlyComposable get() = if (UIIsStarryTheme) {
        Brush.linearGradient(listOf(Color(0xFF22D3EE), Color(0xFF3B82F6)))
    } else {
        Brush.linearGradient(listOf(Color(0xFFD65836), Color(0xFFB83E1E)))
    }

/** Hero / 暗色锚点卡渐变。 */
val UIHeroBrush: Brush
    @Composable @ReadOnlyComposable get() = when {
        UIIsStarryTheme -> Brush.linearGradient(listOf(Color(0xFF091228), Color(0xFF102042), Color(0xFF172C59)))
        UIIsDarkTheme -> Brush.linearGradient(listOf(Color(0xFF211C18), Color(0xFF2C241E), Color(0xFF382C23)))
        else -> Brush.linearGradient(listOf(Color(0xFF191613), Color(0xFF251F1A), Color(0xFF2E241D)))
    }

/** 狼人杀特色入口渐变。 */
val UIWerewolfHeroBrush: Brush
    @Composable @ReadOnlyComposable get() = if (UIIsStarryTheme) {
        Brush.linearGradient(listOf(Color(0xFF0B132B), Color(0xFF1B1942), Color(0xFF2E1E59)))
    } else {
        Brush.linearGradient(listOf(Color(0xFF151110), Color(0xFF2A1614), Color(0xFF4A1D18)))
    }

private data class StarSpec(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val phase: Float,
    val baseAlpha: Float,
    val color: Color,
    val sparkle: Boolean = false,
)

private val StarFieldSpecs: List<StarSpec> = buildList {
    val palette = listOf(
        Color(0xFFFFFFFF),
        Color(0xFFCFFAFE),
        Color(0xFF93C5FD),
        Color(0xFFDDD6FE),
    )
    var seed = 0x5A3E912BL
    repeat(62) { index ->
        seed = (seed * 6364136223846793005L + 1442695040888963407L)
        val rx = (((seed ushr 16) and 0xFFFFL) / 65535f)
        seed = (seed * 6364136223846793005L + 1442695040888963407L)
        val ry = (((seed ushr 16) and 0xFFFFL) / 65535f)
        seed = (seed * 6364136223846793005L + 1442695040888963407L)
        val phase = (((seed ushr 16) and 0xFFFFL) / 65535f) * (2f * PI.toFloat())
        val isSparkle = index % 12 == 3 && ry < 0.72f
        val radiusDp = when {
            isSparkle -> 3.0f
            index % 5 == 0 -> 1.55f
            index % 2 == 0 -> 1.05f
            else -> 0.75f
        }
        val baseAlpha = when {
            isSparkle -> 0.85f
            index % 5 == 0 -> 0.78f
            else -> 0.48f
        }
        add(
            StarSpec(
                x = 0.03f + rx * 0.94f,
                y = 0.02f + ry * 0.94f,
                radiusDp = radiusDp,
                phase = phase,
                baseAlpha = baseAlpha,
                color = palette[index % palette.size],
                sparkle = isSparkle,
            )
        )
    }
}

private fun DrawScope.drawFourPointStar(center: Offset, radius: Float, color: Color, alpha: Float) {
    val inner = radius * 0.22f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = alpha * 0.36f), Color.Transparent),
            center = center,
            radius = radius * 2.4f
        ),
        radius = radius * 2.4f,
        center = center
    )
    drawPath(path = path, color = color.copy(alpha = alpha))
}

@Composable
private fun StarrySkyCanvas() {
    val transition = rememberInfiniteTransition(label = "starrySky")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "starTwinkle"
    )
    Canvas(modifier = Modifier.fillMaxSize()) {
        // 顶部星云光晕与浅科技轨道弧线
        val orbitCenter = Offset(size.width * 0.62f, size.height * 0.14f)
        val orbitRadius = size.width * 0.42f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x1C22D3EE), Color(0x0D3B82F6), Color.Transparent),
                center = orbitCenter,
                radius = size.width * 0.72f
            ),
            radius = size.width * 0.72f,
            center = orbitCenter
        )
        drawCircle(
            color = Color(0x1856CCF2),
            radius = orbitRadius,
            center = orbitCenter,
            style = Stroke(width = 0.9.dp.toPx())
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x1A8B5CF6), Color.Transparent),
                center = Offset(size.width * 0.12f, size.height * 0.84f),
                radius = size.width * 0.68f
            ),
            radius = size.width * 0.68f,
            center = Offset(size.width * 0.12f, size.height * 0.84f)
        )

        StarFieldSpecs.forEach { star ->
            val twinkle = 0.42f + 0.58f * (0.5f + 0.5f * sin(phase + star.phase))
            val alpha = (star.baseAlpha * twinkle).coerceIn(0.12f, 0.96f)
            val center = Offset(size.width * star.x, size.height * star.y)
            val radiusPx = star.radiusDp.dp.toPx()
            if (star.sparkle) {
                drawFourPointStar(center, radiusPx * 1.45f, star.color, alpha)
            } else {
                if (star.radiusDp >= 1.4f) {
                    drawCircle(
                        color = star.color.copy(alpha = alpha * 0.24f),
                        radius = radiusPx * 2.3f,
                        center = center
                    )
                }
                drawCircle(
                    color = star.color.copy(alpha = alpha),
                    radius = radiusPx,
                    center = center
                )
            }
        }
    }
}

/**
 * 全局宣纸暖陶 / 曜石暗夜 / 星辰科技画布。
 */
@Composable
fun UIGradientBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val top = UIGradientTop
    val mid = UIGradientMid
    val bottom = UIGradientBottom
    val starry = UIIsStarryTheme
    val warmWash = if (UIIsDarkTheme) Color(0x18D87B56) else UIWarmWash
    val amberWash = if (UIIsDarkTheme) Color(0x14E5B869) else UIAmberWash
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(top, mid, bottom)))
            .then(
                if (starry) {
                    Modifier
                } else {
                    Modifier.drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(warmWash, Color.Transparent),
                                center = Offset(size.width * 0.92f, size.height * 0.06f),
                                radius = size.width * 0.72f
                            ),
                            radius = size.width * 0.72f,
                            center = Offset(size.width * 0.92f, size.height * 0.06f)
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(amberWash, Color.Transparent),
                                center = Offset(size.width * 0.08f, size.height * 0.94f),
                                radius = size.width * 0.65f
                            ),
                            radius = size.width * 0.65f,
                            center = Offset(size.width * 0.08f, size.height * 0.94f)
                        )
                    }
                }
            )
    ) {
        if (starry) {
            StarrySkyCanvas()
        }
        Box(modifier = modifier.fillMaxSize()) {
            content()
        }
    }
}

/**
 * 统一的纸面/曜石卡片皮肤：轻投影 + 利落圆角 + 实底 + 精细描边。
 */
@Composable
fun Modifier.uiCard(
    shape: Shape = RoundedCornerShape(UIRadiusCard),
    color: Color = UIGlassSurfaceStrong,
    borderColor: Color = UIGlassStroke,
    elevation: Dp = 3.dp
): Modifier = this
    .shadow(elevation, shape, clip = false, ambientColor = UIShadowSoft, spotColor = UIShadowSoft)
    .clip(shape)
    .background(color, shape)
    .border(1.dp, borderColor, shape)

/** 控件级皮肤：用于输入框、方圆按钮与筛选芯片，触感紧凑利落。 */
@Composable
fun Modifier.uiControl(
    shape: Shape = RoundedCornerShape(UIRadiusControl),
    color: Color = UIGlassSurfaceStrong,
    borderColor: Color = UIGlassStroke
): Modifier = this
    .shadow(1.5.dp, shape, clip = false, ambientColor = UIShadowSoft, spotColor = UIShadowSoft)
    .clip(shape)
    .background(color, shape)
    .border(1.dp, borderColor, shape)

/** 贴边栏的底部 0.75dp 建筑细线，用 drawBehind 绘制不占布局高度。 */
@Composable
fun Modifier.uiHairlineBottom(color: Color = UIGlassStroke): Modifier = drawBehind {
    val stroke = 0.75.dp.toPx()
    drawLine(
        color = color,
        start = Offset(0f, size.height - stroke / 2f),
        end = Offset(size.width, size.height - stroke / 2f),
        strokeWidth = stroke
    )
}
