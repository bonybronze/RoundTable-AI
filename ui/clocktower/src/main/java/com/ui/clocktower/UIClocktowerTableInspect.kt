package com.ui.clocktower

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ui.clocktower.data.UIClocktowerBubble
import com.ui.clocktower.data.UIClocktowerBubbleKind
import com.ui.clocktower.data.UIClocktowerPlayerMark
import com.ui.clocktower.data.UIClocktowerSeat
import com.ui.clocktower.data.UIClocktowerTableState
import com.ui.clocktower.data.accentColor
import com.ui.common.UIAvatar
import com.ui.common.table.UITableTokens
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UIShadowSoft
import kotlinx.coroutines.delay

/**
 * 点击座位头像弹出的「玩家档案 + 手动贴身份记号 + TA 的发言与投票记录」弹窗。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClocktowerSeatDossierDialog(
    seat: UIClocktowerSeat,
    state: UIClocktowerTableState,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    manualMark: UIClocktowerPlayerMark?,
    onSetMark: (UIClocktowerPlayerMark?) -> Unit,
    onDismiss: () -> Unit,
) {
    val surface = if (night) UITableTokens.NightSurface else UITableTokens.DaySurface
    val border = if (night) UITableTokens.NightStroke else UITableTokens.DayStroke
    val canMark = !state.spectating && !state.isStoryteller && !state.finished && !seat.isHuman && !seat.isKnownEvilMate

    val seatEntries = remember(state.bubbles, seat.seat) {
        state.bubbles.filter { it.seat == seat.seat }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .shadow(16.dp, RoundedCornerShape(UIRadiusCard), clip = false, UIShadowSoft, UIShadowSoft)
                .clip(RoundedCornerShape(UIRadiusCard))
                .background(surface)
                .border(0.8.dp, border, RoundedCornerShape(UIRadiusCard))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UIAvatar(
                    name = seat.name,
                    avatarPath = seat.avatarPath,
                    size = 42.dp,
                    shape = CircleShape,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "${seat.seat} 号 ${seat.name}",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (seat.isHuman) {
                            ClocktowerDossierTag("你", if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue, night)
                        }
                        if (seat.isOnTheBlock) {
                            ClocktowerDossierTag("处决台", UITableTokens.VoteRed, night)
                        }
                        if (seat.whisperPartnerSeat != null) {
                            ClocktowerDossierTag("私聊↔${seat.whisperPartnerSeat}号", if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue, night)
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val statusText = when {
                            seat.isPseudoDead -> "假死中（真身存活）"
                            seat.alive -> "存活中"
                            seat.ghostVoteAvailable -> "已亡（余幽灵票）"
                            else -> "已亡（幽灵票已用）"
                        }
                        Text(
                            text = statusText,
                            fontSize = UITableTokens.FsMeta,
                            color = if (seat.alive) (if (night) UITableTokens.TealNight else UITableTokens.Teal) else UITableTokens.FateRed,
                        )
                        val roleLabel = when {
                            seat.trueRoleLabel.isNotBlank() && seat.trueRoleLabel != seat.apparentRoleLabel ->
                                "${seat.trueRoleLabel}（自认：${seat.apparentRoleLabel}）"
                            seat.trueRoleLabel.isNotBlank() -> seat.trueRoleLabel
                            seat.apparentRoleLabel.isNotBlank() -> seat.apparentRoleLabel
                            else -> null
                        }
                        roleLabel?.let { role ->
                            val roleAccent = when {
                                seat.team != com.ui.clocktower.data.UIClocktowerTeam.UNKNOWN ->
                                    seat.team.accentColor(night)
                                seat.isKnownEvilMate -> UITableTokens.FateRed
                                night -> UITableTokens.SelfBlueNight
                                else -> UITableTokens.SelfBlue
                            }
                            ClocktowerDossierTag(
                                text = role,
                                accent = roleAccent,
                                night = night,
                            )
                        }
                        if (seat.poisoned) ClocktowerDossierTag("中毒", UITableTokens.PoisonPurple, night)
                        if (seat.drunk) ClocktowerDossierTag("醉酒", UITableTokens.Amber, night)
                        if (seat.isRedHerring) ClocktowerDossierTag("天敌干扰", UITableTokens.Amber, night)
                        if (seat.isProtected) ClocktowerDossierTag("受保护", if (night) UITableTokens.TealNight else UITableTokens.Teal, night)
                        if (seat.isExecutionProtected) ClocktowerDossierTag("处决免死", if (night) UITableTokens.TealNight else UITableTokens.Teal, night)
                        if (seat.witchCursed) ClocktowerDossierTag("女巫诅咒", Color(0xFF9E3A63), night)
                        if (!seat.madRoleLabel.isNullOrBlank()) ClocktowerDossierTag("疯狂:${seat.madRoleLabel}", Color(0xFFD14B8F), night)
                        if (seat.isEvilConverted) ClocktowerDossierTag("转邪", UITableTokens.FateRed, night)
                        if (seat.isGrandmotherChild) ClocktowerDossierTag("祖母孙子", if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue, night)
                        if (seat.isGoodTwin) ClocktowerDossierTag("善良双子", if (night) UITableTokens.TealNight else UITableTokens.Teal, night)
                        seat.butlerMasterSeat?.let { master -> ClocktowerDossierTag("主人:${master}号", dimColor, night) }
                        if (seat.vigormortisRetained) ClocktowerDossierTag("亡骨留能", UITableTokens.FateRed, night)
                        seat.usedAbilityLabel?.let { used -> ClocktowerDossierTag(used, dimColor, night) }
                    }
                    val model = seat.modelLabel.substringAfter(" · ", seat.modelLabel).trim()
                    if (model.isNotEmpty() && model != "人类") {
                        Text(
                            text = "模型：${model.substringAfterLast('/')}",
                            fontSize = 10.5.sp,
                            color = dimColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (seat.roleAbilityLabel.isNotBlank()) {
                Text(
                    text = seat.roleAbilityLabel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = textColor,
                )
            }

            if (canMark) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "我的身份记号",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = textColor,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "仅自己可见，挂在头像角标",
                            fontSize = 10.5.sp,
                            color = dimColor,
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        UIClocktowerPlayerMark.entries.forEach { mark ->
                            val selected = manualMark == mark
                            val accent = if (mark.hostile) UITableTokens.FateRed else if (night) UITableTokens.TealNight else UITableTokens.Teal
                            Text(
                                text = mark.label,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (selected) accent.copy(alpha = if (night) 0.32f else 0.18f)
                                        else if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill,
                                    )
                                    .border(
                                        0.7.dp,
                                        if (selected) accent else if (night) UITableTokens.NightControlBorder else UITableTokens.DayControlBorder,
                                        RoundedCornerShape(50),
                                    )
                                    .clickable { onSetMark(if (selected) null else mark) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                fontSize = UITableTokens.FsMeta,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) accent else textColor,
                            )
                        }
                        if (manualMark != null) {
                            Text(
                                text = "清除",
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill)
                                    .clickable { onSetMark(null) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                fontSize = UITableTokens.FsMeta,
                                color = dimColor,
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "TA 的发言与投票（${seatEntries.size} 条）",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                )
                if (seatEntries.isEmpty()) {
                    Text(
                        text = "截至目前还没有 TA 的可见发言或投票记录。",
                        fontSize = 12.sp,
                        color = dimColor,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        seatEntries.forEach { entry ->
                            val tagColor = when (entry.kind) {
                                UIClocktowerBubbleKind.WHISPER -> if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
                                UIClocktowerBubbleKind.SECRET -> if (night) UITableTokens.TealNight else UITableTokens.Teal
                                UIClocktowerBubbleKind.NOMINATION, UIClocktowerBubbleKind.VOTE -> UITableTokens.VoteRed
                                else -> UITableTokens.Gold
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "第 ${entry.day} 天",
                                        fontSize = 10.5.sp,
                                        color = dimColor,
                                    )
                                    ClocktowerDossierTag(entry.scopeTag.ifBlank { "发言" }, tagColor, night)
                                }
                                Text(
                                    text = entry.text,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = textColor,
                                )
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(UIRadiusControl))
                    .background(if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill)
                    .border(
                        0.7.dp,
                        if (night) UITableTokens.NightControlBorder else UITableTokens.DayControlBorder,
                        RoundedCornerShape(UIRadiusControl),
                    )
                    .clickable(onClick = onDismiss)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "关闭",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = textColor,
                )
            }
        }
    }
}

@Composable
private fun ClocktowerDossierTag(text: String, accent: Color, night: Boolean) {
    Text(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(accent.copy(alpha = if (night) 0.24f else 0.13f))
            .padding(horizontal = 7.dp, vertical = 1.5.dp),
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        color = accent,
    )
}

/**
 * 关键公开事件短横幅（天亮死讯 / 平安夜 / 猎手开枪 / 贞洁者神迹 / 黄昏处决）：不吃触控、2.2 秒自动收起。
 */
@Composable
internal fun ClocktowerKeyEventBanner(
    bubbles: List<UIClocktowerBubble>,
    night: Boolean,
    modifier: Modifier = Modifier,
) {
    var seenId by remember { mutableStateOf(bubbles.lastOrNull()?.id) }
    var banner by remember { mutableStateOf<Pair<String, Color>?>(null) }

    val latest = bubbles.lastOrNull()
    LaunchedEffect(latest?.id) {
        if (latest == null) {
            seenId = null
            return@LaunchedEffect
        }
        if (latest.id == seenId) return@LaunchedEffect
        seenId = latest.id
        val candidate = parseClocktowerKeyEvent(latest)
        if (candidate != null) {
            banner = candidate
            delay(2200)
            if (banner == candidate) banner = null
        }
    }

    AnimatedVisibility(
        visible = banner != null,
        enter = fadeIn() + slideInVertically { -it / 2 },
        exit = fadeOut() + slideOutVertically { -it / 2 },
        modifier = modifier,
    ) {
        val (text, accent) = banner ?: return@AnimatedVisibility
        val bg = if (night) Color(0xEE1F1916) else Color(0xF5FFFDF8)
        Row(
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 10.dp)
                .shadow(12.dp, RoundedCornerShape(50), clip = false, UIShadowSoft, UIShadowSoft)
                .clip(RoundedCornerShape(50))
                .background(bg)
                .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(50))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
            Text(
                text = text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (night) UITableTokens.NightText else Color(0xFF1F1914),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal fun parseClocktowerKeyEvent(bubble: UIClocktowerBubble): Pair<String, Color>? {
    if (bubble.kind != UIClocktowerBubbleKind.STORYTELLER) return null
    val text = bubble.text.trim()
    return when {
        text.contains("平安夜") -> text to UITableTokens.HealGreen
        text.contains("倒下了") || text.contains("当场死亡") || text.contains("被送上处决台") ->
            text to UITableTokens.FateRed
        text.contains("贞洁者") || text.contains("神迹") -> text to UITableTokens.Gold
        text.contains("市长") -> text to UITableTokens.Gold
        else -> null
    }
}
