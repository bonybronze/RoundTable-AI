package com.core.avatar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AvatarCatalogTest {

    @Test
    fun `parseCatalogJson parses manifest entries and infers engine`() {
        val raw = """
            [
              {
                "id": "deepseek_fish",
                "name": "DeepSeek 蓝鲸鱼娘",
                "modelPath": "model_deepseek_fish/deepseek_fish.model3.json",
                "category": "原创",
                "subtitle": "蓝白女仆装",
                "tags": ["蓝发", "鲸尾"],
                "default": true,
                "extraField": 42
              },
              {
                "id": "",
                "name": "",
                "modelPath": "/skins/cat_maid/cat.vrm"
              }
            ]
        """.trimIndent()

        val parsed = AvatarCatalog.parseCatalogJson(raw)

        assertEquals(2, parsed.size)
        assertEquals(AvatarEngine.LIVE2D, parsed[0].engine)
        assertEquals("deepseek_fish", parsed[0].id)
        assertEquals(true, parsed[0].isDefault)

        assertEquals(AvatarEngine.VRM, parsed[1].engine)
        assertEquals("cat_maid", parsed[1].id)
        assertEquals("Cat Maid", parsed[1].name)
        assertEquals("skins/cat_maid/cat.vrm", parsed[1].modelPath)
    }

    @Test
    fun `mergeSkins prioritizes manifest metadata and appends discovered skins`() {
        val manifest = listOf(
            AvatarSkin(
                id = "deepseek_fish",
                name = "DeepSeek 蓝鲸鱼娘",
                modelPath = "model_deepseek_fish/deepseek_fish.model3.json",
                category = "原创",
                isDefault = true
            )
        )
        val discovered = listOf(
            AvatarSkin(
                id = "deepseek_fish",
                name = "Deepseek Fish",
                modelPath = "model_deepseek_fish/deepseek_fish.model3.json",
                previewPath = "model_deepseek_fish/preview.png"
            ),
            AvatarSkin(
                id = "fox_miko",
                name = "Fox Miko",
                modelPath = "local/fox_miko/avatar.vrm",
                category = "本地 VRM",
                isLocal = true
            )
        )

        val merged = AvatarCatalog.mergeSkins(manifest, discovered)

        assertEquals(2, merged.size)
        assertEquals("DeepSeek 蓝鲸鱼娘", merged[0].name)
        assertEquals("model_deepseek_fish/preview.png", merged[0].previewPath)
        assertEquals("fox_miko", merged[1].id)
        assertEquals(AvatarEngine.VRM, merged[1].engine)
    }

    @Test
    fun `search resolve and displayLabel behave consistently across engines`() {
        val skins = listOf(
            AvatarSkin(id = "a", name = "A", modelPath = "a/a.model3.json", category = "萌系", isDefault = true),
            AvatarSkin(id = "b", name = "Seed-san", modelPath = "local/b/avatar.vrm", category = "本地 VRM", isLocal = true),
            AvatarSkin(id = "c", name = "C", modelPath = "c/c.model3.json", category = "科幻", tags = listOf("机械"))
        )

        assertEquals(listOf("萌系", "本地 VRM", "科幻"), AvatarCatalog.categoriesOf(skins))
        assertEquals(listOf("b"), AvatarCatalog.search(skins, "seed").map { it.id })
        assertEquals(listOf("c"), AvatarCatalog.search(skins, "", category = "科幻").map { it.id })
        assertNull(AvatarCatalog.resolve(emptyList(), "a", "b"))
        assertEquals("b", AvatarCatalog.resolve(skins, "b", "a")?.id)
        assertEquals("a", AvatarCatalog.resolve(skins, "missing", null)?.id)
        assertEquals("跟随默认 · A", AvatarCatalog.displayLabel(skins, null, null))
        assertEquals("Seed-san", AvatarCatalog.displayLabel(skins, "b", null))
        assertEquals("未知皮套（已回落：A）", AvatarCatalog.displayLabel(skins, "deleted", null))
    }

    @Test
    fun `deriveId and formatDisplayName preserve CJK, spaces, and dotted folder names`() {
        assertEquals("椿", AvatarCatalog.deriveId("椿", "椿.model3.json"))
        assertEquals("椿", AvatarCatalog.formatDisplayName("椿"))
        assertEquals("March 7th", AvatarCatalog.deriveId("March 7th", "march 7th.model3.json"))
        assertEquals("March 7th", AvatarCatalog.formatDisplayName("March 7th"))
        assertEquals("Ellen.Joe", AvatarCatalog.deriveId("Ellen.Joe", "model.model3.json"))
    }
}
