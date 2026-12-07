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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.ui.clocktower.data.UIClocktowerApiState
import com.ui.clocktower.data.UIClocktowerFriend
import com.ui.clocktower.data.UIClocktowerFriendSort
import com.ui.clocktower.data.UIClocktowerManualCheck
import com.ui.clocktower.data.UIClocktowerManualDeal
import com.ui.clocktower.data.UIClocktowerOption
import com.ui.clocktower.data.UIClocktowerParticipationMode
import com.ui.clocktower.data.UIClocktowerScriptOption
import com.ui.clocktower.data.UIClocktowerScriptRole
import com.ui.clocktower.data.UIClocktowerTeam
import com.ui.clocktower.data.accentColor
import com.ui.clocktower.data.groupClocktowerFriendsByVendor
import com.ui.clocktower.data.sortClocktowerFriends
import com.ui.clocktower.data.zhLabel
import com.ui.common.UIAvatar
import com.ui.common.pageInsetsBottom
import com.ui.common.pageInsetsTop
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIAtelierBrass
import com.ui.common.theme.UIAtelierBrassBg
import com.ui.common.theme.UIBlobBlue
import com.ui.common.theme.UIFieldFill
import com.ui.common.theme.UIFriendBarCreateButtonText
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarOnlineGreen
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UISeparator
import com.ui.common.theme.UITopBar
import com.ui.common.theme.UIUnderlineTabItem
import com.ui.common.theme.UIUnderlineTabs
import com.ui.common.theme.uiCard
import com.ui.common.theme.uiControl

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UIClocktowerSetupScreen(
    friends: List<UIClocktowerFriend>,
    turnLimits: List<UIClocktowerOption>,
    scripts: List<UIClocktowerScriptOption> = emptyList(),
    rolePreferencesForScript: (String) -> List<UIClocktowerOption> = { emptyList() },
    distributionSummaryForCount: (Int) -> String,
    scriptRolesForScript: (String) -> List<UIClocktowerScriptRole> = { emptyList() },
    validateManualRoles: (String, List<String>) -> UIClocktowerManualCheck = { _, _ -> UIClocktowerManualCheck(true, "") },
    randomizeManualRoles: (String, List<String>, Map<String, String>) -> UIClocktowerManualDeal = { _, _, _ -> UIClocktowerManualDeal() },
    probing: Boolean,
    starting: Boolean,
    speechOn: Boolean = true,
    speechReady: Boolean = true,
    personaOn: Boolean = true,
    error: String?,
    onBack: () -> Unit,
    onProbeAll: () -> Unit,
    onCancelStart: () -> Unit,
    onDismissError: () -> Unit,
    onSpeechChange: (Boolean) -> Unit = {},
    onPersonaOnChange: (Boolean) -> Unit = {},
    onStart: (
        selectedFriendIds: List<String>,
        mode: UIClocktowerParticipationMode,
        scriptKey: String,
        turnLimitKey: String,
        forcedRoleKey: String?,
        customPrompt: String,
        manualDeal: UIClocktowerManualDeal?,
    ) -> Unit,
) {
    var setupTab by rememberSaveable { mutableIntStateOf(0) }
    var search by rememberSaveable { mutableStateOf("") }
    var scriptKey by rememberSaveable {
        mutableStateOf(scripts.firstOrNull()?.key ?: "TROUBLE_BREWING")
    }
    val selectedScript = remember(scripts, scriptKey) {
        scripts.firstOrNull { it.key == scriptKey } ?: scripts.firstOrNull()
    }
    val activeScriptKey = selectedScript?.key ?: scriptKey
    val activeScriptName = selectedScript?.name ?: "暗流涌动"
    val scriptRequiredRoleNames = selectedScript?.storytellerRequiredRoleNames.orEmpty()
    val rolePreferences = remember(activeScriptKey, rolePreferencesForScript) {
        rolePreferencesForScript(activeScriptKey)
    }
    val scriptRoles = remember(activeScriptKey, scriptRolesForScript) {
        scriptRolesForScript(activeScriptKey)
    }

    var modeName by rememberSaveable { mutableStateOf(UIClocktowerParticipationMode.PLAYER.name) }
    val mode = runCatching { UIClocktowerParticipationMode.valueOf(modeName) }
        .getOrDefault(UIClocktowerParticipationMode.PLAYER)
    var explicitStorytellerPicked by rememberSaveable { mutableStateOf(false) }
    var pendingPinRoleKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedIds by rememberSaveable {
        mutableStateOf(
            sortClocktowerFriends(friends, emptyList(), UIClocktowerFriendSort.VENDOR)
                .take(6)
                .map { it.id },
        )
    }
    var friendSortKey by rememberSaveable { mutableStateOf(UIClocktowerFriendSort.VENDOR.name) }
    val friendSort = runCatching { UIClocktowerFriendSort.valueOf(friendSortKey) }
        .getOrDefault(UIClocktowerFriendSort.VENDOR)
    var limitKey by rememberSaveable { mutableStateOf("STANDARD") }
    var rolePrefKey by rememberSaveable { mutableStateOf("RANDOM") }
    var customPrompt by rememberSaveable { mutableStateOf("") }
    var manualRolesEncoded by rememberSaveable { mutableStateOf("") }
    var drunkDisguiseKey by rememberSaveable { mutableStateOf<String?>(null) }
    var lunaticDisguiseKey by rememberSaveable { mutableStateOf<String?>(null) }
    var redHerringSeat by rememberSaveable { mutableStateOf<Int?>(null) }
    var goodTwinSeat by rememberSaveable { mutableStateOf<Int?>(null) }
    var grandmotherChildSeat by rememberSaveable { mutableStateOf<Int?>(null) }
    var editingSeatFriendId by remember { mutableStateOf<String?>(null) }
    var roleTeamTabName by rememberSaveable { mutableStateOf(UIClocktowerTeam.TOWNSFOLK.name) }
    var lockedManualFriendIds by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }

    val manualRolesMap = remember(manualRolesEncoded) {
        decodeRoleAssignments(manualRolesEncoded)
    }
    val activePickedStRoleNames = remember(manualRolesMap, scriptRoles) {
        manualRolesMap.values
            .mapNotNull { k -> scriptRoles.firstOrNull { it.key == k && it.requiresStoryteller }?.name }
            .distinct()
    }
    val lockedToStoryteller = explicitStorytellerPicked && activePickedStRoleNames.isNotEmpty()
    val effectiveMode = if (lockedToStoryteller) UIClocktowerParticipationMode.STORYTELLER else mode
    val humanPlays = effectiveMode == UIClocktowerParticipationMode.PLAYER
    val isStoryteller = effectiveMode == UIClocktowerParticipationMode.STORYTELLER

    fun syncManualDeal(
        targetIds: List<String>,
        targetScriptKey: String = activeScriptKey,
        targetIsStoryteller: Boolean = isStoryteller,
        pinKey: String? = pendingPinRoleKey,
        keepExplicitStLock: Boolean = explicitStorytellerPicked,
        resetExisting: Boolean = false,
    ) {
        if (!targetIsStoryteller || targetIds.size !in 5..12) return
        val targetScriptRoles = if (targetScriptKey == activeScriptKey) {
            scriptRoles
        } else {
            scriptRolesForScript(targetScriptKey)
        }
        val preservedStRoles = if (resetExisting) {
            emptyList()
        } else {
            manualRolesMap.values
                .filter { rKey -> targetScriptRoles.any { it.key == rKey && it.requiresStoryteller } }
                .distinct()
        }
        val needsReseed = resetExisting ||
            manualRolesMap.keys != targetIds.toSet() ||
            manualRolesMap.values.any { k -> targetScriptRoles.none { it.key == k } }
        var currentMap = if (needsReseed) {
            val activeLocks = if (resetExisting) {
                emptyMap()
            } else {
                manualRolesMap.filterKeys { it in lockedManualFriendIds && it in targetIds }
            }
            val seeded = randomizeManualRoles(targetScriptKey, targetIds, activeLocks)
            drunkDisguiseKey = seeded.drunkApparentRoleKey
            lunaticDisguiseKey = seeded.lunaticApparentRoleKey
            redHerringSeat = seeded.redHerringSeat
            goodTwinSeat = seeded.goodTwinSeat
            grandmotherChildSeat = seeded.grandmotherChildSeat
            seeded.rolesByFriendId
        } else {
            manualRolesMap
        }
        val keysToPin = buildList {
            if (pinKey != null) add(pinKey)
            if (needsReseed && keepExplicitStLock) {
                preservedStRoles.forEach { if (it !in this) add(it) }
            }
        }
        keysToPin.forEach { k ->
            if (k !in currentMap.values) {
                val pinRole = targetScriptRoles.firstOrNull { it.key == k }
                val targetFid = if (pinRole != null) {
                    currentMap.entries.firstOrNull { (_, rKey) ->
                        val r = targetScriptRoles.firstOrNull { it.key == rKey }
                        r?.team == pinRole.team && r.key !in keysToPin
                    }?.key ?: targetIds.firstOrNull()
                } else {
                    targetIds.firstOrNull()
                }
                if (targetFid != null) {
                    currentMap = assignOrSwapRole(currentMap, targetFid, k)
                }
            }
        }
        if (pinKey != null) {
            pendingPinRoleKey = null
        }
        val encoded = encodeRoleAssignments(currentMap)
        if (encoded != manualRolesEncoded) {
            manualRolesEncoded = encoded
        }
    }

    LaunchedEffect(activeScriptKey, activePickedStRoleNames) {
        if (rolePreferences.none { it.key == rolePrefKey }) {
            rolePrefKey = "RANDOM"
        }
        if (explicitStorytellerPicked && activePickedStRoleNames.isEmpty() && manualRolesEncoded.isNotBlank() && pendingPinRoleKey == null) {
            explicitStorytellerPicked = false
        }
    }

    LaunchedEffect(isStoryteller, activeScriptKey, selectedIds, pendingPinRoleKey) {
        syncManualDeal(
            targetIds = selectedIds,
            targetScriptKey = activeScriptKey,
            targetIsStoryteller = isStoryteller,
            pinKey = pendingPinRoleKey,
        )
    }

    val assignedKeysInOrder = remember(selectedIds, manualRolesMap) {
        selectedIds.mapNotNull { manualRolesMap[it] }
    }
    val manualCheck = remember(isStoryteller, activeScriptKey, selectedIds, assignedKeysInOrder) {
        if (!isStoryteller || selectedIds.size !in 5..12) {
            UIClocktowerManualCheck(valid = true, summary = "")
        } else if (assignedKeysInOrder.size < selectedIds.size) {
            UIClocktowerManualCheck(valid = false, summary = "", error = "请为全部 ${selectedIds.size} 位玩家指定角色")
        } else {
            validateManualRoles(activeScriptKey, assignedKeysInOrder)
        }
    }

    val totalCount = selectedIds.size + if (humanPlays) 1 else 0
    val countValid = totalCount in 5..12
    val missing = (5 - totalCount).coerceAtLeast(0)
    val canStartNow = countValid && (!isStoryteller || manualCheck.valid)
    val failedCount = selectedIds.count { id ->
        friends.firstOrNull { it.id == id }?.checkState == UIClocktowerApiState.FAILED
    }
    val sortedFriends = remember(friends, selectedIds, friendSort) {
        sortClocktowerFriends(friends, selectedIds, friendSort)
    }
    val visibleFriends = remember(sortedFriends, search) {
        if (search.isBlank()) {
            sortedFriends
        } else {
            sortedFriends.filter { f ->
                f.name.contains(search, ignoreCase = true) ||
                    f.role.contains(search, ignoreCase = true) ||
                    f.modelLabel.contains(search, ignoreCase = true) ||
                    f.vendor.contains(search, ignoreCase = true)
            }
        }
    }

    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(modifier = Modifier.fillMaxSize()) {
            UITopBar(title = "新开一局", subtitle = activeScriptName, onBack = onBack) {
                Text(
                    text = when {
                        missing > 0 -> "差 $missing 位"
                        totalCount > 12 -> "超员"
                        failedCount > 0 -> "$failedCount 个异常"
                        else -> "已就绪"
                    },
                    modifier = Modifier.padding(end = 12.dp),
                    fontSize = 13.sp,
                    color = when {
                        failedCount > 0 || totalCount > 12 -> UIFriendBarRed
                        countValid -> UIFriendBarTagTextBlue
                        else -> UIFriendBarItemSubtitleColor
                    },
                )
            }

            UIUnderlineTabs(
                tabs = listOf(
                    UIUnderlineTabItem("0", "组局"),
                    UIUnderlineTabItem("1", "选人", count = selectedIds.size),
                    UIUnderlineTabItem("2", if (isStoryteller) "发牌" else "身份"),
                    UIUnderlineTabItem("3", "规则"),
                ),
                selectedKey = setupTab.toString(),
                onSelect = { setupTab = it.toIntOrNull() ?: 0 },
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                horizontalSpacing = 22.dp,
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(top = 4.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (!error.isNullOrBlank()) {
                    SetupErrorStrip(text = error, onDismiss = onDismissError)
                }

                val displayCount = maxOf(5, totalCount.coerceAtMost(12))
                val seatPreviews = buildList {
                    if (humanPlays) add(SetupSeatPreview(isSelf = true, name = "我", avatarPath = null))
                    selectedIds.forEach { id ->
                        friends.firstOrNull { it.id == id }?.let { f ->
                            add(SetupSeatPreview(isSelf = false, name = f.name, avatarPath = f.avatarPath))
                        }
                    }
                    while (size < displayCount) {
                        add(SetupSeatPreview(isSelf = false, name = null, avatarPath = null))
                    }
                }

                if (setupTab == 0) {
                    if (scripts.isNotEmpty()) {
                        SetupSectionTitle(
                            title = "剧本板子",
                            subtitle = "选择本局使用的官方剧本或混编板子",
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            scripts.chunked(2).forEach { rowScripts ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rowScripts.forEach { sc ->
                                        val selected = sc.key == activeScriptKey
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(UIRadiusControl))
                                                .then(
                                                    if (selected) Modifier.background(UIActionBrush)
                                                    else Modifier.uiCard(shape = RoundedCornerShape(UIRadiusControl)),
                                                )
                                                .clickable {
                                                    scriptKey = sc.key
                                                    rolePrefKey = "RANDOM"
                                                    manualRolesEncoded = ""
                                                    drunkDisguiseKey = null
                                                    lunaticDisguiseKey = null
                                                    redHerringSeat = null
                                                    goodTwinSeat = null
                                                    grandmotherChildSeat = null
                                                    lockedManualFriendIds = emptyList()
                                                    explicitStorytellerPicked = false
                                                    pendingPinRoleKey = null
                                                    if (mode == UIClocktowerParticipationMode.STORYTELLER) {
                                                        syncManualDeal(
                                                            targetIds = selectedIds,
                                                            targetScriptKey = sc.key,
                                                            targetIsStoryteller = true,
                                                            pinKey = null,
                                                            keepExplicitStLock = false,
                                                            resetExisting = true,
                                                        )
                                                    }
                                                }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = sc.name,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (selected) Color.White else UIFriendBarTitleColor,
                                                )
                                                Text(
                                                    text = "${sc.roleCount}角 · ${sc.badge}",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (selected) Color.White.copy(alpha = 0.9f) else UIFriendBarTagTextBlue,
                                                )
                                            }
                                            Text(
                                                text = sc.tagline,
                                                fontSize = 11.sp,
                                                lineHeight = 14.sp,
                                                color = if (selected) Color.White.copy(alpha = 0.85f) else UIFriendBarItemSubtitleColor,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (rowScripts.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    SetupSectionTitle(
                        title = "参与方式",
                        subtitle = if (lockedToStoryteller) {
                            "已选需说书人角色，本局必须由玩家「扮演说书人」"
                        } else {
                            "亲自参战占 1 号位、化身说书人主持暗流，或上帝观战纯 AI 博弈"
                        },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SetupModeCard(
                            title = "亲自参战",
                            hint = if (lockedToStoryteller) "已选需说书人角色，移除后可选" else "占 1 号位，自由私聊、投票与发动技能",
                            selected = effectiveMode == UIClocktowerParticipationMode.PLAYER,
                            enabled = !lockedToStoryteller,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                modeName = UIClocktowerParticipationMode.PLAYER.name
                            },
                        )
                        SetupModeCard(
                            title = "扮演说书人",
                            hint = "自定全员身份，审核信息与疯狂/规则裁定",
                            selected = effectiveMode == UIClocktowerParticipationMode.STORYTELLER,
                            enabled = true,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                modeName = UIClocktowerParticipationMode.STORYTELLER.name
                                syncManualDeal(
                                    targetIds = selectedIds,
                                    targetIsStoryteller = true,
                                )
                            },
                        )
                        SetupModeCard(
                            title = "上帝观战",
                            hint = if (lockedToStoryteller) "已选需说书人角色，移除后可选" else "纯 AI 博弈，实时俯瞰全部魔典与醉毒",
                            selected = effectiveMode == UIClocktowerParticipationMode.SPECTATE,
                            enabled = !lockedToStoryteller,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                modeName = UIClocktowerParticipationMode.SPECTATE.name
                            },
                        )
                    }
                    if (lockedToStoryteller) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(UIRadiusControl))
                                .background(UIFriendBarTagTextBlue.copy(alpha = 0.08f))
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "※ 已选【${activePickedStRoleNames.joinToString("、")}】（需说书人裁定），必须扮演说书人。",
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = UIFriendBarTagTextBlue,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "移除并解锁",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTagTextBlue,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(UIFriendBarTagTextBlue.copy(alpha = 0.14f))
                                    .clickable {
                                        val used = manualRolesMap.values.toMutableSet()
                                        val cleaned = manualRolesMap.mapValues { (_, rKey) ->
                                            val role = scriptRoles.firstOrNull { it.key == rKey }
                                            if (role != null && role.requiresStoryteller) {
                                                val replacement = scriptRoles.firstOrNull {
                                                    !it.requiresStoryteller && it.team == role.team && it.key !in used
                                                }
                                                if (replacement != null) {
                                                    used += replacement.key
                                                    replacement.key
                                                } else rKey
                                            } else rKey
                                        }
                                        manualRolesEncoded = encodeRoleAssignments(cleaned)
                                        explicitStorytellerPicked = false
                                    }
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                    } else if (!isStoryteller && scriptRequiredRoleNames.isNotEmpty()) {
                        Text(
                            text = "※ 未选「扮演说书人」时，本局不会出现需说书人裁定的角色（${scriptRequiredRoleNames.joinToString("、")}）。",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = UIFriendBarItemSubtitleColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(UIRadiusControl))
                                .background(UIFieldFill)
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                        )
                    }

                    // 席位预览条：对齐狼人杀圆圈席位预览
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Text(
                                text = "本局 $totalCount 席（5–12 人）",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTitleColor,
                            )
                            Text(
                                text = distributionSummaryForCount(totalCount.coerceIn(5, 12)),
                                fontSize = 11.sp,
                                color = UIFriendBarItemSubtitleColor,
                            )
                        }
                        SetupSeatStrip(seats = seatPreviews)
                    }
                } else if (setupTab == 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Text(
                                text = "本局 $totalCount 席（5–12 人）",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTitleColor,
                            )
                            Text(
                                text = distributionSummaryForCount(totalCount.coerceIn(5, 12)),
                                fontSize = 11.sp,
                                color = UIFriendBarItemSubtitleColor,
                            )
                        }
                        SetupSeatStrip(seats = seatPreviews)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SetupSectionTitle(
                            modifier = Modifier.weight(1f),
                            title = "选人",
                            subtitle = "已选 ${selectedIds.size} 位 AI（至多 ${if (humanPlays) 11 else 12} 位）",
                        )
                        Text(
                            text = "全选",
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(UIFieldFill)
                                .border(0.75.dp, UIGlassStroke, RoundedCornerShape(50))
                                .clickable {
                                    val maxAi = if (humanPlays) 11 else 12
                                    val nextIds = if (selectedIds.size >= minOf(friends.size, maxAi)) {
                                        emptyList()
                                    } else {
                                        sortedFriends.take(maxAi).map { it.id }
                                    }
                                    selectedIds = nextIds
                                    syncManualDeal(targetIds = nextIds)
                                }
                                .padding(horizontal = 11.dp, vertical = 5.dp),
                            fontSize = 12.sp,
                            color = UIFriendBarItemSubtitleColor,
                        )
                        Text(
                            text = if (probing) "探活中…" else "探活",
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(UIFriendBarTagTextBlue.copy(alpha = 0.12f))
                                .clickable(enabled = !probing && !starting, onClick = onProbeAll)
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTagTextBlue,
                        )
                    }

                    SetupSearchField(value = search, onValueChange = { search = it })

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "排序：",
                            fontSize = 11.5.sp,
                            color = UIFriendBarItemSubtitleColor,
                        )
                        UIClocktowerFriendSort.entries.forEach { sortMode ->
                            val selected = sortMode == friendSort
                            Text(
                                text = sortMode.label,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) Color.White else UIFriendBarTitleColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .then(
                                        if (selected) Modifier.background(UIActionBrush)
                                        else Modifier
                                            .background(UIGlassSurfaceStrong)
                                            .border(0.75.dp, UIGlassStroke, RoundedCornerShape(50)),
                                    )
                                    .clickable { friendSortKey = sortMode.name }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }

                    if (visibleFriends.isEmpty()) {
                        Text(
                            text = if (friends.isEmpty()) "还没有 AI 好友，请先在首页创建好友" else "没有匹配的好友",
                            fontSize = 13.sp,
                            color = UIFriendBarItemSubtitleColor,
                        )
                    } else {
                        val maxAi = if (humanPlays) 11 else 12
                        val onToggleSelectFriend: (UIClocktowerFriend) -> Unit = { friend ->
                            val picked = friend.id in selectedIds
                            val nextIds = if (picked) {
                                selectedIds - friend.id
                            } else if (selectedIds.size < maxAi) {
                                selectedIds + friend.id
                            } else {
                                selectedIds
                            }
                            if (nextIds != selectedIds) {
                                selectedIds = nextIds
                                syncManualDeal(targetIds = nextIds)
                            }
                        }
                        if (friendSort == UIClocktowerFriendSort.VENDOR) {
                            val vendorGroups = remember(visibleFriends) {
                                groupClocktowerFriendsByVendor(visibleFriends)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                vendorGroups.forEach { (vendorName, groupFriends) ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                                            .padding(vertical = 4.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = vendorName,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = UIFriendBarTagTextBlue,
                                            )
                                            Text(
                                                text = "${groupFriends.size} 位",
                                                fontSize = 11.sp,
                                                color = UIFriendBarItemSubtitleColor,
                                            )
                                        }
                                        groupFriends.forEach { friend ->
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp)
                                                    .height(0.6.dp)
                                                    .background(UISeparator),
                                            )
                                            val picked = friend.id in selectedIds
                                            val enabled = picked || selectedIds.size < maxAi
                                            SetupFriendRow(
                                                friend = friend,
                                                checked = picked,
                                                enabled = enabled,
                                                onClick = { onToggleSelectFriend(friend) },
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                                    .padding(vertical = 4.dp),
                            ) {
                                visibleFriends.forEachIndexed { idx, friend ->
                                    if (idx > 0) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp)
                                                .height(0.6.dp)
                                                .background(UISeparator),
                                        )
                                    }
                                    val picked = friend.id in selectedIds
                                    val enabled = picked || selectedIds.size < maxAi
                                    SetupFriendRow(
                                        friend = friend,
                                        checked = picked,
                                        enabled = enabled,
                                        onClick = { onToggleSelectFriend(friend) },
                                    )
                                }
                            }
                        }
                    }
                } else if (setupTab == 2) {
                    if (lockedToStoryteller) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(UIRadiusControl))
                                .background(UIFriendBarTagTextBlue.copy(alpha = 0.08f))
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "※ 已选【${activePickedStRoleNames.joinToString("、")}】（需说书人裁定），必须扮演说书人。",
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = UIFriendBarTagTextBlue,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "移除并解锁",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTagTextBlue,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(UIFriendBarTagTextBlue.copy(alpha = 0.14f))
                                    .clickable {
                                        val used = manualRolesMap.values.toMutableSet()
                                        val cleaned = manualRolesMap.mapValues { (_, rKey) ->
                                            val role = scriptRoles.firstOrNull { it.key == rKey }
                                            if (role != null && role.requiresStoryteller) {
                                                val replacement = scriptRoles.firstOrNull {
                                                    !it.requiresStoryteller && it.team == role.team && it.key !in used
                                                }
                                                if (replacement != null) {
                                                    used += replacement.key
                                                    replacement.key
                                                } else rKey
                                            } else rKey
                                        }
                                        manualRolesEncoded = encodeRoleAssignments(cleaned)
                                        explicitStorytellerPicked = false
                                    }
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                    }

                    if (humanPlays) {
                        val onPickHumanRoleKey: (String, Boolean) -> Unit = { pickedKey, requiresSt ->
                            val selected = rolePrefKey == pickedKey
                            if (requiresSt) {
                                rolePrefKey = "RANDOM"
                                explicitStorytellerPicked = true
                                pendingPinRoleKey = pickedKey
                                modeName = UIClocktowerParticipationMode.STORYTELLER.name
                                syncManualDeal(
                                    targetIds = selectedIds,
                                    targetIsStoryteller = true,
                                    pinKey = pickedKey,
                                    keepExplicitStLock = true,
                                )
                            } else {
                                rolePrefKey = if (selected && pickedKey != "RANDOM") "RANDOM" else pickedKey
                            }
                        }
                        val selectableCount = rolePreferences.count { it.key != "RANDOM" }
                        SetupSectionTitle(
                            title = "我的身份（$selectableCount 个可选）",
                            subtitle = "按阵营切换查看全部角色；点击选定，再点一次恢复随机",
                        )
                        val pickedScriptRole = remember(rolePrefKey, scriptRoles) {
                            scriptRoles.firstOrNull { it.key == rolePrefKey }
                        }
                        val pickedOpt = remember(rolePrefKey, rolePreferences) {
                            rolePreferences.firstOrNull { it.key == rolePrefKey }
                        }
                        val statusColor = pickedScriptRole?.team?.accentColor(night = false) ?: UIFriendBarTagTextBlue
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .uiCard(shape = RoundedCornerShape(UIRadiusControl))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = when {
                                        pickedScriptRole != null -> "当前选定：${pickedScriptRole.name}（${pickedScriptRole.team.zhLabel()}）"
                                        pickedOpt != null && pickedOpt.key != "RANDOM" -> "当前选定：${pickedOpt.label}"
                                        else -> "当前：随机分配"
                                    },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (rolePrefKey == "RANDOM") UIFriendBarTitleColor else statusColor,
                                )
                                Text(
                                    text = pickedScriptRole?.abilitySummary ?: "由系统按人数配置从本剧本可用角色中随机抽取",
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    color = UIFriendBarItemSubtitleColor,
                                )
                            }
                            if (rolePrefKey != "RANDOM") {
                                Text(
                                    text = "恢复随机",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = UIFriendBarTagTextBlue,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(UIFriendBarTagTextBlue.copy(alpha = 0.12f))
                                        .clickable { rolePrefKey = "RANDOM" }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }

                        if (scriptRoles.isNotEmpty()) {
                            val teamGroups = listOf(
                                UIClocktowerTeam.TOWNSFOLK,
                                UIClocktowerTeam.OUTSIDER,
                                UIClocktowerTeam.MINION,
                                UIClocktowerTeam.DEMON,
                            )
                            val activeTeamTab = teamGroups.firstOrNull { it.name == roleTeamTabName }
                                ?: UIClocktowerTeam.TOWNSFOLK
                            UIUnderlineTabs(
                                tabs = teamGroups.map { team ->
                                    val count = scriptRoles.count { it.team == team }
                                    UIUnderlineTabItem(team.name, team.zhLabel(), count)
                                },
                                selectedKey = activeTeamTab.name,
                                onSelect = { roleTeamTabName = it },
                                horizontalSpacing = 18.dp,
                            )
                            val teamRoles = scriptRoles.filter { it.team == activeTeamTab }
                            val teamColor = activeTeamTab.accentColor(night = false)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                                    .padding(vertical = 4.dp),
                            ) {
                                teamRoles.forEachIndexed { idx, role ->
                                    if (idx > 0) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp)
                                                .height(0.6.dp)
                                                .background(UISeparator),
                                        )
                                    }
                                    val isSelected = rolePrefKey == role.key
                                    SetupRoleSelectRow(
                                        name = role.name,
                                        summary = role.abilitySummary,
                                        requiresStoryteller = role.requiresStoryteller,
                                        selected = isSelected,
                                        accentColor = teamColor,
                                        onClick = { onPickHumanRoleKey(role.key, role.requiresStoryteller) },
                                    )
                                }
                            }
                        } else if (rolePreferences.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                                    .padding(vertical = 4.dp),
                            ) {
                                rolePreferences.forEachIndexed { idx, opt ->
                                    if (idx > 0) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp)
                                                .height(0.6.dp)
                                                .background(UISeparator),
                                        )
                                    }
                                    SetupRoleSelectRow(
                                        name = opt.label,
                                        summary = opt.hint,
                                        requiresStoryteller = opt.requiresStoryteller,
                                        selected = rolePrefKey == opt.key,
                                        accentColor = UIFriendBarTagTextBlue,
                                        onClick = { onPickHumanRoleKey(opt.key, opt.requiresStoryteller) },
                                    )
                                }
                            }
                        }
                    } else if (isStoryteller) {
                        if (selectedIds.size in 5..12 && scriptRoles.isNotEmpty()) {
                            val activeLockSet = lockedManualFriendIds.filter { it in selectedIds }.toSet()
                            StorytellerSetupAssignmentCard(
                                selectedIds = selectedIds,
                                friends = friends,
                                scriptRoles = scriptRoles,
                                assignedByFriendId = manualRolesMap,
                                lockedFriendIds = activeLockSet,
                                drunkDisguiseKey = drunkDisguiseKey,
                                lunaticDisguiseKey = lunaticDisguiseKey,
                                redHerringSeat = redHerringSeat,
                                goodTwinSeat = goodTwinSeat,
                                grandmotherChildSeat = grandmotherChildSeat,
                                check = manualCheck,
                                onRandomize = {
                                    val lockedMap = manualRolesMap.filterKeys { it in activeLockSet }
                                    val seeded = randomizeManualRoles(activeScriptKey, selectedIds, lockedMap)
                                    manualRolesEncoded = encodeRoleAssignments(seeded.rolesByFriendId)
                                    drunkDisguiseKey = seeded.drunkApparentRoleKey
                                    lunaticDisguiseKey = seeded.lunaticApparentRoleKey
                                    redHerringSeat = seeded.redHerringSeat
                                    goodTwinSeat = seeded.goodTwinSeat
                                    grandmotherChildSeat = seeded.grandmotherChildSeat
                                },
                                onToggleLock = { fid ->
                                    lockedManualFriendIds = if (fid in activeLockSet) {
                                        lockedManualFriendIds - fid
                                    } else {
                                        lockedManualFriendIds + fid
                                    }
                                },
                                onClearLocks = { lockedManualFriendIds = emptyList() },
                                onPickRoleForFriend = { fid -> editingSeatFriendId = fid },
                                onSelectDrunkDisguise = { drunkDisguiseKey = it },
                                onSelectLunaticDisguise = { lunaticDisguiseKey = it },
                                onSelectRedHerring = { redHerringSeat = it },
                                onSelectGoodTwinSeat = { goodTwinSeat = it },
                                onSelectGrandmotherChildSeat = { grandmotherChildSeat = it },
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "当前已选 ${selectedIds.size} 位 AI，请先在「选人」标签选中 5–12 位玩家后再配置说书人发牌。",
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                    color = UIFriendBarItemSubtitleColor,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "去选人",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = UIFriendBarTagTextBlue,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(UIFriendBarTagTextBlue.copy(alpha = 0.12f))
                                        .clickable { setupTab = 1 }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "当前为「上帝观战」模式，全员身份将在开局时按《$activeScriptName》配置随机发牌；可点下方「下一项」配置规则后开局。",
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = UIFriendBarItemSubtitleColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                        )
                    }
                } else {
                    SetupSectionTitle(
                        title = "单步思考时限",
                        subtitle = "超时会催促模型直接出结果，避免卡住桌面节奏",
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        turnLimits.forEach { opt ->
                            val selected = opt.key == limitKey
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(UIRadiusControl))
                                    .background(
                                        if (selected) UIFriendBarCreateButtonText.copy(alpha = 0.10f)
                                        else UIGlassSurfaceStrong,
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 0.75.dp,
                                        color = if (selected) UIFriendBarCreateButtonText.copy(alpha = 0.50f) else UIGlassStroke,
                                        shape = RoundedCornerShape(UIRadiusControl),
                                    )
                                    .clickable { limitKey = opt.key }
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = opt.label.substringBefore(" "),
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) UIFriendBarCreateButtonText else UIFriendBarTitleColor,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    SetupSectionTitle(
                        title = "本局要求与氛围（可选）",
                        subtitle = "追加到所有 AI 玩家的开局系统提示中",
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .uiControl(shape = RoundedCornerShape(UIRadiusControl))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        if (customPrompt.isEmpty()) {
                            Text(
                                text = "例如：第一天鼓励积极私聊换身份、发言更口语化一些",
                                fontSize = 13.sp,
                                color = UIFriendBarItemMetaColor,
                            )
                        }
                        BasicTextField(
                            value = customPrompt,
                            onValueChange = { customPrompt = it },
                            textStyle = TextStyle(fontSize = 13.5.sp, lineHeight = 20.sp, color = UIFriendBarTitleColor),
                            cursorBrush = SolidColor(UIFriendBarTagTextBlue),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    ClocktowerSetupSwitchCard(
                        title = "带入人设",
                        subtitle = "开启后将好友性格与说话风格传入对局；关闭则不传人设",
                        checked = personaOn,
                        onCheckedChange = onPersonaOnChange,
                    )

                    ClocktowerSetupSwitchCard(
                        title = "朗读发言",
                        subtitle = if (speechReady) {
                            "公开发言与说书人公告按不同角色声线自动朗读"
                        } else {
                            "语音引擎未就绪，打开将重试初始化"
                        },
                        checked = speechOn,
                        onCheckedChange = onSpeechChange,
                    )
                }
                Spacer(Modifier.height(4.dp))
            }

            val isLastPage = setupTab == 3
            val isNextBlocked = (setupTab == 1 && !countValid) ||
                (setupTab == 2 && isStoryteller && countValid && !manualCheck.valid)
            val needPickPlayersOnLast = isLastPage && !countValid
            val needFixDealOnLast = isLastPage && countValid && isStoryteller && !manualCheck.valid
            val jumpTab = when {
                needPickPlayersOnLast -> 1
                needFixDealOnLast -> 2
                !isLastPage && !isNextBlocked -> (setupTab + 1).coerceAtMost(3)
                else -> null
            }
            SetupStartBar(
                canStart = if (isLastPage) canStartNow else !isNextBlocked,
                missing = missing,
                isLastPage = isLastPage,
                invalidReason = when {
                    countValid && isStoryteller && !manualCheck.valid && isLastPage -> "角色配比待调整（点击去发牌）"
                    countValid && isStoryteller && !manualCheck.valid && setupTab == 2 -> "角色配比待调整"
                    !countValid && isLastPage && missing > 0 -> "还差 $missing 人开局（点击去选人）"
                    !countValid && isLastPage -> "人数超出 12 人上限（点击去选人）"
                    else -> null
                },
                starting = starting,
                nextStep = jumpTab != null,
                onNext = { if (jumpTab != null) setupTab = jumpTab },
                onStart = {
                    val manualDeal = if (isStoryteller) {
                        UIClocktowerManualDeal(
                            rolesByFriendId = manualRolesMap,
                            drunkApparentRoleKey = drunkDisguiseKey,
                            lunaticApparentRoleKey = lunaticDisguiseKey,
                            redHerringSeat = redHerringSeat,
                            goodTwinSeat = goodTwinSeat,
                            grandmotherChildSeat = grandmotherChildSeat,
                        )
                    } else {
                        null
                    }
                    onStart(
                        selectedIds,
                        effectiveMode,
                        activeScriptKey,
                        limitKey,
                        rolePrefKey.takeIf { humanPlays && it != "RANDOM" },
                        customPrompt,
                        manualDeal,
                    )
                },
                onCancelStart = onCancelStart,
            )
        }
    }

    val editingFriendId = editingSeatFriendId
    if (isStoryteller && editingFriendId != null && editingFriendId in selectedIds) {
        val seatNum = selectedIds.indexOf(editingFriendId) + 1
        val friendName = friends.firstOrNull { it.id == editingFriendId }?.name ?: "${seatNum}号"
        StorytellerRolePickerDialog(
            seatNum = seatNum,
            friendName = friendName,
            selectedIds = selectedIds,
            friends = friends,
            scriptRoles = scriptRoles,
            assignedByFriendId = manualRolesMap,
            onDismiss = { editingSeatFriendId = null },
            onSelectRole = { pickedKey ->
                val updated = assignOrSwapRole(
                    current = manualRolesMap,
                    targetFriendId = editingFriendId,
                    pickedRoleKey = pickedKey,
                )
                manualRolesEncoded = encodeRoleAssignments(updated)
                val pickedIsSt = scriptRoles.firstOrNull { it.key == pickedKey }?.requiresStoryteller == true
                if (pickedIsSt) {
                    explicitStorytellerPicked = true
                } else if (updated.values.none { k -> scriptRoles.any { it.key == k && it.requiresStoryteller } }) {
                    explicitStorytellerPicked = false
                }
                val used = updated.values.toSet()
                if ("DRUNK" in used && (drunkDisguiseKey == null || drunkDisguiseKey in used)) {
                    drunkDisguiseKey = scriptRoles.firstOrNull {
                        it.team == UIClocktowerTeam.TOWNSFOLK && it.key !in used
                    }?.key
                }
                if ("LUNATIC" in used && lunaticDisguiseKey == null) {
                    lunaticDisguiseKey = scriptRoles.firstOrNull {
                        it.team == UIClocktowerTeam.DEMON && it.key in used
                    }?.key ?: scriptRoles.firstOrNull { it.team == UIClocktowerTeam.DEMON }?.key
                }
                val goodSeatNums = selectedIds.mapIndexedNotNull { idx, fid ->
                    val r = scriptRoles.firstOrNull { it.key == updated[fid] }
                    if (r != null && (r.team == UIClocktowerTeam.TOWNSFOLK || r.team == UIClocktowerTeam.OUTSIDER)) {
                        (idx + 1) to updated[fid]
                    } else null
                }
                if ("EVIL_TWIN" in used && goodTwinSeat !in goodSeatNums.map { it.first }) {
                    goodTwinSeat = goodSeatNums.firstOrNull()?.first
                }
                if ("GRANDMOTHER" in used) {
                    val childPool = goodSeatNums.filter { it.second != "GRANDMOTHER" }.map { it.first }
                    if (grandmotherChildSeat !in childPool) {
                        grandmotherChildSeat = childPool.firstOrNull()
                    }
                }
                editingSeatFriendId = null
            },
        )
    }
}

@Composable
private fun SetupRoleSelectRow(
    name: String,
    summary: String,
    requiresStoryteller: Boolean,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(if (selected) accentColor.copy(alpha = 0.08f) else Color.Transparent)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = name,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) accentColor else UIFriendBarTitleColor,
                )
                if (requiresStoryteller) {
                    Text(
                        text = "需说书人",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = UIFriendBarTagTextBlue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(UIFriendBarTagTextBlue.copy(alpha = 0.12f))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            if (summary.isNotBlank()) {
                Text(
                    text = summary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = UIFriendBarItemSubtitleColor,
                )
            }
        }
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(if (selected) accentColor else Color.Transparent)
                .border(
                    width = if (selected) 0.dp else 1.2.dp,
                    color = if (selected) Color.Transparent else UIGlassStroke,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

private data class SetupSeatPreview(
    val isSelf: Boolean,
    val name: String?,
    val avatarPath: String?,
)

@Composable
private fun SetupSeatStrip(seats: List<SetupSeatPreview>) {
    val diameter = if (seats.size >= 11) 24.dp else if (seats.size >= 9) 27.dp else 30.dp
    val emptySeatColor = UIFriendBarItemSubtitleColor.copy(alpha = 0.35f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .uiCard(shape = RoundedCornerShape(UIRadiusControl))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .height(30.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        seats.forEach { seat ->
            if (seat.name == null) {
                Box(
                    modifier = Modifier
                        .size(diameter)
                        .drawBehind {
                            drawCircle(
                                color = emptySeatColor,
                                radius = size.minDimension / 2f - 1.dp.toPx(),
                                style = Stroke(
                                    width = 1.2.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
                                ),
                            )
                        },
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(diameter)
                        .then(
                            if (seat.isSelf) Modifier.border(2.dp, UIFriendBarCreateButtonText, CircleShape)
                            else Modifier,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    UIAvatar(
                        name = seat.name,
                        avatarPath = seat.avatarPath,
                        size = if (seat.isSelf) diameter - 4.dp else diameter,
                        shape = CircleShape,
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupSectionTitle(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = UIFriendBarTitleColor,
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = UIFriendBarItemSubtitleColor,
            )
        }
    }
}

@Composable
private fun SetupModeCard(
    title: String,
    hint: String,
    selected: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.48f)
            .clip(RoundedCornerShape(UIRadiusControl))
            .background(if (selected) UIFriendBarCreateButtonText.copy(alpha = 0.08f) else UIGlassSurfaceStrong)
            .border(
                width = if (selected) 1.5.dp else 0.75.dp,
                color = if (selected) UIFriendBarCreateButtonText.copy(alpha = 0.45f) else UIGlassStroke,
                shape = RoundedCornerShape(UIRadiusControl),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) UIFriendBarCreateButtonText else UIFriendBarTitleColor,
        )
        Text(
            text = hint,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = UIFriendBarItemSubtitleColor,
        )
    }
}

@Composable
private fun SetupSearchField(value: String, onValueChange: (String) -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .uiControl(shape = RoundedCornerShape(50))
            .background(UIFieldFill)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        if (value.isEmpty()) {
            Text(
                text = "搜索昵称 / 角色 / 模型",
                fontSize = 13.sp,
                color = UIFriendBarItemSubtitleColor.copy(alpha = 0.7f),
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = TextStyle(fontSize = 13.sp, color = UIFriendBarTitleColor),
            cursorBrush = SolidColor(UIFriendBarCreateButtonText),
        )
    }
}

@Composable
private fun SetupFriendRow(
    friend: UIClocktowerFriend,
    checked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        UIAvatar(name = friend.name, avatarPath = friend.avatarPath, size = 36.dp, shape = CircleShape)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = friend.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UIFriendBarTitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (friend.role.isNotBlank()) {
                    Text(
                        text = friend.role,
                        fontSize = 11.sp,
                        color = UIFriendBarItemMetaColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = friend.modelLabel,
                fontSize = 11.5.sp,
                color = UIFriendBarItemSubtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val stateLabel = when (friend.checkState) {
            UIClocktowerApiState.OK -> "连通" to UIFriendBarOnlineGreen
            UIClocktowerApiState.FAILED -> "异常" to UIFriendBarRed
            UIClocktowerApiState.CHECKING -> "探活" to UIFriendBarTagTextBlue
            UIClocktowerApiState.UNCHECKED -> null
        }
        stateLabel?.let { (label, color) ->
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = color,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(color.copy(alpha = 0.12f))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (checked) UIFriendBarCreateButtonText else Color.Transparent)
                .border(
                    width = if (checked) 0.dp else 1.2.dp,
                    color = if (checked) Color.Transparent else UIGlassStroke,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun SetupErrorStrip(text: String, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UIRadiusControl))
            .background(UIFriendBarRed.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = text, modifier = Modifier.weight(1f), fontSize = 12.sp, color = UIFriendBarRed)
        Text(
            text = "知道了",
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 8.dp, vertical = 2.dp),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = UIFriendBarRed,
        )
    }
}

@Composable
private fun SetupStartBar(
    canStart: Boolean,
    missing: Int,
    isLastPage: Boolean,
    invalidReason: String? = null,
    starting: Boolean,
    nextStep: Boolean,
    onNext: () -> Unit,
    onStart: () -> Unit,
    onCancelStart: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 12.dp)
            .pageInsetsBottom()
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        val enabled = (isLastPage && canStart) || starting || nextStep
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .shadow(
                    elevation = if (enabled) 10.dp else 0.dp,
                    shape = RoundedCornerShape(UIRadiusControl),
                    clip = false,
                    ambientColor = UIBlobBlue,
                    spotColor = UIBlobBlue,
                )
                .clip(RoundedCornerShape(UIRadiusControl))
                .then(
                    if (enabled) Modifier.background(UIActionBrush)
                    else Modifier.background(UIFriendBarItemMetaColor.copy(alpha = 0.28f)),
                )
                .clickable(enabled = enabled) {
                    when {
                        starting -> onCancelStart()
                        nextStep -> onNext()
                        isLastPage && canStart -> onStart()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (starting) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "探活并初始化魔典中…（点击取消）",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            } else {
                Text(
                    text = when {
                        invalidReason != null -> invalidReason
                        !isLastPage && !canStart && missing > 0 -> "还差 $missing 人开局（5–12 人）"
                        !isLastPage && !canStart -> "人数超出 12 人上限"
                        !isLastPage -> "下一项"
                        else -> "进入游戏"
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun ClocktowerSetupSwitchCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .uiCard(shape = RoundedCornerShape(UIRadiusCard))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = UIFriendBarTitleColor,
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = UIFriendBarItemSubtitleColor,
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = UIFriendBarTagTextBlue,
            ),
        )
    }
}

private fun encodeRoleAssignments(map: Map<String, String>): String =
    map.entries.joinToString("\n") { "${it.key}\t${it.value}" }

private fun decodeRoleAssignments(raw: String): Map<String, String> {
    if (raw.isBlank()) return emptyMap()
    return raw.lineSequence()
        .mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                parts[0] to parts[1]
            } else null
        }
        .toMap()
}

private fun assignOrSwapRole(
    current: Map<String, String>,
    targetFriendId: String,
    pickedRoleKey: String,
): Map<String, String> {
    val holder = current.entries.firstOrNull { it.value == pickedRoleKey }?.key
    val prevRole = current[targetFriendId]
    val next = current.toMutableMap()
    if (holder != null && holder != targetFriendId && prevRole != null) {
        next[holder] = prevRole
    }
    next[targetFriendId] = pickedRoleKey
    return next
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StorytellerSetupAssignmentCard(
    selectedIds: List<String>,
    friends: List<UIClocktowerFriend>,
    scriptRoles: List<UIClocktowerScriptRole>,
    assignedByFriendId: Map<String, String>,
    lockedFriendIds: Set<String>,
    drunkDisguiseKey: String?,
    lunaticDisguiseKey: String?,
    redHerringSeat: Int?,
    goodTwinSeat: Int?,
    grandmotherChildSeat: Int?,
    check: UIClocktowerManualCheck,
    onRandomize: () -> Unit,
    onToggleLock: (String) -> Unit,
    onClearLocks: () -> Unit,
    onPickRoleForFriend: (String) -> Unit,
    onSelectDrunkDisguise: (String) -> Unit,
    onSelectLunaticDisguise: (String) -> Unit,
    onSelectRedHerring: (Int) -> Unit,
    onSelectGoodTwinSeat: (Int) -> Unit,
    onSelectGrandmotherChildSeat: (Int) -> Unit,
) {
    val allLocked = selectedIds.isNotEmpty() && selectedIds.all { it in lockedFriendIds }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .uiCard(shape = RoundedCornerShape(UIRadiusCard))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "说书人发牌配置",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UIFriendBarTitleColor,
                )
                if (check.summary.isNotBlank()) {
                    Text(
                        text = check.summary,
                        fontSize = 11.5.sp,
                        color = if (check.valid) UIFriendBarOnlineGreen else UIFriendBarRed,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (lockedFriendIds.isNotEmpty()) {
                    Text(
                        text = "解锁 (${lockedFriendIds.size})",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UIAtelierBrass,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(UIAtelierBrassBg)
                            .border(0.6.dp, UIAtelierBrass.copy(alpha = 0.45f), RoundedCornerShape(50))
                            .clickable(onClick = onClearLocks)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                Text(
                    text = when {
                        allLocked -> "全部已锁"
                        lockedFriendIds.isNotEmpty() -> "随机未锁"
                        else -> "随机配平"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (allLocked) UIFriendBarItemSubtitleColor else UIFriendBarTagTextBlue,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (allLocked) UIFieldFill else UIFriendBarTagTextBlue.copy(alpha = 0.12f),
                        )
                        .clickable(enabled = !allLocked, onClick = onRandomize)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        Text(
            text = "点击角色可指定或互换；点右侧锁图标固定该席位，随机时只重排未锁定角色",
            fontSize = 11.sp,
            color = UIFriendBarItemSubtitleColor,
        )

        if (!check.error.isNullOrBlank()) {
            Text(
                text = check.error,
                fontSize = 12.sp,
                color = UIFriendBarRed,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(UIRadiusControl))
                    .background(UIFriendBarRed.copy(alpha = 0.08f))
                    .border(0.7.dp, UIFriendBarRed.copy(alpha = 0.3f), RoundedCornerShape(UIRadiusControl))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            selectedIds.forEachIndexed { idx, fid ->
                val seatNum = idx + 1
                val friend = friends.firstOrNull { it.id == fid }
                val roleKey = assignedByFriendId[fid]
                val role = scriptRoles.firstOrNull { it.key == roleKey }
                val teamColor = role?.team?.accentColor(night = false) ?: UIFriendBarItemSubtitleColor
                val locked = fid in lockedFriendIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(UIRadiusControl))
                        .background(
                            if (locked) UIAtelierBrassBg.copy(alpha = 0.42f) else UIGlassSurfaceStrong,
                        )
                        .border(
                            width = if (locked) 0.9.dp else 0.7.dp,
                            color = if (locked) UIAtelierBrass.copy(alpha = 0.5f) else UIGlassStroke,
                            shape = RoundedCornerShape(UIRadiusControl),
                        )
                        .clickable { onPickRoleForFriend(fid) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    UIAvatar(name = friend?.name ?: "${seatNum}号", avatarPath = friend?.avatarPath, size = 28.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${seatNum}号 · ${friend?.name ?: fid}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = UIFriendBarTitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (role != null) {
                            Text(
                                text = role.abilitySummary,
                                fontSize = 10.5.sp,
                                color = UIFriendBarItemSubtitleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        text = role?.let { "${it.team.zhLabel()}·${it.name}" } ?: "点击指定",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = teamColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(teamColor.copy(alpha = 0.12f))
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(if (locked) UIAtelierBrassBg else UIFieldFill)
                            .border(
                                width = 0.7.dp,
                                color = if (locked) UIAtelierBrass.copy(alpha = 0.55f) else UIGlassStroke,
                                shape = CircleShape,
                            )
                            .clickable { onToggleLock(fid) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (locked) Icons.Filled.Lock else Icons.Outlined.LockOpen,
                            contentDescription = if (locked) "解除锁定" else "锁定身份",
                            tint = if (locked) UIAtelierBrass else UIFriendBarItemSubtitleColor,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }

        val usedKeys = assignedByFriendId.values.toSet()
        if ("DRUNK" in usedKeys) {
            val unusedTownsfolk = scriptRoles.filter {
                it.team == UIClocktowerTeam.TOWNSFOLK && it.key !in usedKeys
            }
            if (unusedTownsfolk.isNotEmpty()) {
                val effectiveDrunkKey = drunkDisguiseKey
                    ?.takeIf { k -> unusedTownsfolk.any { it.key == k } }
                    ?: unusedTownsfolk.first().key
                StorytellerOptionChipGroup(
                    title = "酒鬼自以为的身份（场外镇民）",
                    options = unusedTownsfolk.map { it.key to it.name },
                    selectedKey = effectiveDrunkKey,
                    onSelect = onSelectDrunkDisguise,
                )
            }
        }

        if ("LUNATIC" in usedKeys) {
            val demonRoles = scriptRoles.filter { it.team == UIClocktowerTeam.DEMON }
            if (demonRoles.isNotEmpty()) {
                val effectiveLunaticKey = lunaticDisguiseKey
                    ?.takeIf { k -> demonRoles.any { it.key == k } }
                    ?: demonRoles.firstOrNull { it.key in usedKeys }?.key
                    ?: demonRoles.first().key
                StorytellerOptionChipGroup(
                    title = "疯子自以为的恶魔身份（可选本板任意恶魔）",
                    options = demonRoles.map { it.key to it.name },
                    selectedKey = effectiveLunaticKey,
                    onSelect = onSelectLunaticDisguise,
                )
            }
        }

        val goodSeatEntries = selectedIds.mapIndexedNotNull { idx, fid ->
            val roleKey = assignedByFriendId[fid]
            val role = scriptRoles.firstOrNull { it.key == roleKey }
            if (role != null && (role.team == UIClocktowerTeam.TOWNSFOLK || role.team == UIClocktowerTeam.OUTSIDER)) {
                val name = friends.firstOrNull { it.id == fid }?.name ?: "${idx + 1}号"
                Triple(idx + 1, roleKey, "${idx + 1}号 $name")
            } else null
        }

        val hasFortuneTeller = "FORTUNE_TELLER" in usedKeys || drunkDisguiseKey == "FORTUNE_TELLER"
        if (hasFortuneTeller && goodSeatEntries.isNotEmpty()) {
            StorytellerOptionChipGroup(
                title = "占卜师宿敌（会被查验为恶魔）",
                options = goodSeatEntries.map { it.first.toString() to it.third },
                selectedKey = redHerringSeat?.toString(),
                onSelect = { key -> key.toIntOrNull()?.let(onSelectRedHerring) },
            )
        }

        if ("EVIL_TWIN" in usedKeys && goodSeatEntries.isNotEmpty()) {
            val effectiveTwinKey = goodTwinSeat
                ?.takeIf { seat -> goodSeatEntries.any { it.first == seat } }
                ?.toString()
                ?: goodSeatEntries.first().first.toString()
            StorytellerOptionChipGroup(
                title = "镜像双子对应的善良双子（处决之则邪恶胜）",
                options = goodSeatEntries.map { it.first.toString() to it.third },
                selectedKey = effectiveTwinKey,
                onSelect = { key -> key.toIntOrNull()?.let(onSelectGoodTwinSeat) },
            )
        }

        if ("GRANDMOTHER" in usedKeys) {
            val childEntries = goodSeatEntries.filter { it.second != "GRANDMOTHER" }
            if (childEntries.isNotEmpty()) {
                val effectiveChildKey = grandmotherChildSeat
                    ?.takeIf { seat -> childEntries.any { it.first == seat } }
                    ?.toString()
                    ?: childEntries.first().first.toString()
                StorytellerOptionChipGroup(
                    title = "祖母的孙子（恶魔击杀之则祖母殉情）",
                    options = childEntries.map { it.first.toString() to it.third },
                    selectedKey = effectiveChildKey,
                    onSelect = { key -> key.toIntOrNull()?.let(onSelectGrandmotherChildSeat) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StorytellerOptionChipGroup(
    title: String,
    options: List<Pair<String, String>>,
    selectedKey: String?,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = UIFriendBarTitleColor,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEach { (key, label) ->
                val selected = selectedKey == key
                Text(
                    text = label,
                    fontSize = 11.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) Color.White else UIFriendBarTitleColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .then(
                            if (selected) Modifier.background(UIActionBrush)
                            else Modifier
                                .background(UIGlassSurfaceStrong)
                                .border(0.7.dp, UIGlassStroke, RoundedCornerShape(50)),
                        )
                        .clickable { onSelect(key) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun StorytellerRolePickerDialog(
    seatNum: Int,
    friendName: String,
    selectedIds: List<String>,
    friends: List<UIClocktowerFriend>,
    scriptRoles: List<UIClocktowerScriptRole>,
    assignedByFriendId: Map<String, String>,
    onDismiss: () -> Unit,
    onSelectRole: (String) -> Unit,
) {
    val currentKey = assignedByFriendId[selectedIds.getOrNull(seatNum - 1)]
    val groups = listOf(
        UIClocktowerTeam.TOWNSFOLK,
        UIClocktowerTeam.OUTSIDER,
        UIClocktowerTeam.MINION,
        UIClocktowerTeam.DEMON,
    )
    val initialTeam = remember(currentKey, scriptRoles) {
        scriptRoles.firstOrNull { it.key == currentKey }?.team ?: UIClocktowerTeam.TOWNSFOLK
    }
    var activeTeamTabName by remember(seatNum, currentKey) { mutableStateOf(initialTeam.name) }
    val activeTeamTab = groups.firstOrNull { it.name == activeTeamTabName } ?: UIClocktowerTeam.TOWNSFOLK
    val teamRoles = scriptRoles.filter { it.team == activeTeamTab }
    val teamColor = activeTeamTab.accentColor(night = false)
    val listScrollState = rememberScrollState()
    LaunchedEffect(activeTeamTab) {
        listScrollState.scrollTo(0)
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 16.dp)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "为 ${seatNum}号「$friendName」指定身份",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = UIFriendBarTitleColor,
                )
                Text(
                    text = "关闭",
                    fontSize = 12.5.sp,
                    color = UIFriendBarTagTextBlue,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Text(
                text = "按阵营切换；标「⇄ 互换」表示该身份已被占用，点选将与对应玩家对调",
                fontSize = 11.5.sp,
                color = UIFriendBarItemSubtitleColor,
            )
            UIUnderlineTabs(
                tabs = groups.map { team ->
                    UIUnderlineTabItem(team.name, team.zhLabel(), scriptRoles.count { it.team == team })
                },
                selectedKey = activeTeamTab.name,
                onSelect = { activeTeamTabName = it },
                horizontalSpacing = 14.dp,
            )
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(listScrollState)
                    .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                    .padding(vertical = 4.dp),
            ) {
                teamRoles.forEachIndexed { idx, role ->
                    if (idx > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp)
                                .height(0.6.dp)
                                .background(UISeparator),
                        )
                    }
                    val holderFid = assignedByFriendId.entries.firstOrNull { it.value == role.key }?.key
                    val holderSeat = holderFid?.let { selectedIds.indexOf(it) + 1 }?.takeIf { it > 0 }
                    val holderName = holderFid?.let { id -> friends.firstOrNull { it.id == id }?.name }
                    val isSelected = role.key == currentKey
                    val needsSwap = !isSelected && holderSeat != null
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectRole(role.key) }
                            .background(
                                when {
                                    isSelected -> teamColor.copy(alpha = 0.09f)
                                    needsSwap -> UIAtelierBrassBg.copy(alpha = 0.45f)
                                    else -> Color.Transparent
                                },
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = role.name,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when {
                                        isSelected -> teamColor
                                        needsSwap -> UIAtelierBrass
                                        else -> UIFriendBarTitleColor
                                    },
                                )
                                if (role.requiresStoryteller) {
                                    Text(
                                        text = "需说书人",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = UIFriendBarTagTextBlue,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(UIFriendBarTagTextBlue.copy(alpha = 0.12f))
                                            .padding(horizontal = 6.dp, vertical = 1.dp),
                                    )
                                }
                                if (needsSwap) {
                                    Text(
                                        text = "已选·${holderSeat}号${holderName?.let { " $it" }.orEmpty()}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = UIAtelierBrass,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(UIAtelierBrassBg)
                                            .border(
                                                0.6.dp,
                                                UIAtelierBrass.copy(alpha = 0.45f),
                                                RoundedCornerShape(50),
                                            )
                                            .padding(horizontal = 6.dp, vertical = 1.dp),
                                    )
                                }
                            }
                            Text(
                                text = role.abilitySummary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = UIFriendBarItemSubtitleColor,
                            )
                        }
                        if (isSelected) {
                            Text(
                                text = "✓ 当前",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = teamColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(teamColor.copy(alpha = 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        } else if (needsSwap) {
                            Text(
                                text = "⇄ 互换",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIAtelierBrass,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(UIAtelierBrassBg)
                                    .border(
                                        0.7.dp,
                                        UIAtelierBrass.copy(alpha = 0.55f),
                                        RoundedCornerShape(50),
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
