package com.feature.agent.vm

import com.feature.agent.model.Provider
import org.junit.Assert.assertEquals
import org.junit.Test

class FriendModelEditTest {

    private val providers = listOf(
        Provider(
            brand = "DeepSeek",
            company = "深度求索",
            defaultModel = "deepseek-chat",
            fallbackModels = listOf("deepseek-chat", "deepseek-reasoner")
        ),
        Provider(
            brand = "OpenRouter",
            company = "OpenRouter",
            defaultModel = "openai/gpt-4o-mini",
            fallbackModels = listOf("openai/gpt-4o-mini", "anthropic/claude-sonnet-4"),
            isGateway = true
        )
    )

    @Test
    fun `切换厂商与模型时同步更新品牌公司和模型`() {
        val resolved = resolveEditedModel(
            currentBrand = "DeepSeek",
            currentCompany = "深度求索",
            currentModel = "deepseek-chat",
            targetBrand = "OpenRouter",
            targetModel = "anthropic/claude-sonnet-4",
            providers = providers
        )

        assertEquals("OpenRouter", resolved.brand)
        assertEquals("OpenRouter", resolved.company)
        assertEquals("anthropic/claude-sonnet-4", resolved.model)
    }

    @Test
    fun `原厂商被移除但未重选时保留原有厂商和模型`() {
        val resolved = resolveEditedModel(
            currentBrand = "火山方舟",
            currentCompany = "字节跳动",
            currentModel = "doubao-pro-32k",
            targetBrand = "火山方舟",
            targetModel = "doubao-pro-32k",
            providers = providers
        )

        assertEquals("火山方舟", resolved.brand)
        assertEquals("字节跳动", resolved.company)
        assertEquals("doubao-pro-32k", resolved.model)
    }

    @Test
    fun `目标模型为空且切换了厂商时兜底使用新厂商默认模型`() {
        val resolved = resolveEditedModel(
            currentBrand = "OpenRouter",
            currentCompany = "OpenRouter",
            currentModel = "openai/gpt-4o-mini",
            targetBrand = "DeepSeek",
            targetModel = "  ",
            providers = providers
        )

        assertEquals("DeepSeek", resolved.brand)
        assertEquals("深度求索", resolved.company)
        assertEquals("deepseek-chat", resolved.model)
    }

    @Test
    fun `编辑页加载列表未包含原模型时保留原模型不被静默替换`() {
        val selected = pickLoadedModel(
            currentSelection = "legacy-custom-model",
            available = listOf("deepseek-chat", "deepseek-reasoner"),
            defaultModel = "deepseek-chat",
            preserveModel = "legacy-custom-model"
        )

        assertEquals("legacy-custom-model", selected)
    }

    @Test
    fun `切换厂商后旧模型不在新列表中时切到新厂商默认模型`() {
        val selected = pickLoadedModel(
            currentSelection = "openai/gpt-4o-mini",
            available = listOf("deepseek-chat", "deepseek-reasoner"),
            defaultModel = "deepseek-chat",
            preserveModel = null
        )

        assertEquals("deepseek-chat", selected)
    }
}
