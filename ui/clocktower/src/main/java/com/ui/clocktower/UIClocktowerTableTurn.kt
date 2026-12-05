package com.ui.clocktower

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.clocktower.data.UIClocktowerHumanAction
import com.ui.common.UIAvatar
import com.ui.common.pageInsetsBottom
import com.ui.common.table.UITableTokens
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIBlobBlue
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UIShadowSoft

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClocktowerTurnPanel(
    action: UIClocktowerHumanAction,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    surface: Color,
    draftText: String = "",
    onDraftChange: (String) -> Unit = {},
    onSubmitTarget: (Int?) -> Unit,
    onSubmitPair: (Int, Int) -> Unit,
    onSubmitVote: (Boolean) -> Unit,
    onSubmitText: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dockShape = RoundedCornerShape(topStart = UIRadiusCard, topEnd = UIRadiusCard)
    val accent = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
    val ctrlFill = if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill
    val ctrlBorder = if (night) UITableTokens.NightControlBorder else UITableTokens.DayControlBorder

    Column(
        modifier = modifier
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
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (action) {
            is UIClocktowerHumanAction.PickTarget -> {
                Text(
                    text = action.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                )
                if (action.subtitle.isNotBlank()) {
                    Text(
                        text = action.subtitle,
                        fontSize = UITableTokens.FsMeta,
                        color = dimColor,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    action.targets.forEach { t ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(accent.copy(alpha = if (night) 0.22f else 0.12f))
                                .border(0.75.dp, accent.copy(alpha = if (night) 0.48f else 0.28f), RoundedCornerShape(50))
                                .clickable { onSubmitTarget(t.seat) }
                                .padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            UIAvatar(name = t.name, avatarPath = t.avatarPath, size = 20.dp, shape = CircleShape)
                            Text(
                                text = "${t.seat}号 ${t.name}",
                                fontSize = UITableTokens.FsName,
                                fontWeight = FontWeight.SemiBold,
                                color = accent,
                            )
                        }
                    }
                    if (action.allowPass) {
                        Text(
                            text = "跳过 / 不选",
                            fontSize = UITableTokens.FsName,
                            fontWeight = FontWeight.Medium,
                            color = dimColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(ctrlFill)
                                .border(0.75.dp, ctrlBorder, RoundedCornerShape(50))
                                .clickable { onSubmitTarget(null) }
                                .padding(horizontal = 13.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            is UIClocktowerHumanAction.PickPair -> {
                val chosen = remember(action) { mutableStateListOf<Int>() }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = action.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor,
                    )
                    ClocktowerTag(
                        text = "已选 ${chosen.size}/2",
                        night = night,
                        color = accent,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    action.targets.forEach { t ->
                        val picked = t.seat in chosen
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (picked) accent
                                    else accent.copy(alpha = if (night) 0.18f else 0.10f),
                                )
                                .border(
                                    0.75.dp,
                                    accent.copy(alpha = if (picked) 0f else if (night) 0.42f else 0.25f),
                                    RoundedCornerShape(50),
                                )
                                .clickable {
                                    if (picked) chosen.remove(t.seat)
                                    else if (chosen.size < 2) chosen.add(t.seat)
                                }
                                .padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            UIAvatar(name = t.name, avatarPath = t.avatarPath, size = 20.dp, shape = CircleShape)
                            Text(
                                text = "${t.seat}号 ${t.name}",
                                fontSize = UITableTokens.FsName,
                                fontWeight = FontWeight.SemiBold,
                                color = if (picked) Color.White else accent,
                            )
                        }
                    }
                }
                if (chosen.size == 2) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(UIRadiusControl))
                            .background(UIActionBrush)
                            .clickable { onSubmitPair(chosen[0], chosen[1]) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "确认查验 ${chosen[0]}号 与 ${chosen[1]}号",
                            fontSize = UITableTokens.FsAction,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                }
            }

            is UIClocktowerHumanAction.ClockwiseVote -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${action.nominatorSeat} 号提名 ${action.nomineeSeat} 号",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor,
                    )
                    Text(
                        text = "${action.yesSoFar} / ${action.requiredVotes} 票",
                        fontSize = UITableTokens.FsName,
                        fontWeight = FontWeight.Bold,
                        color = UITableTokens.VoteRed,
                    )
                }
                val fraction = if (action.requiredVotes > 0) {
                    (action.yesSoFar.toFloat() / action.requiredVotes.toFloat()).coerceIn(0f, 1f)
                } else 0f
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(ctrlFill),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(UITableTokens.VoteRed),
                    )
                }
                val note = when {
                    action.mustAbstainByButler -> "受【管家】能力约束：主人未投赞成票，本轮只能弃权"
                    action.isGhostVote -> "你已死亡，投赞成将消耗本局唯一 1 枚幽灵票"
                    else -> "顺时针投票轮到你表态"
                }
                Text(text = note, fontSize = UITableTokens.FsMeta, color = dimColor)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!action.mustAbstainByButler) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .shadow(
                                    elevation = 8.dp,
                                    shape = RoundedCornerShape(UIRadiusControl),
                                    clip = false,
                                    ambientColor = UIBlobBlue,
                                    spotColor = UIBlobBlue,
                                )
                                .clip(RoundedCornerShape(UIRadiusControl))
                                .background(UITableTokens.VoteRed)
                                .clickable { onSubmitVote(true) }
                                .padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (action.isGhostVote) "举起幽灵票" else "投赞成票",
                                fontSize = UITableTokens.FsAction,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(UIRadiusControl))
                            .background(ctrlFill)
                            .border(0.75.dp, ctrlBorder, RoundedCornerShape(UIRadiusControl))
                            .clickable { onSubmitVote(false) }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "弃权",
                            fontSize = UITableTokens.FsAction,
                            fontWeight = FontWeight.Medium,
                            color = textColor,
                        )
                    }
                }
            }

            is UIClocktowerHumanAction.Speak -> {
                var input by rememberSaveable(action.title) { mutableStateOf(draftText) }
                LaunchedEffect(action, draftText) {
                    if (input.isEmpty() && draftText.isNotEmpty()) {
                        input = draftText
                    }
                }
                Text(
                    text = action.title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(ctrlFill)
                            .border(0.75.dp, ctrlBorder, RoundedCornerShape(50))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        if (input.isEmpty()) {
                            Text(
                                text = action.hint,
                                fontSize = 13.sp,
                                color = dimColor.copy(alpha = 0.72f),
                            )
                        }
                        BasicTextField(
                            value = input,
                            onValueChange = {
                                input = it
                                onDraftChange(it)
                            },
                            textStyle = TextStyle(fontSize = 13.5.sp, color = textColor),
                            cursorBrush = SolidColor(accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.width(0.dp))
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(UIActionBrush)
                            .clickable {
                                val sent = input.trim().ifEmpty { "我先听大家盘一下信息。" }
                                input = ""
                                onDraftChange("")
                                onSubmitText(sent)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "发送",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ClocktowerDraftDock(
    draft: String,
    night: Boolean,
    textColor: Color,
    dimColor: Color,
    surface: Color,
    hint: String = "先记两句发言思路，轮到你会自动填上...",
    onDraftChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dockShape = RoundedCornerShape(topStart = UIRadiusCard, topEnd = UIRadiusCard)
    val ctrlFill = if (night) UITableTokens.NightControlFill else UITableTokens.DayControlFill
    val ctrlBorder = if (night) UITableTokens.NightControlBorder else UITableTokens.DayControlBorder
    val accent = if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue

    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(10.dp, dockShape, ambientColor = UIShadowSoft, spotColor = UIShadowSoft)
            .clip(dockShape)
            .background(surface)
            .pageInsetsBottom()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "草稿",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = dimColor,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(50))
                .background(ctrlFill)
                .border(0.75.dp, ctrlBorder, RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 9.dp),
        ) {
            if (draft.isEmpty()) {
                Text(
                    text = hint,
                    fontSize = 12.5.sp,
                    color = dimColor.copy(alpha = 0.68f),
                )
            }
            BasicTextField(
                value = draft,
                onValueChange = onDraftChange,
                textStyle = TextStyle(fontSize = 13.sp, color = textColor),
                cursorBrush = SolidColor(accent),
                maxLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
