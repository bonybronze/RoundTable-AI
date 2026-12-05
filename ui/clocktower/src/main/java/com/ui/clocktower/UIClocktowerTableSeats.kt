package com.ui.clocktower

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.clocktower.data.UIClocktowerSeat
import com.ui.clocktower.data.UIClocktowerTeam
import com.ui.common.UIAvatar
import com.ui.common.table.UITableTokens

@Composable
internal fun ClocktowerSeatColumns(
    seats: List<UIClocktowerSeat>,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    onSeatClick: (UIClocktowerSeat) -> Unit,
    modifier: Modifier = Modifier,
    center: @Composable BoxScope.() -> Unit,
) {
    val ordered = seats.sortedBy { it.seat }
    val split = (ordered.size + 1) / 2
    val left = ordered.take(split)
    val right = ordered.drop(split)

    Row(modifier = modifier.fillMaxWidth()) {
        ClocktowerSeatColumn(
            seats = left,
            night = night,
            textColor = textColor,
            dimColor = dimColor,
            onSeatClick = onSeatClick,
            modifier = Modifier
                .width(UITableTokens.ColumnWidth)
                .fillMaxHeight(),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            content = center,
        )
        ClocktowerSeatColumn(
            seats = right,
            night = night,
            textColor = textColor,
            dimColor = dimColor,
            onSeatClick = onSeatClick,
            modifier = Modifier
                .width(UITableTokens.ColumnWidth)
                .fillMaxHeight(),
        )
    }
}

@Composable
private fun ClocktowerSeatColumn(
    seats: List<UIClocktowerSeat>,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    onSeatClick: (UIClocktowerSeat) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.padding(vertical = 4.dp)) {
        val compact = seats.isNotEmpty() && maxHeight < (62.dp * seats.size)
        val colMod = if (compact) {
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        } else {
            Modifier.fillMaxSize()
        }
        Column(
            modifier = colMod,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            seats.forEach { seat ->
                Box(
                    modifier = if (compact) {
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                            .padding(vertical = 2.dp)
                            .clipToBounds()
                    } else {
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clipToBounds()
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    ClocktowerSeatTile(
                        seat = seat,
                        night = night,
                        textColor = textColor,
                        dimColor = dimColor,
                        onClick = { onSeatClick(seat) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ClocktowerSeatTile(
    seat: UIClocktowerSeat,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    onClick: () -> Unit,
) {
    val camScale by animateFloatAsState(
        targetValue = if (seat.isSpeaking) 1.07f else 1f,
        animationSpec = tween(durationMillis = 320),
        label = "ct_seat_scale",
    )

    Column(
        modifier = Modifier
            .width(UITableTokens.ColumnWidth)
            .graphicsLayer {
                scaleX = camScale
                scaleY = camScale
            }
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(40.dp),
            contentAlignment = Alignment.Center,
        ) {
            val activeGlow = if (night) Color(0xFFE5B869) else Color(0xFFC84B2A)
            if (seat.isSpeaking) {
                val transition = rememberInfiniteTransition(label = "ct_active")
                val scale by transition.animateFloat(
                    initialValue = 0.92f,
                    targetValue = 1.06f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 800),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "ct_pulse",
                )
                val ripple by transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1600, easing = LinearEasing),
                    ),
                    label = "ct_ripple",
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .graphicsLayer {
                            val grow = 1f + 0.48f * ripple
                            scaleX = grow
                            scaleY = grow
                            alpha = (1f - ripple) * 0.85f
                        }
                        .border(1.5.dp, activeGlow, CircleShape),
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .background(activeGlow.copy(alpha = if (night) 0.28f else 0.20f), CircleShape),
                )
            }

            val ring = when {
                seat.isHuman -> if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
                seat.isSpeaking -> activeGlow
                seat.isOnTheBlock -> UITableTokens.VoteRed
                seat.alive -> if (night) Color(0x38FFFFFF) else Color(0x22FFFFFF)
                else -> Color.Transparent
            }
            val ringWidth = when {
                seat.isHuman || seat.isSpeaking || seat.isOnTheBlock -> 2.dp
                else -> 1.dp
            }
            val badgeRim = if (night) UITableTokens.NightSurface else Color.White

            UIAvatar(
                name = seat.name,
                avatarPath = seat.avatarPath,
                size = 34.dp,
                shape = CircleShape,
                modifier = Modifier
                    .alpha(if (seat.alive) 1f else 0.36f)
                    .then(
                        if (ring != Color.Transparent) Modifier.border(ringWidth, ring, CircleShape)
                        else Modifier,
                    ),
            )

            // 左上：处决台或天敌红鲱鱼
            if (seat.isOnTheBlock) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = (-3).dp, y = (-2).dp)
                        .clip(RoundedCornerShape(50))
                        .background(UITableTokens.VoteRed)
                        .border(1.2.dp, badgeRim, RoundedCornerShape(50))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text("处决", fontSize = 7.5.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            } else if (seat.isRedHerring) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .size(16.dp)
                        .background(UITableTokens.Amber, CircleShape)
                        .border(1.2.dp, badgeRim, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("干", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }

            // 右上：已知邪恶队友 / 幽灵票 / 中毒
            when {
                seat.isKnownEvilMate -> Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(16.dp)
                        .background(UITableTokens.FateRed, CircleShape)
                        .border(1.2.dp, badgeRim, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("邪", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                seat.poisoned -> Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(16.dp)
                        .background(UITableTokens.PoisonPurple, CircleShape)
                        .border(1.2.dp, badgeRim, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("毒", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                !seat.alive && seat.ghostVoteAvailable -> Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(16.dp)
                        .background(if (night) UITableTokens.TealNight else UITableTokens.Teal, CircleShape)
                        .border(1.2.dp, badgeRim, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "票",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (night) Color(0xFF0A2E26) else Color.White,
                    )
                }
            }
        }

        Text(
            text = "${seat.seat} ${seat.name}",
            modifier = Modifier.padding(top = 1.dp),
            fontSize = UITableTokens.FsSeatName,
            fontWeight = if (seat.isHuman || seat.isSpeaking) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = when {
                !seat.alive -> dimColor.copy(alpha = 0.58f)
                seat.isHuman -> if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
                else -> textColor
            },
        )

        val badgeText = when {
            seat.trueRoleLabel.isNotBlank() -> seat.trueRoleLabel
            seat.apparentRoleLabel.isNotBlank() -> seat.apparentRoleLabel
            !seat.alive && seat.ghostVoteAvailable -> "幽灵有票"
            !seat.alive -> "已死亡"
            else -> null
        }
        if (badgeText != null) {
            val badgeAccent = when (seat.team) {
                UIClocktowerTeam.DEMON, UIClocktowerTeam.MINION -> UITableTokens.FateRed
                UIClocktowerTeam.TOWNSFOLK -> if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
                UIClocktowerTeam.OUTSIDER -> UITableTokens.Gold
                UIClocktowerTeam.UNKNOWN -> if (!seat.alive && seat.ghostVoteAvailable) {
                    if (night) UITableTokens.TealNight else UITableTokens.Teal
                } else {
                    UITableTokens.FateRed
                }
            }
            Text(
                text = badgeText,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .clip(RoundedCornerShape(50))
                    .background(badgeAccent.copy(alpha = if (night) 0.22f else 0.13f))
                    .border(0.6.dp, badgeAccent.copy(alpha = if (night) 0.40f else 0.26f), RoundedCornerShape(50))
                    .padding(horizontal = 5.5.dp, vertical = 0.5.dp),
                fontSize = UITableTokens.FsBadge,
                fontWeight = FontWeight.SemiBold,
                color = badgeAccent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val model = shortClocktowerModelLabel(seat.modelLabel)
        if (model.isNotEmpty()) {
            Text(
                text = model,
                modifier = Modifier.padding(top = 0.5.dp),
                fontSize = UITableTokens.FsModel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (seat.alive) dimColor else dimColor.copy(alpha = 0.5f),
            )
        }
    }
}

private fun shortClocktowerModelLabel(raw: String): String {
    val t = raw.substringAfter(" · ", raw).trim()
    if (t.isEmpty() || t == "人类") return ""
    return t.substringAfterLast('/').take(14)
}
