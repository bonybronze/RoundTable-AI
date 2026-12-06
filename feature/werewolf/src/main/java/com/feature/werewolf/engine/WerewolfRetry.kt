package com.feature.werewolf.engine

import com.core.ai.entity.IAI
import com.core.repository.settings.CustomGroupCodec
import com.core.table.TableRetryCoordinator
import com.core.table.TableRetryPrompt

typealias RetryPrompt = TableRetryPrompt
typealias RetryDecision = com.core.table.RetryDecision
typealias WerewolfRetryCoordinator = TableRetryCoordinator

/**
 * 狼人杀重试包装器：委托至 `:core:table` 的 [com.core.table.RetryableAI]，
 * 仅注入中转分组模型 ID 解析逻辑。
 */
class RetryableAI(
    delegate: IAI,
    seat: Int,
    seatName: String,
    coordinator: WerewolfRetryCoordinator,
) : com.core.table.RetryableAI(
    delegate = delegate,
    seat = seat,
    seatName = seatName,
    coordinator = coordinator,
    modelIdFormatter = CustomGroupCodec::rawModelId,
)
