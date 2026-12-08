package com.ui.clocktower

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.clocktower.data.UIClocktowerRetryPrompt
import com.ui.clocktower.data.UIClocktowerTableState
import com.ui.common.UIAvatar
import com.ui.common.pageInsetsBottom
import com.ui.common.table.UITableTokens
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIBlobBlue
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UIShadowSoft
import com.ui.common.theme.uiHairlineBottom
import kotlinx.coroutines.delay

@Composable
internal fun ClocktowerTopBar(
    title: String,
    subtitle: String?,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    spectating: Boolean,
    isStoryteller: Boolean = false,
    autoSpeak: Boolean,
    speechReady: Boolean,
    showThinking: Boolean,
    onOpenGrimoire: (() -> Unit)?,
    onToggleThinking: (() -> Unit)?,
    onToggleSpeak: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (night) Color(0x66120E0C) else Color(0x88FAF6EE))
            .uiHairlineBottom(if (night) UITableTokens.NightStroke else UITableTokens.DayStroke)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                tint = textColor,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.2.sp,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = UITableTokens.FsMeta,
                    color = dimColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (spectating || isStoryteller) {
            ClocktowerTag(
                text = if (isStoryteller) "说书人" else "上帝",
                night = night,
                color = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue,
            )
            Spacer(Modifier.width(6.dp))
        }
        if (onOpenGrimoire != null) {
            val grimTint = if (night) UITableTokens.TealNight else UITableTokens.Teal
            Text(
                text = "魔典",
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(grimTint.copy(alpha = if (night) 0.24f else 0.12f))
                    .border(0.7.dp, grimTint.copy(alpha = if (night) 0.45f else 0.30f), RoundedCornerShape(50))
                    .clickable(onClick = onOpenGrimoire)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                fontSize = UITableTokens.FsMeta,
                fontWeight = FontWeight.SemiBold,
                color = grimTint,
            )
            Spacer(Modifier.width(6.dp))
        }
        if (onToggleThinking != null) {
            val thinkColor = if (showThinking) {
                if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
            } else {
                dimColor
            }
            Text(
                text = "思考",
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill)
                    .border(0.6.dp, if (night) UITableTokens.NightControlBorder else UITableTokens.DayControlBorder, RoundedCornerShape(50))
                    .clickable(onClick = onToggleThinking)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                fontSize = UITableTokens.FsMeta,
                fontWeight = FontWeight.Medium,
                color = thinkColor,
            )
        }
        IconButton(onClick = onToggleSpeak, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = if (autoSpeak) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                contentDescription = "自动朗读",
                tint = when {
                    !speechReady -> dimColor.copy(alpha = 0.45f)
                    autoSpeak -> if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
                    else -> dimColor
                },
                modifier = Modifier.size(20.dp),
            )
        }
        if (onOpenSettings != null) {
            IconButton(onClick = onOpenSettings, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = "对局设置",
                    tint = dimColor,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
internal fun ClocktowerSelfBar(
    state: UIClocktowerTableState,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    onNudge: (() -> Unit)?,
    onAdvancePhase: (() -> Unit)? = null,
) {
    if (!state.spectating && !state.isStoryteller && state.selfSeat == null) return

    val showEndNomination = state.canAdvancePhase && state.phaseLabel == "提名" && onAdvancePhase != null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (night) Color(0x851E1815) else Color(0xCCFFFDF9))
            .border(0.8.dp, if (night) UITableTokens.NightStroke else UITableTokens.DayStroke, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.spectating || state.isStoryteller) {
            ClocktowerTag(
                text = if (state.isStoryteller) "说书人" else "观战",
                night = night,
                color = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue,
            )
            Text(
                text = if (state.isStoryteller) {
                    "${state.seats.size} 人《${state.scriptTitle}》 · 说书人全视角裁定中"
                } else {
                    "${state.seats.size} 人《${state.scriptTitle}》 · 全视角魔典已开启"
                },
                fontSize = UITableTokens.FsName,
                color = dimColor,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showEndNomination) ClocktowerEndNominationPill(night = night, onEndNomination = onAdvancePhase!!)
            if (onNudge != null) ClocktowerNudgePill(night = night, onNudge = onNudge)
            if (state.running) ClocktowerThinkingDot(color = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue)
            return@Row
        }

        val seatNum = state.selfSeat ?: return@Row
        Text(
            text = "$seatNum 号",
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(UIActionBrush)
                .padding(horizontal = 10.dp, vertical = 3.dp),
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
        state.selfRoleLabel?.let { role ->
            Text(
                text = role,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
            )
        }
        state.selfTeamLabel?.let { team ->
            val teamColor = if (state.selfIsEvil) {
                UITableTokens.FateRed
            } else if (night) {
                UITableTokens.TealNight
            } else {
                UITableTokens.Teal
            }
            Text(
                text = team,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(teamColor.copy(alpha = if (night) 0.22f else 0.11f))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                fontSize = UITableTokens.FsMeta,
                fontWeight = FontWeight.Medium,
                color = teamColor,
            )
        }
        Spacer(Modifier.weight(1f))
        if (showEndNomination) ClocktowerEndNominationPill(night = night, onEndNomination = onAdvancePhase!!)
        if (onNudge != null) ClocktowerNudgePill(night = night, onNudge = onNudge)
        if (state.running) ClocktowerThinkingDot(color = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue)
    }
}

@Composable
private fun ClocktowerEndNominationPill(
    night: Boolean,
    onEndNomination: () -> Unit,
) {
    val accent = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
    Text(
        text = "结束提名",
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(accent.copy(alpha = if (night) 0.20f else 0.12f))
            .border(0.6.dp, accent.copy(alpha = if (night) 0.45f else 0.30f), RoundedCornerShape(50))
            .clickable(onClick = onEndNomination)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        fontSize = UITableTokens.FsMeta,
        fontWeight = FontWeight.SemiBold,
        color = accent,
    )
}

@Composable
internal fun ClocktowerNoteBars(
    state: UIClocktowerTableState,
    night: Boolean,
    textColor: Color,
) {
    val hasBlock = state.onTheBlockSeat != null
    val hasPills = state.selfNotePills.isNotEmpty()
    val hasBluffs = !state.demonBluffsText.isNullOrBlank() && (state.spectating || state.isStoryteller)
    val whisperGroups = state.whisperRoomGroupsToday.ifEmpty {
        state.whisperPairsToday.map { listOf(it.first, it.second) }
    }
    val hasWhispers = whisperGroups.isNotEmpty()
    if (!hasBlock && !hasPills && !hasBluffs && !hasWhispers) return

    val labelAccent = if (state.selfIsEvil) {
        UITableTokens.FateRed
    } else if (night) {
        UITableTokens.TealNight
    } else {
        UITableTokens.Teal
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .padding(bottom = 6.dp)
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (state.onTheBlockSeat != null) {
            ClocktowerNotebookPill(
                dotColor = UITableTokens.VoteRed,
                label = "处决台 ${state.onTheBlockSeat}号（${state.onTheBlockVotes}/${state.requiredVotes}票）",
                night = night,
                textColor = if (night) Color(0xFFFFA59E) else UITableTokens.VoteRed,
            )
        }
        if (hasPills) {
            Text(
                text = if (state.selfIsEvil) "邪恶笔记" else "技能本",
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(labelAccent.copy(alpha = if (night) 0.22f else 0.12f))
                    .border(0.6.dp, labelAccent.copy(alpha = if (night) 0.42f else 0.28f), RoundedCornerShape(50))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
                fontSize = UITableTokens.FsMeta,
                fontWeight = FontWeight.SemiBold,
                color = labelAccent,
            )
            state.selfNotePills.forEach { note ->
                ClocktowerNotebookPill(
                    dotColor = labelAccent,
                    label = note,
                    night = night,
                    textColor = textColor,
                )
            }
        }
        if (hasBluffs && !state.demonBluffsText.isNullOrBlank()) {
            ClocktowerNotebookPill(
                dotColor = UITableTokens.Gold,
                label = state.demonBluffsText,
                night = night,
                textColor = textColor,
            )
        }
        if (hasWhispers) {
            val summary = whisperGroups.joinToString(" · ") { group -> group.joinToString("↔") }
            ClocktowerNotebookPill(
                dotColor = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue,
                label = "今日私聊 $summary",
                night = night,
                textColor = textColor,
            )
        }
    }
}

@Composable
private fun ClocktowerNotebookPill(
    dotColor: Color,
    label: String,
    night: Boolean,
    textColor: Color,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (night) UITableTokens.NightControlFill else Color(0xCCFFFFFF))
            .border(0.6.dp, dotColor.copy(alpha = if (night) 0.45f else 0.30f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = label,
            fontSize = UITableTokens.FsMeta,
            fontWeight = FontWeight.Medium,
            color = textColor,
        )
    }
}

@Composable
private fun ClocktowerNudgePill(
    night: Boolean,
    onNudge: () -> Unit,
) {
    var cooling by remember { mutableStateOf(false) }
    LaunchedEffect(cooling) {
        if (cooling) {
            delay(2_000L)
            cooling = false
        }
    }
    val accent = if (night) Color(0xFFE5B869) else Color(0xFFB87A1F)
    Text(
        text = if (cooling) "已催" else "催一下",
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(accent.copy(alpha = if (night) 0.20f else 0.12f))
            .border(0.6.dp, accent.copy(alpha = if (night) 0.42f else 0.28f), RoundedCornerShape(50))
            .alpha(if (cooling) 0.65f else 1f)
            .clickable(enabled = !cooling) {
                cooling = true
                onNudge()
            }
            .padding(horizontal = 9.dp, vertical = 3.dp),
        fontSize = UITableTokens.FsMeta,
        fontWeight = FontWeight.Medium,
        color = accent,
    )
}

@Composable
internal fun ClocktowerRetryStrip(
    retry: UIClocktowerRetryPrompt,
    night: Boolean,
    onRetry: (Boolean) -> Unit,
    onSwapSeat: (() -> Unit)? = null,
) {
    val bg = if (night) Color(0x99352018) else Color(0xE6FFF2EC)
    val stroke = UITableTokens.VoteRed.copy(alpha = if (night) 0.55f else 0.35f)
    val textColor = if (night) Color(0xFFFFD8D0) else Color(0xFF5D211A)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(UIRadiusControl))
            .background(bg)
            .border(0.8.dp, stroke, RoundedCornerShape(UIRadiusControl))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "${retry.seat}号 ${retry.message}（第 ${retry.attempt} 次）",
            modifier = Modifier.weight(1f),
            fontSize = UITableTokens.FsMeta,
            color = textColor,
        )
        Text(
            text = "放弃",
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable { onRetry(false) }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            fontSize = UITableTokens.FsMeta,
            color = textColor.copy(alpha = 0.78f),
        )
        if (onSwapSeat != null) {
            Text(
                text = "换人",
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .border(0.7.dp, textColor.copy(alpha = 0.4f), RoundedCornerShape(50))
                    .clickable(onClick = onSwapSeat)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                fontSize = UITableTokens.FsMeta,
                fontWeight = FontWeight.Medium,
                color = textColor,
            )
        }
        Text(
            text = "重发",
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(UIActionBrush)
                .clickable { onRetry(true) }
                .padding(horizontal = 11.dp, vertical = 4.dp),
            fontSize = UITableTokens.FsMeta,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
    }
}

@Composable
internal fun ClocktowerErrorStrip(
    message: String,
    night: Boolean,
    onOpenSettings: (() -> Unit)? = null,
) {
    val bg = if (night) Color(0x99351C1B) else Color(0xE6FFECEC)
    val color = if (night) Color(0xFFFFB2AE) else UIFriendBarRed
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(UIRadiusControl))
            .background(bg)
            .border(0.8.dp, color.copy(alpha = 0.35f), RoundedCornerShape(UIRadiusControl))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "$message\n这一局的进度已存档，可直接换人或调整设置后继续。",
            fontSize = UITableTokens.FsMeta,
            lineHeight = 18.sp,
            color = color,
        )
        if (onOpenSettings != null) {
            Text(
                text = "换人 / 调整设置",
                fontSize = UITableTokens.FsMeta,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(UIFriendBarRed)
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
internal fun ClocktowerReviewDock(
    winnerLabel: String?,
    totalTokensText: String,
    night: Boolean,
    surface: Color,
    textColor: Color,
    dimColor: Color,
    onOpenReview: () -> Unit,
) {
    val dockShape = RoundedCornerShape(topStart = UIRadiusCard, topEnd = UIRadiusCard)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 14.dp,
                shape = dockShape,
                clip = false,
                ambientColor = UIShadowSoft,
                spotColor = UIShadowSoft,
            )
            .clip(dockShape)
            .background(surface)
            .border(0.8.dp, if (night) UITableTokens.NightStroke else UITableTokens.DayStroke, dockShape)
            .pageInsetsBottom()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = winnerLabel ?: "本局已结束",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
            )
            Text(
                text = totalTokensText,
                fontSize = UITableTokens.FsMeta,
                color = dimColor,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 10.dp,
                    shape = RoundedCornerShape(UIRadiusControl),
                    clip = false,
                    ambientColor = UIBlobBlue,
                    spotColor = UIBlobBlue,
                )
                .clip(RoundedCornerShape(UIRadiusControl))
                .background(UIActionBrush)
                .clickable(onClick = onOpenReview)
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "查看完整魔典复盘",
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
        }
    }
}

@Composable
internal fun ClocktowerTag(text: String, night: Boolean, color: Color) {
    Text(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill)
            .border(
                0.6.dp,
                if (night) UITableTokens.NightControlBorder else UITableTokens.DayControlBorder,
                RoundedCornerShape(50),
            )
            .padding(horizontal = 9.dp, vertical = 3.dp),
        fontSize = UITableTokens.FsMeta,
        fontWeight = FontWeight.Medium,
        color = color,
    )
}

@Composable
internal fun ClocktowerWhisperBanner(
    state: UIClocktowerTableState,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    onEnterSplitView: (() -> Unit)? = null,
) {
    val pair = state.activeWhisperPair
    val isPairing = pair == null && state.phaseLabel == "白天私聊" && state.running && !state.finished
    if (pair == null && !isPairing) return

    val accent = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
    val bg = if (night) Color(0xCC172133) else Color(0xECF0F5FF)
    val border = accent.copy(alpha = if (night) 0.52f else 0.34f)
    val shape = RoundedCornerShape(14.dp)

    if (pair != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .padding(bottom = 6.dp)
                .clip(shape)
                .background(bg)
                .border(0.85.dp, border, shape)
                .padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            UIAvatar(name = pair.nameA, avatarPath = pair.avatarA, size = 24.dp, shape = CircleShape)
            Text(
                text = "${pair.seatA}号 ${pair.nameA}",
                fontSize = UITableTokens.FsName,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = if (night) 0.24f else 0.14f))
                    .border(0.6.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ClocktowerThinkingDot(color = accent)
                Text(
                    text = if (pair.canSeeContent) "私聊中" else "角落密谈",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                )
            }
            Text(
                text = "${pair.seatB}号 ${pair.nameB}",
                fontSize = UITableTokens.FsName,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            UIAvatar(name = pair.nameB, avatarPath = pair.avatarB, size = 24.dp, shape = CircleShape)
            if (onEnterSplitView != null) {
                Text(
                    text = "分房",
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent.copy(alpha = if (night) 0.24f else 0.14f))
                        .clickable(onClick = onEnterSplitView)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                )
            }
        }
    } else {
        val waiting = state.waiting
        val progressText = if (waiting != null && waiting.total > 0) {
            "自由私聊配对中（${waiting.done}/${waiting.total}）"
        } else {
            "自由私聊阶段：玩家正在挑选悄悄话对象…"
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .padding(bottom = 6.dp)
                .clip(shape)
                .background(bg)
                .border(0.85.dp, border, shape)
                .padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ClocktowerThinkingDot(color = accent)
            Text(
                text = progressText,
                fontSize = UITableTokens.FsMeta,
                fontWeight = FontWeight.Medium,
                color = textColor,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "白天私聊",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
            )
        }
    }
}

@Composable
internal fun ClocktowerCheatStrip(night: Boolean) {
    val shape = RoundedCornerShape(UIRadiusControl)
    val accent = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .padding(bottom = 6.dp)
            .clip(shape)
            .background(UITableTokens.SelfBlue.copy(alpha = if (night) 0.22f else 0.08f))
            .border(0.7.dp, UITableTokens.SelfBlue.copy(alpha = if (night) 0.42f else 0.22f), shape)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Text(
            text = "思考气泡已打开：桌上浮的是 AI 的心里话，这等于读心，打出来的结果别当真。",
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            color = if (night) Color(0xFFB9C8FF) else accent,
        )
    }
}

@Composable
internal fun ClocktowerThinkingDot(color: Color) {
    val transition = rememberInfiniteTransition(label = "ct_thinking")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ct_alpha",
    )
    Box(
        modifier = Modifier
            .size(8.dp)
            .background(color.copy(alpha = alpha), CircleShape),
    )
}
