package com.ui.werewolf

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ui.common.table.UITABLE_DAY_NIGHT_MS
import com.ui.common.table.NIGHT_STARS as SHARED_NIGHT_STARS
import com.ui.common.table.UITableBackdrop
import com.ui.common.table.UITableDayNightTransition
import com.ui.common.theme.UIIsDarkTheme

internal val NIGHT_STARS: List<Triple<Float, Float, Float>>
    get() = SHARED_NIGHT_STARS

@Composable
internal fun DayNightTransition(
    night: Boolean,
    finished: Boolean,
    modifier: Modifier = Modifier,
) = UITableDayNightTransition(
    night = night,
    finished = finished,
    modifier = modifier,
)

@Composable
internal fun TableBackdrop(
    dayness: Float,
    darkTheme: Boolean = UIIsDarkTheme,
    modifier: Modifier = Modifier,
) = UITableBackdrop(
    dayness = dayness,
    darkTheme = darkTheme,
    modifier = modifier,
)

internal const val DAY_NIGHT_MS = UITABLE_DAY_NIGHT_MS
