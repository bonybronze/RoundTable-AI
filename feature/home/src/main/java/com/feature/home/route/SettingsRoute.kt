package com.feature.home.route

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.core.repository.settings.AIProviderCatalog
import com.core.repository.settings.TTSProviderCatalog
import com.feature.home.vm.SettingsViewModel
import com.ui.home.UIModelProvidersPage
import com.ui.home.UIModelSettingsPage
import com.ui.home.UISettingsHomePage
import com.ui.home.UITtsSettingsPage

/** 设置页三层导航：首页总览 -> 服务商列表 / TTS -> 单个服务商配置。 */
private enum class SettingsPage { Home, ModelList, ModelDetail, Tts }

@Composable
fun SettingsRoute(
    onExit: () -> Unit,
    viewModel: SettingsViewModel = viewModel(),
    embeddedInHome: Boolean = false,
    userAvatarPath: String? = null,
    onPickUserAvatar: () -> Unit = {},
    onSubPageChange: (Boolean) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var page by remember { mutableStateOf(SettingsPage.Home) }

    LaunchedEffect(page) {
        onSubPageChange(page != SettingsPage.Home)
    }

    BackHandler(enabled = !embeddedInHome || page != SettingsPage.Home) {
        page = when (page) {
            SettingsPage.ModelDetail -> SettingsPage.ModelList
            SettingsPage.ModelList, SettingsPage.Tts -> SettingsPage.Home
            SettingsPage.Home -> {
                onExit()
                SettingsPage.Home
            }
        }
    }

    when (page) {
        SettingsPage.Home -> UISettingsHomePage(
            state = state,
            onBack = onExit,
            onOpenModel = { page = SettingsPage.ModelList },
            onOpenTts = { page = SettingsPage.Tts },
            onThemeModeSelect = viewModel::selectThemeMode,
            embeddedInHome = embeddedInHome,
            userAvatarPath = userAvatarPath,
            onPickUserAvatar = onPickUserAvatar,
        )

        SettingsPage.ModelList -> UIModelProvidersPage(
            state = state,
            onBack = { page = SettingsPage.Home },
            onOpenProvider = { providerId ->
                viewModel.selectProvider(providerId)
                page = SettingsPage.ModelDetail
            },
            onAddCustom = {
                viewModel.addCustom()
                page = SettingsPage.ModelDetail
            },
            onDeleteCustom = viewModel::deleteCustom,
            onAcknowledgeDisclaimer = viewModel::acknowledgeKeyDisclaimer,
        )

        SettingsPage.ModelDetail -> UIModelSettingsPage(
            state = state,
            onBack = { page = SettingsPage.ModelList },
            onProviderSelect = viewModel::selectProvider,
            onKeyChange = viewModel::setKeyInput,
            onAccessKeyIdChange = viewModel::setAccessKeyIdInput,
            onAccessKeySecretChange = viewModel::setAccessKeySecretInput,
            onBaseUrlChange = viewModel::setBaseUrlInput,
            onModelSelect = viewModel::selectModel,
            onSave = viewModel::verifyAndSave,
            onClearKey = viewModel::clearKey,
            onRefreshPrice = viewModel::refreshPrice,
            onAddCustom = viewModel::addCustom,
            onDeleteCustom = viewModel::deleteCustom,
            onCustomNameChange = viewModel::setCustomNameInput,
            onRenameCustom = viewModel::renameCustom,
            onGroupSelect = viewModel::selectGroup,
            onAddGroup = viewModel::addGroup,
            onDeleteGroup = viewModel::deleteGroup,
            onGroupNameChange = viewModel::setGroupNameInput,
            onRenameGroup = viewModel::renameGroup,
            onOpenConsole = { providerId ->
                val url = AIProviderCatalog.byId(providerId)?.consoleUrl.orEmpty()
                openUrl(context, url)
            }
        )

        SettingsPage.Tts -> UITtsSettingsPage(
            state = state.tts,
            onBack = { page = SettingsPage.Home },
            onProviderSelect = viewModel::selectTtsProvider,
            onKeyChange = viewModel::setTtsKeyInput,
            onSecretChange = viewModel::setTtsSecretInput,
            onAppIdChange = viewModel::setTtsAppIdInput,
            onBaseUrlChange = viewModel::setTtsBaseUrlInput,
            onToggleVisible = viewModel::toggleTtsKeyVisible,
            onTestAndSave = viewModel::testAndSaveTtsCredential,
            onClearKey = viewModel::clearTtsKey,
            onOpenConsole = { providerId ->
                val url = TTSProviderCatalog.byId(providerId)?.consoleUrl.orEmpty()
                openUrl(context, url)
            }
        )
    }
}

private fun openUrl(context: android.content.Context, url: String) {
    if (url.isNotBlank()) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
