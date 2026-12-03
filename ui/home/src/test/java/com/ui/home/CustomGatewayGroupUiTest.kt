package com.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 自定义网关分组列表展示与「添加分组」对话框输入校验测试。
 */
class CustomGatewayGroupUiTest {

    @Test
    fun `添加分组允许留空自动命名，重命名禁止空白名`() {
        assertNull(validateGroupName("", listOf("默认", "VIP"), allowBlank = true))
        assertNull(validateGroupName("   ", listOf("默认", "VIP"), allowBlank = true))
        assertNotNull(validateGroupName("", listOf("默认", "VIP"), allowBlank = false))
    }

    @Test
    fun `分组重名校验忽略前后空格与大小写`() {
        val existing = listOf("默认", "VIP")
        assertNotNull(validateGroupName(" vip ", existing, allowBlank = true))
        assertNotNull(validateGroupName("默认", existing, allowBlank = false))
        assertNull(validateGroupName("Claude 专组", existing, allowBlank = true))
    }

    @Test
    fun `UIProviderOption 与 UIModelSettingsState 保留多分组密钥与切换焦点`() {
        val groups = listOf(
            UIProviderGroup(id = "g1", name = "默认", maskedKey = "sk-a••••1111", hasKey = true, modelCount = 8),
            UIProviderGroup(id = "g2", name = "VIP", maskedKey = "sk-b••••2222", hasKey = true, modelCount = 15),
        )
        val provider = UIProviderOption(
            id = "custom_1",
            name = "星云中转",
            description = "自定义 OpenAI 兼容接口 · 2个分组",
            maskedKey = "sk-a••••1111",
            hasKey = true,
            editableBaseUrl = true,
            baseUrl = "https://relay.example.com/v1",
            isGateway = true,
            customId = "custom_1",
            groups = groups,
        )
        val state = UIModelSettingsState(
            providers = listOf(provider),
            selectedProviderId = "custom_1",
            baseUrlInput = provider.baseUrl,
            groups = groups,
            selectedGroupId = "g2",
        )

        assertEquals(2, state.selectedProvider?.groups?.size)
        assertEquals("g2", state.selectedGroup?.id)
        assertEquals("VIP", state.selectedGroup?.name)
        assertTrue(state.canSave)
    }
}
