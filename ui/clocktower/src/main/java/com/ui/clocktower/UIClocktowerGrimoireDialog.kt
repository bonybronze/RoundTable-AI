package com.ui.clocktower

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ui.clocktower.data.UIClocktowerBubbleKind
import com.ui.clocktower.data.UIClocktowerPlayerMark
import com.ui.clocktower.data.UIClocktowerScriptRole
import com.ui.clocktower.data.UIClocktowerSeat
import com.ui.clocktower.data.UIClocktowerTableState
import com.ui.clocktower.data.UIClocktowerTeam
import com.ui.clocktower.data.accentColor
import com.ui.common.UIAvatar
import com.ui.common.table.UITableTokens
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UIShadowSoft
import com.ui.common.theme.UIUnderlineTabItem
import com.ui.common.theme.UIUnderlineTabs

internal data class ClocktowerSeatLedgerStats(
    val speechCount: Int = 0,
    val whisperCount: Int = 0,
    val nominatedCount: Int = 0,
    val wasNominatedCount: Int = 0,
    val yesVotesCount: Int = 0,
)

internal fun buildClocktowerSeatLedgerStats(
    state: UIClocktowerTableState,
): Map<Int, ClocktowerSeatLedgerStats> {
    val result = mutableMapOf<Int, ClocktowerSeatLedgerStats>()
    for (s in state.seats) {
        val speeches = state.bubbles.count { it.seat == s.seat && it.kind == UIClocktowerBubbleKind.SPEECH }
        val whispers = state.bubbles.count { it.seat == s.seat && it.kind == UIClocktowerBubbleKind.WHISPER }
        val nominated = state.nominations.count { it.nominatorSeat == s.seat }
        val wasNominated = state.nominations.count { it.nomineeSeat == s.seat }
        val yesVotes = state.nominations.count { s.seat in it.yesVoters }
        result[s.seat] = ClocktowerSeatLedgerStats(
            speechCount = speeches,
            whisperCount = whispers,
            nominatedCount = nominated,
            wasNominatedCount = wasNominated,
            yesVotesCount = yesVotes,
        )
    }
    return result
}

internal fun filterClocktowerScriptRoles(
    roles: List<UIClocktowerScriptRole>,
    teamFilter: UIClocktowerTeam?,
): List<UIClocktowerScriptRole> = if (teamFilter == null) roles else roles.filter { it.team == teamFilter }

/**
 * 魔典双页签弹窗：
 * - Tab 0「版型角色」：展示《暗流涌动》全部 22 个角色、夜序与技能说明，以及当前人数基础配比；
 * - Tab 1「对局台账」：汇总局势概览、逐席身份/手贴记号与发言/投票统计、提名处决记录与公开大事记。
 */
@Composable
internal fun ClocktowerGrimoireDialog(
    state: UIClocktowerTableState,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    manualMarks: Map<Int, UIClocktowerPlayerMark>,
    onInspectSeat: (UIClocktowerSeat) -> Unit,
    onDismiss: () -> Unit,
) {
    val surface = if (night) UITableTokens.NightSurface else UITableTokens.DaySurface
    val border = if (night) UITableTokens.NightStroke else UITableTokens.DayStroke
    val isObserver = state.spectating || state.isStoryteller
    val defaultTab = if (isObserver || state.finished) 1 else 0
    var activeTab by rememberSaveable(state.gameId, isObserver, state.finished) {
        mutableIntStateOf(defaultTab)
    }
    val ledgerStats = remember(state.seats, state.bubbles, state.nominations) {
        buildClocktowerSeatLedgerStats(state)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .shadow(16.dp, RoundedCornerShape(UIRadiusCard), clip = false, UIShadowSoft, UIShadowSoft)
                .clip(RoundedCornerShape(UIRadiusCard))
                .background(surface)
                .border(0.8.dp, border, RoundedCornerShape(UIRadiusCard))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isObserver || state.finished) "说书人魔典" else "魔典图鉴与台账",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor,
                    )
                    Text(
                        text = "${state.scriptTitle} · 第 ${state.day} 天 · ${state.phaseLabel}",
                        fontSize = 11.5.sp,
                        color = dimColor,
                    )
                }
                Text(
                    text = "关闭",
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = textColor,
                )
            }

            UIUnderlineTabs(
                tabs = listOf(
                    UIUnderlineTabItem("0", "版型角色", count = state.scriptRoles.size.takeIf { it > 0 }),
                    UIUnderlineTabItem("1", "对局台账", count = state.nominations.size.takeIf { it > 0 }),
                ),
                selectedKey = activeTab.toString(),
                onSelect = { activeTab = it.toIntOrNull() ?: 0 },
                horizontalSpacing = 22.dp,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 470.dp),
            ) {
                if (activeTab == 0) {
                    ScriptRolesTabContent(
                        state = state,
                        night = night,
                        textColor = textColor,
                        dimColor = dimColor,
                    )
                } else {
                    LedgerTabContent(
                        state = state,
                        ledgerStats = ledgerStats,
                        manualMarks = manualMarks,
                        night = night,
                        textColor = textColor,
                        dimColor = dimColor,
                        onInspectSeat = onInspectSeat,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScriptRolesTabContent(
    state: UIClocktowerTableState,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
) {
    var teamFilter by rememberSaveable { mutableStateOf<UIClocktowerTeam?>(null) }
    val filteredRoles = remember(state.scriptRoles, teamFilter) {
        filterClocktowerScriptRoles(state.scriptRoles, teamFilter)
    }
    val observerOrEnded = state.spectating || state.isStoryteller || state.finished
    val activeRoleNames = remember(state.seats, observerOrEnded) {
        if (observerOrEnded) {
            state.seats.flatMap { listOf(it.trueRoleLabel, it.apparentRoleLabel) }.filter { it.isNotBlank() }.toSet()
        } else {
            emptySet()
        }
    }
    val ctrlFill = if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill
    val accent = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.distributionLabel.isNotBlank() || !state.demonBluffsText.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(UIRadiusControl))
                    .background(ctrlFill)
                    .padding(horizontal = 11.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (state.distributionLabel.isNotBlank()) {
                    Text(
                        text = state.distributionLabel,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = textColor,
                    )
                }
                if (!state.demonBluffsText.isNullOrBlank()) {
                    Text(
                        text = state.demonBluffsText,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = UITableTokens.FateRed,
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val filters = listOf<Pair<String, UIClocktowerTeam?>>(
                "全部 (${state.scriptRoles.size})" to null,
                "镇民" to UIClocktowerTeam.TOWNSFOLK,
                "外来者" to UIClocktowerTeam.OUTSIDER,
                "爪牙" to UIClocktowerTeam.MINION,
                "恶魔" to UIClocktowerTeam.DEMON,
            )
            filters.forEach { (label, team) ->
                val selected = teamFilter == team
                val chipAccent = team?.accentColor(night) ?: accent
                Text(
                    text = label,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) chipAccent.copy(alpha = if (night) 0.30f else 0.16f) else ctrlFill)
                        .border(
                            0.7.dp,
                            if (selected) chipAccent else Color.Transparent,
                            RoundedCornerShape(50),
                        )
                        .clickable { teamFilter = team }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) chipAccent else dimColor,
                )
            }
        }

        val orderedTeams = listOf(
            UIClocktowerTeam.TOWNSFOLK to "镇民",
            UIClocktowerTeam.OUTSIDER to "外来者",
            UIClocktowerTeam.MINION to "爪牙",
            UIClocktowerTeam.DEMON to "恶魔",
        )
        orderedTeams.forEach { (team, teamLabel) ->
            val group = filteredRoles.filter { it.team == team }
            if (group.isEmpty()) return@forEach
            val teamAccent = teamColor(team, night)
            Text(
                text = "$teamLabel · ${group.size}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = teamAccent,
                modifier = Modifier.padding(top = 2.dp),
            )
            group.forEach { role ->
                val isSelfRole = !observerOrEnded && state.selfRoleLabel == role.name
                val inGame = observerOrEnded && role.name in activeRoleNames
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ctrlFill)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = role.name,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = teamAccent,
                        )
                        Text(
                            text = role.enName,
                            fontSize = 11.sp,
                            color = dimColor,
                        )
                        if (role.firstNightOrder != null) {
                            MiniPill("首夜 #${role.firstNightOrder}", accent, night)
                        }
                        if (role.otherNightOrder != null) {
                            MiniPill("他夜 #${role.otherNightOrder}", if (night) UITableTokens.TealNight else UITableTokens.Teal, night)
                        }
                        if (isSelfRole) {
                            MiniPill("你的身份", accent, night)
                        } else if (inGame) {
                            MiniPill("本局在场", teamAccent, night)
                        }
                    }
                    Text(
                        text = role.abilitySummary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = textColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun LedgerTabContent(
    state: UIClocktowerTableState,
    ledgerStats: Map<Int, ClocktowerSeatLedgerStats>,
    manualMarks: Map<Int, UIClocktowerPlayerMark>,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    onInspectSeat: (UIClocktowerSeat) -> Unit,
) {
    val ctrlFill = if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill
    val accent = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
    val aliveCount = state.seats.count { it.alive }
    val ghostAvailableCount = state.seats.count { !it.alive && it.ghostVoteAvailable }
    val observerOrEnded = state.spectating || state.isStoryteller || state.finished

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. 局势总览卡
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(UIRadiusControl))
                .background(ctrlFill)
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "存活 $aliveCount / ${state.seats.size} 人 · 可用幽灵票 $ghostAvailableCount 枚 · 处决阈值 ${state.requiredVotes} 票",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
            )
            val blockText = state.onTheBlockSeat?.let { b ->
                "当前处决台：$b 号（${state.onTheBlockVotes} 票）"
            } ?: "当前处决台：暂无人选"
            Text(
                text = blockText,
                fontSize = 11.5.sp,
                color = if (state.onTheBlockSeat != null) UITableTokens.VoteRed else dimColor,
            )
            val whisperGroups = state.whisperRoomGroupsToday.ifEmpty {
                state.whisperPairsToday.map { listOf(it.first, it.second) }
            }
            if (whisperGroups.isNotEmpty()) {
                val pairLine = whisperGroups.joinToString("、") { group -> group.joinToString("↔") { "${it}号" } }
                Text(
                    text = "今日私聊配对：$pairLine",
                    fontSize = 11.5.sp,
                    color = accent,
                )
            }
            if (!state.demonBluffsText.isNullOrBlank()) {
                Text(
                    text = state.demonBluffsText,
                    fontSize = 11.5.sp,
                    color = UITableTokens.FateRed,
                )
            }
        }

        // 2. 席位台账
        Text(
            text = "席位台账（点击看发言详情）",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = textColor,
        )
        state.seats.sortedBy { it.seat }.forEach { seat ->
            val stats = ledgerStats[seat.seat] ?: ClocktowerSeatLedgerStats()
            val mark = if (!observerOrEnded) manualMarks[seat.seat] else null
            val roleText = when {
                seat.trueRoleLabel.isNotBlank() && seat.trueRoleLabel != seat.apparentRoleLabel ->
                    "${seat.trueRoleLabel}（自认：${seat.apparentRoleLabel}）"
                seat.trueRoleLabel.isNotBlank() -> seat.trueRoleLabel
                seat.apparentRoleLabel.isNotBlank() -> seat.apparentRoleLabel
                mark != null -> "标记：${mark.label}"
                else -> "身份未公开"
            }
            val flags = seat.statusFlagLabels(isReview = false).joinToString(" · ")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ctrlFill)
                    .clickable { onInspectSeat(seat) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.Top,
            ) {
                UIAvatar(
                    name = seat.name,
                    avatarPath = seat.avatarPath,
                    size = 30.dp,
                    shape = CircleShape,
                    modifier = Modifier.alpha(if (seat.alive) 1f else 0.45f),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "${seat.seat}号 ${seat.name}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (seat.isHuman) MiniPill("你", accent, night)
                        if (seat.isOnTheBlock) MiniPill("处决台", UITableTokens.VoteRed, night)
                        if (seat.poisoned) MiniPill("毒", UITableTokens.PoisonPurple, night)
                        if (seat.drunk) MiniPill("醉", UITableTokens.Amber, night)
                        if (seat.isPseudoDead) MiniPill("假死", UITableTokens.PoisonPurple, night)
                    }
                    Text(
                        text = if (flags.isNotEmpty()) "$roleText · $flags" else roleText,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (seat.team != UIClocktowerTeam.UNKNOWN) {
                            teamColor(seat.team, night)
                        } else if (mark != null) {
                            if (mark.hostile) UITableTokens.VoteRed else accent
                        } else {
                            dimColor
                        },
                    )
                    if (seat.roleAbilityLabel.isNotBlank()) {
                        Text(
                            text = seat.roleAbilityLabel,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = dimColor,
                        )
                    }
                    Text(
                        text = "公聊 ${stats.speechCount} · 私聊 ${stats.whisperCount} · 提名 ${stats.nominatedCount} / 被提 ${stats.wasNominatedCount} · 赞成票 ${stats.yesVotesCount}",
                        fontSize = 10.5.sp,
                        color = dimColor.copy(alpha = 0.85f),
                    )
                }
            }
        }

        // 3. 提名与投票台账
        Text(
            text = "提名与投票记录（${state.nominations.size} 次）",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = textColor,
            modifier = Modifier.padding(top = 2.dp),
        )
        if (state.nominations.isEmpty()) {
            Text(
                text = "本局暂未发生提名与投票。",
                fontSize = 11.5.sp,
                color = dimColor,
            )
        } else {
            state.nominations.asReversed().forEach { n ->
                val result = when {
                    n.virginTriggered -> "触发【贞洁者】神迹，提名者立即处决"
                    n.putOnBlock -> "登上处决台（${n.yesVoters.size}/${n.requiredVotes} 票）"
                    n.yesVoters.size < n.requiredVotes -> "未过半（${n.yesVoters.size}/${n.requiredVotes} 票）"
                    else -> "未替换（${n.yesVoters.size}/${n.requiredVotes} 票）"
                }
                val votersText = if (n.yesVoters.isEmpty()) "无人举手" else n.yesVoters.sorted().joinToString("、") { "${it}号" }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ctrlFill)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "第 ${n.day} 天 · ${n.nominatorSeat}号 提名 ${n.nomineeSeat}号",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor,
                    )
                    Text(
                        text = result,
                        fontSize = 11.sp,
                        color = if (n.putOnBlock || n.virginTriggered) UITableTokens.VoteRed else dimColor,
                    )
                    if (!n.virginTriggered) {
                        Text(
                            text = "赞成票：$votersText",
                            fontSize = 10.5.sp,
                            color = dimColor,
                        )
                    }
                }
            }
        }

        // 4. 公开局势大事记
        if (state.publicEvents.isNotEmpty()) {
            Text(
                text = "公开大事记（${state.publicEvents.size} 条）",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
                modifier = Modifier.padding(top = 2.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ctrlFill)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                state.publicEvents.asReversed().forEach { ev ->
                    Text(
                        text = "• $ev",
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = textColor.copy(alpha = 0.88f),
                    )
                }
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun MiniPill(text: String, accent: Color, night: Boolean) {
    Text(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(accent.copy(alpha = if (night) 0.24f else 0.13f))
            .padding(horizontal = 6.dp, vertical = 1.dp),
        fontSize = 9.5.sp,
        fontWeight = FontWeight.SemiBold,
        color = accent,
    )
}

private fun teamColor(team: UIClocktowerTeam, night: Boolean): Color = team.accentColor(night)
