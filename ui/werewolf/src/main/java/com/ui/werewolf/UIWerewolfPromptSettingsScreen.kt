package com.ui.werewolf

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIDialogButtons
import com.ui.common.theme.UIFieldFill
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIIosDialog
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UITopBar
import com.ui.common.theme.uiCard
import com.ui.common.pageInsets
import com.ui.werewolf.data.UIWerewolfPromptState

/**
 * 提示词微调。
 *
 * 内置提示词是「一套通用打法」，但每个玩家口味不同：有人嫌狼人太软，
 * 有人嫌预言家话太少，有人想看狼人互相甩锅。这些没法用开关解决，
 * 只能让玩家自己写一段。
 *
 * 两段分开存：**全局**（所有板子都生效）和**当前板子**（只对这张板子生效）。
 * 12 人守卫局和 6 人快局该用不同的打法，这一点很实际。
 *
 * 写进去的这段会拼在每个座位的 system prompt **最后**——位置在那里，
 * 玩家写的话才压得过内置的默认打法。
 */
@Composable
fun UIWerewolfPromptSettingsScreen(
    state: UIWerewolfPromptState,
    onSave: (global: String, board: String) -> Unit,
    onClearGlobal: () -> Unit,
    onClearBoard: () -> Unit,
    onBack: () -> Unit,
) {
    var global by rememberSaveable(state.boardKey) { mutableStateOf(state.global) }
    var board by rememberSaveable(state.boardKey) { mutableStateOf(state.board) }
    var showDiscardConfirm by remember { mutableStateOf(false) }

    val dirty = global != state.global || board != state.board
    val requestBack = { if (dirty) showDiscardConfirm = true else onBack() }
    BackHandler(enabled = dirty) { showDiscardConfirm = true }

    if (showDiscardConfirm) {
        UIIosDialog(
            title = "放弃未保存的修改？",
            onDismiss = { showDiscardConfirm = false },
            actions = {
                UIDialogButtons(
                    confirmText = "保存",
                    onConfirm = {
                        showDiscardConfirm = false
                        onSave(global, board)
                    },
                    cancelText = "放弃",
                    onCancel = {
                        showDiscardConfirm = false
                        onBack()
                    }
                )
            }
        )
    }

    UIGradientBackground(modifier = Modifier.pageInsets()) {
        Column(modifier = Modifier.fillMaxSize()) {
            UITopBar(
                title = "提示词微调",
                onBack = requestBack,
            ) {
                Text(
                    text = "保存",
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (dirty) UIActionBrush
                            else Brush.linearGradient(listOf(UIFieldFill, UIFieldFill))
                        )
                        .clickable(enabled = dirty) { onSave(global, board) }
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                    fontSize = 14.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    color = if (dirty) Color.White else UIFriendBarItemMetaColor,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
            ) {
                PromptSection(
                    title = "当前板子专属（${state.boardTitle}）",
                    hint = "仅对当前板子生效",
                    value = board,
                    onValueChange = { board = it },
                    placeholder = "例如：预言家首日必须报验人并留警徽流",
                    onClear = onClearBoard,
                    canClear = state.hasBoard,
                )

                PromptSection(
                    title = "全局（所有板子）",
                    hint = "对所有对局生效",
                    value = global,
                    onValueChange = { global = it },
                    placeholder = "例如：简短中文发言，不要复述他人",
                    onClear = onClearGlobal,
                    canClear = state.hasGlobal,
                )

                Text(
                    text = "保存后下一局生效；进行中对局暂停再继续即应用。",
                    fontSize = 12.sp,
                    color = UIFriendBarItemMetaColor,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun PromptSection(
    title: String,
    hint: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onClear: () -> Unit,
    canClear: Boolean,
) {
    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            color = UIFriendBarTitleColor,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 6.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = UIFriendBarItemMetaColor.copy(alpha = 0.7f),
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = UIFriendBarTitleColor,
                ),
                minLines = 4,
                cursorBrush = SolidColor(UIFriendBarTagTextBlue),
            )
        }
        Text(
            text = hint,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = UIFriendBarItemMetaColor,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        if (canClear) {
            Text(
                text = "恢复默认（清空这一段）",
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(UIFriendBarItemMetaColor.copy(alpha = 0.10f))
                    .clickable { onClear() }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                fontSize = 12.sp,
                color = UIFriendBarItemMetaColor,
            )
        }
        Spacer(Modifier.height(2.dp))
    }
}
