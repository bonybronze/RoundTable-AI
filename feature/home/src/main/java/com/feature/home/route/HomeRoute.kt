package com.feature.home.route

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.core.ai.model.Friend
import com.core.ai.probe.ApiCheck
import com.core.ai.probe.ApiCheckState
import com.core.ai.probe.formatProbeElapsed
import com.feature.agent.contract.AgentScreen
import com.feature.agent.route.AgentRoute
import com.feature.home.contract.HomeScreen
import com.feature.home.contract.HomeTab
import com.feature.home.vm.HomeViewModel
import com.feature.room.contract.RoomScreen
import com.feature.room.route.RoomRoute
import com.feature.undercover.route.UndercoverRoute
import com.feature.werewolf.route.WerewolfRoute
import com.ui.agent.data.UIFriendListData
import com.ui.agent.data.UIFriendProbeState
import com.ui.common.UIAvatarCropDialog
import com.ui.common.UIGroupMember
import com.ui.common.data.getRandomColor
import com.ui.common.pageInsetsTop
import com.ui.common.theme.UIActionSheet
import com.ui.common.theme.UIActionSheetItem
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIHomeHeaderBar
import com.ui.common.theme.UIUnderlineTabItem
import com.ui.common.theme.UIUnderlineTabs
import com.ui.home.UIFriendPage
import com.ui.home.UIHomeFloatingNavBar
import com.ui.home.UIRoomsPage
import com.ui.room.data.UIRoomData

@Composable
fun HomeRoute(viewModel: HomeViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var userCropUri by remember { mutableStateOf<Uri?>(null) }
    val userAvatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) userCropUri = uri
    }
    val pickUserAvatar: () -> Unit = {
        userAvatarPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    var werewolfInSubPage by remember { mutableStateOf(false) }
    var undercoverInSubPage by remember { mutableStateOf(false) }
    var settingsInSubPage by remember { mutableStateOf(false) }
    var activeGameTab by rememberSaveable { mutableStateOf("WEREWOLF") }
    var werewolfLaunchSetupSignal by remember { mutableIntStateOf(0) }
    var undercoverLaunchSetupSignal by remember { mutableIntStateOf(0) }
    var showQuickCreateSheet by remember { mutableStateOf(false) }

    val pendingUserCrop = userCropUri
    if (pendingUserCrop != null) {
        UIAvatarCropDialog(
            uri = pendingUserCrop,
            onCancel = { userCropUri = null },
            onConfirm = { bytes ->
                userCropUri = null
                viewModel.setUserAvatar(bytes)
            }
        )
    }

    if (showQuickCreateSheet) {
        UIActionSheet(
            title = "新建",
            onDismiss = { showQuickCreateSheet = false },
            items = listOf(
                UIActionSheetItem(
                    label = "新建 AI 好友",
                    onClick = {
                        showQuickCreateSheet = false
                        viewModel.openCreate()
                    }
                ),
                UIActionSheetItem(
                    label = "新建聊天室",
                    onClick = {
                        showQuickCreateSheet = false
                        viewModel.openRoomCreate()
                    }
                ),
                UIActionSheetItem(
                    label = "新开狼人杀对局",
                    onClick = {
                        showQuickCreateSheet = false
                        activeGameTab = "WEREWOLF"
                        viewModel.selectTab(HomeTab.WEREWOLF)
                        werewolfLaunchSetupSignal++
                    }
                ),
                UIActionSheetItem(
                    label = "新开谁是卧底",
                    onClick = {
                        showQuickCreateSheet = false
                        activeGameTab = "UNDERCOVER"
                        viewModel.selectTab(HomeTab.WEREWOLF)
                        undercoverLaunchSetupSignal++
                    }
                ),
            )
        )
    }

    val gamesInSubPage = werewolfInSubPage || undercoverInSubPage
    val isEmbeddedTopTab = state.screen == HomeScreen.List
    val showBottomBar = isEmbeddedTopTab && when (state.tab) {
        HomeTab.AGENTS, HomeTab.ROOMS -> true
        HomeTab.WEREWOLF -> !gamesInSubPage
        HomeTab.SETTINGS -> !settingsInSubPage
    }

    // 非首页 Tab 时按返回先回到第一个 Tab；子路由内让子路由自己接管返回键
    BackHandler(
        enabled = when {
            state.screen == HomeScreen.List -> state.tab != HomeTab.AGENTS && !gamesInSubPage && !settingsInSubPage
            state.screen == HomeScreen.Settings || state.screen == HomeScreen.Werewolf -> false
            else -> true
        }
    ) {
        if (state.screen == HomeScreen.List) {
            viewModel.selectTab(HomeTab.AGENTS)
        } else {
            viewModel.back()
        }
    }

    val roomsUi = remember(state.visibleRooms, state.friends) {
        state.visibleRooms.map { room ->
            val members = room.memberIds.mapNotNull { id ->
                state.friends.firstOrNull { it.id == id }
            }.map { UIGroupMember(name = it.name, avatarPath = it.avatarPath) }
            UIRoomData(
                id = room.id,
                name = room.name,
                memberCount = room.memberIds.size,
                pinned = room.pinned,
                avatarPath = room.avatarPath,
                memberAvatars = members
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (state.screen) {
            HomeScreen.List -> when (state.tab) {
                HomeTab.AGENTS -> UIFriendPage(
                    list = state.visibleFriends.map { friend ->
                        friend.toUiModel(state.apiChecks[friend.id])
                    },
                    createdCount = state.friends.size,
                    userAvatarPath = state.userAvatarPath,
                    searchText = state.search,
                    onSearchTextChange = viewModel::updateSearch,
                    onCreateClick = viewModel::openCreate,
                    onFriendClick = { viewModel.openChat(it.id) },
                    onEditFriend = { viewModel.startEditFriend(it) },
                    onDeleteFriend = { viewModel.deleteFriend(it) },
                    onPickUserAvatar = pickUserAvatar,
                    isProbing = state.isProbing,
                    probeCompleted = state.probeProgress.completed,
                    probeTotal = state.probeProgress.total,
                    probedCount = state.probedCount,
                    aliveCount = state.aliveCount,
                    failedCount = state.failedCount,
                    onProbeAll = { viewModel.probeAllFriends(force = true) },
                    onProbeFailed = viewModel::probeFailedFriends,
                    onProbeFriend = viewModel::probeFriend,
                    onCancelProbe = viewModel::cancelProbe,
                )

                HomeTab.ROOMS -> UIRoomsPage(
                    rooms = roomsUi,
                    userAvatarPath = state.userAvatarPath,
                    searchText = state.search,
                    onSearchTextChange = viewModel::updateSearch,
                    onCreateRoom = viewModel::openRoomCreate,
                    onRoomClick = { viewModel.openRoom(it.id) },
                    onDeleteRoom = { viewModel.deleteRoom(it) },
                    onTogglePin = { viewModel.toggleRoomPin(it) },
                    onPickUserAvatar = pickUserAvatar,
                )

                HomeTab.WEREWOLF -> {
                    val gamesTabs = remember {
                        listOf(
                            UIUnderlineTabItem(key = "WEREWOLF", label = "狼人杀"),
                            UIUnderlineTabItem(key = "UNDERCOVER", label = "谁是卧底"),
                        )
                    }
                    val activeSubPage = if (activeGameTab == "WEREWOLF") werewolfInSubPage else undercoverInSubPage
                    UIGradientBackground(modifier = Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (!activeSubPage) {
                                Column(modifier = Modifier.pageInsetsTop()) {
                                    UIHomeHeaderBar(
                                        title = "桌游",
                                        userAvatarPath = state.userAvatarPath,
                                        onAvatarClick = pickUserAvatar,
                                    )
                                    UIUnderlineTabs(
                                        tabs = gamesTabs,
                                        selectedKey = activeGameTab,
                                        onSelect = { activeGameTab = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                if (activeGameTab == "WEREWOLF") {
                                    WerewolfRoute(
                                        onExit = { viewModel.selectTab(HomeTab.AGENTS) },
                                        embeddedInHome = true,
                                        hideTopBar = true,
                                        userAvatarPath = state.userAvatarPath,
                                        onPickUserAvatar = pickUserAvatar,
                                        launchSetupSignal = werewolfLaunchSetupSignal,
                                        onSubPageChange = { inSub -> werewolfInSubPage = inSub },
                                    )
                                } else {
                                    UndercoverRoute(
                                        onExit = { viewModel.selectTab(HomeTab.AGENTS) },
                                        embeddedInHome = true,
                                        hideTopBar = true,
                                        userAvatarPath = state.userAvatarPath,
                                        onPickUserAvatar = pickUserAvatar,
                                        launchSetupSignal = undercoverLaunchSetupSignal,
                                        onSubPageChange = { inSub -> undercoverInSubPage = inSub },
                                    )
                                }
                            }
                        }
                    }
                }

                HomeTab.SETTINGS -> SettingsRoute(
                    onExit = { viewModel.selectTab(HomeTab.AGENTS) },
                    embeddedInHome = true,
                    userAvatarPath = state.userAvatarPath,
                    onPickUserAvatar = pickUserAvatar,
                    onSubPageChange = { inSub -> settingsInSubPage = inSub },
                )
            }

            HomeScreen.Create -> AgentRoute(
                initial = AgentScreen.Create,
                onExit = {
                    viewModel.back()
                    viewModel.refresh()
                },
                onOpenSettings = viewModel::openSettings
            )

            is HomeScreen.Chat -> AgentRoute(
                initial = AgentScreen.Chat((state.screen as HomeScreen.Chat).friendId),
                onExit = {
                    viewModel.back()
                    viewModel.refresh()
                },
                onOpenSettings = viewModel::openSettings
            )

            is HomeScreen.EditFriend -> AgentRoute(
                initial = AgentScreen.Edit((state.screen as HomeScreen.EditFriend).friendId),
                onExit = {
                    viewModel.back()
                    viewModel.refresh()
                },
                onOpenSettings = viewModel::openSettings
            )

            HomeScreen.RoomCreate -> RoomRoute(
                initial = RoomScreen.Create,
                onExit = {
                    viewModel.back()
                    viewModel.refresh()
                }
            )

            is HomeScreen.RoomChat -> RoomRoute(
                initial = RoomScreen.Chat((state.screen as HomeScreen.RoomChat).roomId),
                onExit = {
                    viewModel.back()
                    viewModel.refresh()
                }
            )

            HomeScreen.Settings -> SettingsRoute(onExit = viewModel::back)

            HomeScreen.Werewolf -> WerewolfRoute(
                onExit = {
                    viewModel.back()
                    viewModel.refresh()
                }
            )
        }

        if (showBottomBar) {
            UIHomeFloatingNavBar(
                selectedKey = state.tab.name,
                onSelect = { key ->
                    val nextTab = HomeTab.entries.firstOrNull { it.name == key } ?: HomeTab.AGENTS
                    werewolfInSubPage = false
                    undercoverInSubPage = false
                    settingsInSubPage = false
                    viewModel.selectTab(nextTab)
                },
                onCenterAction = {
                    when (state.tab) {
                        HomeTab.AGENTS -> viewModel.openCreate()
                        HomeTab.ROOMS -> viewModel.openRoomCreate()
                        HomeTab.WEREWOLF -> if (activeGameTab == "WEREWOLF") {
                            werewolfLaunchSetupSignal++
                        } else {
                            undercoverLaunchSetupSignal++
                        }
                        HomeTab.SETTINGS -> showQuickCreateSheet = true
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

private fun Friend.toUiModel(check: ApiCheck?): UIFriendListData {
    val probeState = when (check?.state) {
        ApiCheckState.OK -> UIFriendProbeState.OK
        ApiCheckState.CHECKING -> UIFriendProbeState.CHECKING
        ApiCheckState.FAILED -> UIFriendProbeState.FAILED
        null -> UIFriendProbeState.IDLE
    }
    return UIFriendListData(
        id = id,
        name = name,
        modelTag = model,
        role = role.ifBlank { "AI 好友" },
        source = company.ifBlank { brand },
        usageCount = if (messages.isEmpty()) "尚未开始对话" else "${messages.size} 条消息",
        avatarBgColor = getRandomColor(name),
        avatarTextColor = Color(0xFF374151),
        isOnline = probeState == UIFriendProbeState.OK,
        avatarPath = avatarPath,
        probeState = probeState,
        probeLatency = if (probeState == UIFriendProbeState.OK) {
            check?.elapsedMs?.let(::formatProbeElapsed)
        } else {
            null
        },
        probeError = if (probeState == UIFriendProbeState.FAILED) check?.message else null,
    )
}
