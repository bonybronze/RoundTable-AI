package com.ui.common.table

// 昼夜与黄昏背景绘制：天空、太阳月亮、暮色残阳、山脊、村庄。纯 Canvas，不参与布局。

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.common.theme.UIIsDarkTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// 背景。
//
// 白昼模式：浅暖沙白天（微光太阳+薄云） ↔ 黄昏残霞（绯橙暮云+西沉残阳） ↔ 深邃月夜（星空+月牙）。
// 夜间模式：清辉满月夜（银靛暮空+满月） ↔ 紫暮残霞（暗紫暮空+余晖） ↔ 深沉无月夜（墨夜繁星+暖窗，无月）。
// 三个时段**山脊与村落轮廓完全一致**：「天色换了、地方没变」。
internal val DaySkyTop = Color(0xFFE8E0D1)

internal val DaySkyMid = Color(0xFFF3ECE0)

internal val DaySkyLow = Color(0xFFFAF4E8)

// 夜间模式下的「白天」（满月清辉）：冷调银靛夜空，和无月黑夜的高对比墨黑一眼区分
internal val DarkDaySkyTop = Color(0xFF131824)

internal val DarkDaySkyMid = Color(0xFF1C2436)

internal val DarkDaySkyLow = Color(0xFF28334A)

internal val NightSkyTop = Color(0xFF0A090B)

internal val NightSkyMid = Color(0xFF110F12)

internal val NightSkyLow = Color(0xFF1C1719)

// 黄昏色调：浅色模式暖暮绯橙，夜间模式紫暮残霞
internal val DuskSkyTop = Color(0xFF332038)

internal val DuskSkyMid = Color(0xFF8A393D)

internal val DuskSkyLow = Color(0xFFDD7A43)

internal val DarkDuskSkyTop = Color(0xFF171022)

internal val DarkDuskSkyMid = Color(0xFF3A1C2D)

internal val DarkDuskSkyLow = Color(0xFF6B312B)

internal val DaySun = Color(0xFFEEC169)

internal val DayRidgeFar = Color(0xFF8B8374)

internal val DayRidgeNear = Color(0xFF6B6456)

internal val DarkDayRidgeFar = Color(0xFF161D2C)

internal val DarkDayRidgeNear = Color(0xFF0E131E)

internal val DuskRidgeFar = Color(0xFF3C232E)

internal val DuskRidgeNear = Color(0xFF23151B)

internal val DarkDuskRidgeFar = Color(0xFF1E1320)

internal val DarkDuskRidgeNear = Color(0xFF120B13)

internal val NightRidgeFar = Color(0xFF140F0D)

internal val NightRidgeNear = Color(0xFF0A0807)

internal val MoonLight = Color(0xFFEAD09E)

internal val WindowGlow = Color(0xFFFFC162)

internal val SunCore = Color(0xFFF2BE54)

internal val SunGlow = Color(0xFFE69F2E)

internal val DuskSunCore = Color(0xFFFFB66B)

internal val DuskSunGlow = Color(0xFFE8633A)

internal val MoonCore = Color(0xFFF8E9C8)

internal val MoonGlow = Color(0xFFE4C995)

enum class UITableTimeOfDay {
    DAY,
    DUSK,
    NIGHT,
}

/**
 * 星星的位置：横向比例、纵向比例、半径（dp）。
 *
 * 写死不随机：随机会让每次入夜的星空都不一样，虽然不是错误，
 * 但同一局里反复出现的「一张熟悉的星空」更像一个地方。
 */
internal val STARS = listOf(
    Triple(0.10f, 0.12f, 1.6f), Triple(0.22f, 0.07f, 1.1f),
    Triple(0.34f, 0.16f, 1.9f), Triple(0.46f, 0.06f, 1.0f),
    Triple(0.58f, 0.14f, 1.5f), Triple(0.70f, 0.08f, 1.2f),
    Triple(0.82f, 0.17f, 2.0f), Triple(0.92f, 0.10f, 1.1f),
    Triple(0.16f, 0.24f, 1.0f), Triple(0.40f, 0.27f, 1.3f),
    Triple(0.66f, 0.25f, 1.0f), Triple(0.88f, 0.30f, 1.4f),
)

/**
 * 星星的横向/纵向比例与半径（dp）。低差异序列（R2）排布：比随机均匀，且每次一致。
 */
val NIGHT_STARS: List<Triple<Float, Float, Float>> = List(26) { i ->
    val fx = ((i + 0.5f) * 0.7548776662f) % 1f
    val fy = (((i + 0.5f) * 0.5698402909f) % 1f) * 0.58f
    Triple(fx, fy, 0.9f + (i % 4) * 0.35f)
}

/** 薄云：横向比例、纵向比例、大小比例。 */
internal val DAY_CLOUDS = listOf(
    Triple(0.14f, 0.155f, 1.00f),
    Triple(0.48f, 0.095f, 0.72f),
    Triple(0.78f, 0.205f, 0.86f),
)

/**
 * 山脚下的几户人家：横向中心、宽度、高度（都是屏幕比例）。
 *
 * 只在两侧各放三户，中间留空——中间那一片到夜里是最暗的地方，
 * 放房子等于把灯开在用户正在读字的位置上。
 */
internal val VILLAGE_HOUSES = listOf(
    floatArrayOf(0.075f, 0.070f, 0.052f),
    floatArrayOf(0.155f, 0.052f, 0.040f),
    floatArrayOf(0.245f, 0.060f, 0.046f),
    floatArrayOf(0.760f, 0.058f, 0.044f),
    floatArrayOf(0.845f, 0.072f, 0.056f),
    floatArrayOf(0.925f, 0.050f, 0.038f),
)

/**
 * 白天/夜晚切换时的天体过场（向后兼容二元入口）。
 */
@Composable
fun UITableDayNightTransition(
    night: Boolean,
    finished: Boolean,
    modifier: Modifier = Modifier,
    nightTitle: String = "天黑请闭眼",
    dayTitle: String = "天亮了",
) = UITableTimeTransition(
    timeOfDay = if (night) UITableTimeOfDay.NIGHT else UITableTimeOfDay.DAY,
    finished = finished,
    modifier = modifier,
    nightTitle = nightTitle,
    dayTitle = dayTitle,
)

/**
 * 白天 / 黄昏 / 夜晚切换时的天体过场。
 *
 * 只在**真的切换时段**时播放：首帧进入、旋转屏幕重组、对局结束（`finished`）都不播。
 */
@Composable
fun UITableTimeTransition(
    timeOfDay: UITableTimeOfDay,
    finished: Boolean,
    modifier: Modifier = Modifier,
    nightTitle: String = "天黑请闭眼",
    duskTitle: String = "黄昏降临",
    dayTitle: String = "天亮了",
) {
    // 上一次的时段。首帧等于当前值，所以刚进牌桌不会莫名其妙放一段过场
    var lastTime by remember { mutableStateOf(timeOfDay) }
    var playing by remember { mutableStateOf(false) }
    // 播的是哪一次切换：动画中途状态被改写时，画面跟着它，不会画到一半换天体
    var showingTime by remember { mutableStateOf(timeOfDay) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(timeOfDay, finished) {
        if (finished || timeOfDay == lastTime) {
            lastTime = timeOfDay
            return@LaunchedEffect
        }
        lastTime = timeOfDay
        showingTime = timeOfDay
        playing = true
        progress.snapTo(0f)
        try {
            progress.animateTo(1f, tween(UITABLE_DAY_NIGHT_MS, easing = LinearEasing))
        } finally {
            // 取消（退出页面）也要把层收掉，否则下一次组合它会停在半透明状态
            playing = false
        }
    }

    if (!playing) return

    val darkTheme = UIIsDarkTheme
    val p = progress.value
    val veil = sin(p * PI).toFloat()
    val rise = FastOutSlowInEasing.transform((p / 0.68f).coerceIn(0f, 1f))
    val sink = FastOutSlowInEasing.transform(p.coerceIn(0f, 1f))

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val anchor = maxHeight * 0.30f

        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = 32.dp.toPx()
            val cx = size.width / 2f
            val cy = size.height * 0.28f + (1f - rise) * size.height * 0.24f
            val center = Offset(cx, cy)

            when (showingTime) {
                UITableTimeOfDay.NIGHT -> {
                    val curtain = if (darkTheme) Color(0xFF090B14) else Color(0xFF0F1526)
                    drawRect(curtain.copy(alpha = (if (darkTheme) 0.56f else 0.58f) * veil))

                    if (darkTheme) {
                        val setCy = size.height * 0.25f + sink * size.height * 0.28f
                        val setCenter = Offset(cx, setCy)
                        val moonFade = ((1f - p * 1.15f).coerceIn(0f, 1f)) * veil.coerceAtLeast(
                            (1f - p).coerceIn(0f, 1f) * 0.85f
                        )
                        if (moonFade > 0.01f) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color(0xFF9EB9F0).copy(alpha = 0.24f * moonFade), Color.Transparent),
                                    center = setCenter,
                                    radius = radius * 3.8f
                                ),
                                radius = radius * 3.8f,
                                center = setCenter
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFFF9FBFF).copy(alpha = 0.92f * moonFade),
                                        Color(0xFFC5D2EC).copy(alpha = 0.72f * moonFade),
                                    ),
                                    center = Offset(cx - radius * 0.2f, setCy - radius * 0.2f),
                                    radius = radius * 1.35f
                                ),
                                radius = radius,
                                center = setCenter
                            )
                        }
                    } else {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(MoonGlow.copy(alpha = 0.42f * veil), Color.Transparent),
                                center = center,
                                radius = radius * 4.4f
                            ),
                            radius = radius * 4.4f,
                            center = center
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0xFFFFF8E4).copy(alpha = 0.28f * veil), Color.Transparent),
                                center = center,
                                radius = radius * 2.2f
                            ),
                            radius = radius * 2.2f,
                            center = center
                        )
                        val disc = Path().apply { addOval(Rect(center, radius)) }
                        val bite = Path().apply {
                            addOval(Rect(Offset(cx + radius * 0.55f, cy - radius * 0.45f), radius * 0.96f))
                        }
                        disc.op(disc, bite, PathOperation.Difference)
                        drawPath(disc, color = MoonCore.copy(alpha = veil))
                    }

                    STARS.forEachIndexed { idx, (fx, fy, density) ->
                        val starIntro = ((p - idx * 0.02f) / 0.25f).coerceIn(0f, 1f)
                        val starAlpha = (0.35f + 0.65f * starIntro) * 0.86f * veil
                        val starCenter = Offset(size.width * fx, size.height * fy)
                        val starColor = if (darkTheme) Color(0xFFE6EEFF) else Color(0xFFFFF6DA)
                        drawCircle(
                            color = starColor.copy(alpha = starAlpha),
                            radius = density.dp.toPx(),
                            center = starCenter
                        )
                    }
                }

                UITableTimeOfDay.DUSK -> {
                    val duskCurtain = Brush.verticalGradient(
                        0f to (if (darkTheme) Color(0xFF180E22) else Color(0xFF391F36)).copy(alpha = 0.56f * veil),
                        0.6f to (if (darkTheme) Color(0xFF471F2C) else Color(0xFF9C3E3B)).copy(alpha = 0.48f * veil),
                        1f to (if (darkTheme) Color(0xFF6B312B) else Color(0xFFE07A42)).copy(alpha = 0.44f * veil),
                    )
                    drawRect(duskCurtain)

                    val setCy = size.height * 0.22f + sink * size.height * 0.22f
                    val setCenter = Offset(cx, setCy)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(DuskSunGlow.copy(alpha = 0.52f * veil), Color.Transparent),
                            center = setCenter,
                            radius = radius * 4.8f,
                        ),
                        radius = radius * 4.8f,
                        center = setCenter,
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFFE0A6).copy(alpha = 0.95f * veil),
                                DuskSunCore.copy(alpha = 0.90f * veil),
                                Color(0xFFD14836).copy(alpha = 0.78f * veil),
                            ),
                            center = Offset(cx - radius * 0.2f, setCy - radius * 0.2f),
                            radius = radius * 1.45f,
                        ),
                        radius = radius,
                        center = setCenter,
                    )
                    STARS.take(6).forEachIndexed { idx, (fx, fy, density) ->
                        val starIntro = ((p - 0.18f - idx * 0.04f) / 0.35f).coerceIn(0f, 1f)
                        if (starIntro > 0.01f) {
                            drawCircle(
                                color = Color(0xFFFFE9C4).copy(alpha = 0.52f * starIntro * veil),
                                radius = density.dp.toPx() * 0.9f,
                                center = Offset(size.width * fx, size.height * fy),
                            )
                        }
                    }
                }

                UITableTimeOfDay.DAY -> if (darkTheme) {
                    drawRect(Color(0xFF182236).copy(alpha = 0.52f * veil))
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF9EB9F0).copy(alpha = 0.22f * veil), Color.Transparent),
                            center = center,
                            radius = radius * 4.2f
                        ),
                        radius = radius * 4.2f,
                        center = center
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFF5F7FF).copy(alpha = 0.34f * veil), Color.Transparent),
                            center = center,
                            radius = radius * 2.1f
                        ),
                        radius = radius * 2.1f,
                        center = center
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFF9FBFF).copy(alpha = veil),
                                Color(0xFFDCE4F5).copy(alpha = 0.94f * veil),
                            ),
                            center = Offset(cx - radius * 0.24f, cy - radius * 0.24f),
                            radius = radius * 1.35f
                        ),
                        radius = radius,
                        center = center
                    )
                } else {
                    drawRect(Color(0xFFFFF6E0).copy(alpha = 0.55f * veil))
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(SunGlow.copy(alpha = 0.5f * veil), Color.Transparent),
                            center = center,
                            radius = radius * 4.4f
                        ),
                        radius = radius * 4.4f,
                        center = center
                    )
                    repeat(12) { i ->
                        val angle = (i / 12f) * 2f * PI.toFloat() + p * 0.4f
                        val inner = radius * 1.3f
                        val outer = radius * (1.55f + 0.12f * sin((i * 1.7f + p * 3f).toDouble()).toFloat())
                        drawLine(
                            color = SunCore.copy(alpha = 0.5f * veil),
                            start = Offset(cx + inner * cos(angle), cy + inner * sin(angle)),
                            end = Offset(cx + outer * cos(angle), cy + outer * sin(angle)),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFFFF8E4), SunCore),
                            center = Offset(cx - radius * 0.25f, cy - radius * 0.25f),
                            radius = radius * 1.4f
                        ),
                        radius = radius,
                        center = center
                    )
                }
            }
        }

        Text(
            text = when (showingTime) {
                UITableTimeOfDay.NIGHT -> nightTitle
                UITableTimeOfDay.DUSK -> duskTitle
                UITableTimeOfDay.DAY -> dayTitle
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = anchor + 58.dp)
                .alpha(veil),
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 4.sp,
            color = when {
                showingTime == UITableTimeOfDay.NIGHT -> Color(0xFFDCE4F5)
                showingTime == UITableTimeOfDay.DUSK -> Color(0xFFFFE5CC)
                darkTheme -> Color(0xFFEAF0FC)
                else -> Color(0xFF8A6A2F)
            }
        )
    }
}

/**
 * 牌桌背景。
 *
 * [dayness] 1 = 白天，0 = 夜晚；[duskness] 1 = 黄昏，0 = 非黄昏。
 * 连续值用于过场插值，天色与天象平滑渐变，不会硬切。
 */
@Composable
fun UITableBackdrop(
    dayness: Float,
    darkTheme: Boolean = UIIsDarkTheme,
    modifier: Modifier = Modifier,
    duskness: Float = 0f,
) {
    val twinkle = rememberInfiniteTransition(label = "backdrop")
    val phaseState = twinkle.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(6000, easing = LinearEasing)),
        label = "twinkle"
    )

    val dayTop = if (darkTheme) DarkDaySkyTop else DaySkyTop
    val dayMid = if (darkTheme) DarkDaySkyMid else DaySkyMid
    val dayLow = if (darkTheme) DarkDaySkyLow else DaySkyLow
    val duskTop = if (darkTheme) DarkDuskSkyTop else DuskSkyTop
    val duskMid = if (darkTheme) DarkDuskSkyMid else DuskSkyMid
    val duskLow = if (darkTheme) DarkDuskSkyLow else DuskSkyLow

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val d = duskness.coerceIn(0f, 1f)
        val nonDusk = 1f - d
        val dayClamp = dayness.coerceIn(0f, 1f)
        val dayWeight = dayClamp * nonDusk
        val nightWeight = (1f - dayClamp) * nonDusk

        val baseTop = lerp(dayTop, NightSkyTop, 1f - dayClamp)
        val baseMid = lerp(dayMid, NightSkyMid, 1f - dayClamp)
        val baseLow = lerp(dayLow, NightSkyLow, 1f - dayClamp)

        drawRect(
            Brush.verticalGradient(
                0f to lerp(baseTop, duskTop, d),
                0.45f to lerp(baseMid, duskMid, d),
                1f to lerp(baseLow, duskLow, d),
            )
        )

        if (dayWeight > 0.01f) drawDaySky(w, h, dayWeight, darkTheme)
        if (d > 0.01f) drawDuskSky(w, h, d, phaseState.value, darkTheme)

        val far = ridgeFar(w, h)
        val near = ridgeNear(w, h)

        if (nightWeight > 0.01f) {
            drawNightSky(w, h, nightWeight, phaseState.value, showMoon = !darkTheme)
            drawRect(
                Brush.verticalGradient(
                    0.58f to Color.Transparent,
                    0.82f to MoonLight.copy(alpha = (if (darkTheme) 0.03f else 0.06f) * nightWeight),
                    1f to Color.Transparent,
                )
            )
            drawPath(far, NightRidgeFar.copy(alpha = 0.94f * nightWeight))
            drawPath(near, NightRidgeNear.copy(alpha = 0.98f * nightWeight))
            drawVillage(
                w = w,
                h = h,
                color = NightRidgeNear.copy(alpha = 0.98f * nightWeight),
                windowColor = WindowGlow.copy(alpha = 0.72f * nightWeight)
            )
        }

        if (d > 0.01f) {
            val dFar = if (darkTheme) DarkDuskRidgeFar else DuskRidgeFar
            val dNear = if (darkTheme) DarkDuskRidgeNear else DuskRidgeNear
            drawRect(
                Brush.verticalGradient(
                    0.50f to Color.Transparent,
                    0.78f to DuskSunGlow.copy(alpha = (if (darkTheme) 0.14f else 0.24f) * d),
                    1f to Color.Transparent,
                )
            )
            drawPath(far, dFar.copy(alpha = 0.92f * d))
            drawPath(near, dNear.copy(alpha = 0.96f * d))
            drawVillage(
                w = w,
                h = h,
                color = dNear.copy(alpha = 0.96f * d),
                windowColor = WindowGlow.copy(alpha = 0.56f * d),
            )
        }

        if (dayWeight > 0.01f) {
            val ridgeFar = if (darkTheme) DarkDayRidgeFar else DayRidgeFar
            val ridgeNear = if (darkTheme) DarkDayRidgeNear else DayRidgeNear
            val farAlpha = (if (darkTheme) 0.78f else 0.22f) * dayWeight
            val nearAlpha = (if (darkTheme) 0.90f else 0.16f) * dayWeight
            val houseAlpha = (if (darkTheme) 0.90f else 0.18f) * dayWeight
            if (darkTheme) {
                drawRect(
                    Brush.verticalGradient(
                        0.55f to Color.Transparent,
                        0.82f to Color(0xFF9EB9F0).copy(alpha = 0.08f * dayWeight),
                        1f to Color.Transparent,
                    )
                )
            }
            drawPath(far, ridgeFar.copy(alpha = farAlpha))
            drawPath(near, ridgeNear.copy(alpha = nearAlpha))
            drawVillage(
                w = w,
                h = h,
                color = ridgeNear.copy(alpha = houseAlpha),
                windowColor = null
            )
        }
    }
}

/** 黄昏天象：低垂西沉的落日余晖、绯橙暮云与初现星点。 */
internal fun DrawScope.drawDuskSky(
    w: Float,
    h: Float,
    a: Float,
    phase: Float,
    darkTheme: Boolean,
) {
    val settingSun = Offset(w * 0.78f, h * 0.67f)
    val r = h * 0.036f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                DuskSunGlow.copy(alpha = (if (darkTheme) 0.24f else 0.42f) * a),
                Color.Transparent,
            ),
            center = settingSun,
            radius = r * 7.5f,
        ),
        radius = r * 7.5f,
        center = settingSun,
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                DuskSunCore.copy(alpha = (if (darkTheme) 0.55f else 0.85f) * a),
                DuskSunGlow.copy(alpha = (if (darkTheme) 0.28f else 0.52f) * a),
                Color.Transparent,
            ),
            center = settingSun,
            radius = r * 2.1f,
        ),
        radius = r * 1.35f,
        center = settingSun,
    )

    val cloudTop = if (darkTheme) Color(0xFFB36062) else Color(0xFFFFB284)
    val cloudBot = if (darkTheme) Color(0xFF5A2B36) else Color(0xFFC95A4E)
    DAY_CLOUDS.forEach { (fx, fy, scale) ->
        val cx = w * fx
        val cy = h * fy
        val cr = h * 0.025f * scale
        val brush = Brush.verticalGradient(
            colors = listOf(
                cloudTop.copy(alpha = (if (darkTheme) 0.16f else 0.34f) * a),
                cloudBot.copy(alpha = (if (darkTheme) 0.06f else 0.14f) * a),
            ),
            startY = cy - cr * 1.3f,
            endY = cy + cr * 0.6f,
        )
        drawOval(brush, Offset(cx - cr * 2.3f, cy - cr * 0.55f), Size(cr * 4.6f, cr * 1.10f))
        drawOval(brush, Offset(cx - cr * 1.30f, cy - cr * 1.05f), Size(cr * 2.60f, cr * 1.25f))
        drawOval(brush, Offset(cx + cr * 0.10f, cy - cr * 1.30f), Size(cr * 2.10f, cr * 1.35f))
    }

    NIGHT_STARS.take(10).forEachIndexed { i, (fx, fy, sr) ->
        val flicker = 0.35f + 0.30f * sin((phase + i * 0.17f) * 2f * PI).toFloat()
        drawCircle(
            color = Color(0xFFFFECD1).copy(alpha = flicker * 0.55f * a),
            radius = sr.dp.toPx() * 0.85f,
            center = Offset(w * fx, h * fy * 0.65f),
        )
    }
}

/**
 * 白天背景元素：
 * - 浅色模式：暖阳微光 + 薄云；
 * - 夜间模式：清辉**满月** + 淡银薄云（对应夜间模式黑夜的「无月」）。
 */
internal fun DrawScope.drawDaySky(w: Float, h: Float, a: Float, darkTheme: Boolean = false) {
    if (darkTheme) {
        val fullMoon = Offset(w * 0.85f, h * 0.10f)
        val r = h * 0.024f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF9EB9F0).copy(alpha = 0.22f * a), Color.Transparent),
                center = fullMoon,
                radius = r * 7.0f
            ),
            radius = r * 7.0f,
            center = fullMoon
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFF3F6FF).copy(alpha = 0.26f * a), Color.Transparent),
                center = fullMoon,
                radius = r * 2.8f
            ),
            radius = r * 2.8f,
            center = fullMoon
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFCFDFF), Color(0xFFD7E0F2)),
                center = Offset(fullMoon.x - r * 0.22f, fullMoon.y - r * 0.22f),
                radius = r * 1.35f
            ),
            radius = r,
            center = fullMoon,
            alpha = 0.86f * a
        )
    } else {
        val sun = Offset(w * 0.84f, h * 0.085f)
        val outerHalo = h * 0.38f
        val innerHalo = h * 0.16f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(DaySun.copy(alpha = 0.26f * a), Color.Transparent),
                center = sun,
                radius = outerHalo
            ),
            radius = outerHalo,
            center = sun
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFF5D6).copy(alpha = 0.42f * a), Color.Transparent),
                center = sun,
                radius = innerHalo
            ),
            radius = innerHalo,
            center = sun
        )
    }

    val cloudTint = if (darkTheme) Color(0xFFC4D4F2) else Color.White
    val cloudTopAlpha = (if (darkTheme) 0.08f else 0.72f) * a
    val cloudBottomAlpha = (if (darkTheme) 0.02f else 0.28f) * a
    DAY_CLOUDS.forEach { (fx, fy, scale) ->
        val cx = w * fx
        val cy = h * fy
        val r = h * 0.026f * scale
        val cloudBrush = Brush.verticalGradient(
            colors = listOf(
                cloudTint.copy(alpha = cloudTopAlpha),
                cloudTint.copy(alpha = cloudBottomAlpha),
            ),
            startY = cy - r * 1.3f,
            endY = cy + r * 0.6f,
        )
        drawOval(cloudBrush, Offset(cx - r * 2.3f, cy - r * 0.55f), Size(r * 4.6f, r * 1.10f))
        drawOval(cloudBrush, Offset(cx - r * 1.30f, cy - r * 1.05f), Size(r * 2.60f, r * 1.25f))
        drawOval(cloudBrush, Offset(cx + r * 0.10f, cy - r * 1.30f), Size(r * 2.10f, r * 1.35f))
    }
}

/** 夜里：星、月（夜间模式下切换为无月星空），以及一层压在天际线上的暗。 */
internal fun DrawScope.drawNightSky(
    w: Float,
    h: Float,
    a: Float,
    phase: Float,
    showMoon: Boolean = true,
) {
    NIGHT_STARS.forEachIndexed { i, (fx, fy, r) ->
        val flicker = 0.42f + 0.38f * sin((phase + i * 0.13f) * 2f * PI).toFloat()
        val starCenter = Offset(w * fx, h * fy)
        val starRadius = r.dp.toPx()
        val starColor = if (i % 5 == 0) Color(0xFFD8E6FF) else Color(0xFFFFF5D8)
        drawCircle(
            color = starColor.copy(alpha = flicker * a),
            radius = starRadius,
            center = starCenter
        )
        if (r >= 1.85f) {
            val arm = starRadius * 3.0f
            val glintAlpha = flicker * 0.34f * a
            drawLine(
                color = starColor.copy(alpha = glintAlpha),
                start = Offset(starCenter.x - arm, starCenter.y),
                end = Offset(starCenter.x + arm, starCenter.y),
                strokeWidth = 0.8.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = starColor.copy(alpha = glintAlpha),
                start = Offset(starCenter.x, starCenter.y - arm),
                end = Offset(starCenter.x, starCenter.y + arm),
                strokeWidth = 0.8.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }

    if (!showMoon) return

    val moon = Offset(w * 0.87f, h * 0.105f)
    val r = h * 0.020f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(MoonLight.copy(alpha = 0.24f * a), Color.Transparent),
            center = moon,
            radius = r * 6.2f
        ),
        radius = r * 6.2f,
        center = moon
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(MoonCore.copy(alpha = 0.22f * a), Color.Transparent),
            center = moon,
            radius = r * 2.4f
        ),
        radius = r * 2.4f,
        center = moon
    )
    val disc = Path().apply { addOval(Rect(moon, r)) }
    val bite = Path().apply {
        addOval(Rect(Offset(moon.x + r * 0.55f, moon.y - r * 0.45f), r * 0.96f))
    }
    disc.op(disc, bite, PathOperation.Difference)
    drawPath(disc, MoonCore.copy(alpha = 0.68f * a))
}

/** 远山。曲线固定，白天黄昏黑夜共用同一道轮廓。 */
internal fun ridgeFar(w: Float, h: Float): Path = Path().apply {
    moveTo(0f, h * 0.760f)
    quadraticTo(w * 0.16f, h * 0.700f, w * 0.33f, h * 0.744f)
    quadraticTo(w * 0.50f, h * 0.786f, w * 0.66f, h * 0.728f)
    quadraticTo(w * 0.83f, h * 0.684f, w, h * 0.752f)
    lineTo(w, h)
    lineTo(0f, h)
    close()
}

/** 近处的一道缓坡，山脚那几户人家站在它上面。 */
internal fun ridgeNear(w: Float, h: Float): Path = Path().apply {
    moveTo(0f, h * 0.872f)
    quadraticTo(w * 0.23f, h * 0.818f, w * 0.46f, h * 0.864f)
    quadraticTo(w * 0.71f, h * 0.912f, w, h * 0.846f)
    lineTo(w, h)
    lineTo(0f, h)
    close()
}

/** 屋顶天际线：墙 + 出檐的三角屋顶，黄昏与夜里点起暖窗灯。 */
internal fun DrawScope.drawVillage(w: Float, h: Float, color: Color, windowColor: Color?) {
    val ground = h * 0.998f
    VILLAGE_HOUSES.forEach { house ->
        val cx = w * house[0]
        val half = w * house[1] / 2f
        val body = h * house[2]
        val top = ground - body

        drawRect(color, Offset(cx - half, top), Size(half * 2f, body))
        drawPath(
            Path().apply {
                moveTo(cx - half * 1.24f, top + 1f)
                lineTo(cx, top - body * 0.48f)
                lineTo(cx + half * 1.24f, top + 1f)
                close()
            },
            color
        )

        if (windowColor != null) {
            val winCenter = Offset(cx, top + body * 0.45f)
            val winRadius = minOf(half * 0.30f, body * 0.16f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(windowColor.copy(alpha = windowColor.alpha * 0.45f), Color.Transparent),
                    center = winCenter,
                    radius = winRadius * 3.8f,
                ),
                radius = winRadius * 3.8f,
                center = winCenter,
            )
            drawCircle(
                color = windowColor,
                radius = winRadius,
                center = winCenter,
            )
        }
    }
}

const val UITABLE_DAY_NIGHT_MS = 1400
