package com.core.ai.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Live2DSkinCatalogTest {

    @Test
    fun `parseCatalogJson parses manifest entries and tolerates unknown fields`() {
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
                "modelPath": "/skins/cat_maid/cat.model3.json"
              }
            ]
        """.trimIndent()

        val parsed = Live2DSkinCatalog.parseCatalogJson(raw)

        assertEquals(2, parsed.size)
        assertEquals("deepseek_fish", parsed[0].id)
        assertEquals("原创", parsed[0].category)
        assertEquals(listOf("蓝发", "鲸尾"), parsed[0].tags)
        assertEquals(true, parsed[0].isDefault)

        assertEquals("cat_maid", parsed[1].id)
        assertEquals("Cat Maid", parsed[1].name)
        assertEquals("skins/cat_maid/cat.model3.json", parsed[1].modelPath)
    }

    @Test
    fun `mergeSkins prioritizes manifest metadata and appends discovered skins`() {
        val manifest = listOf(
            Live2DSkin(
                id = "deepseek_fish",
                name = "DeepSeek 蓝鲸鱼娘",
                modelPath = "model_deepseek_fish/deepseek_fish.model3.json",
                category = "原创",
                isDefault = true
            )
        )
        val discovered = listOf(
            Live2DSkin(
                id = "deepseek_fish",
                name = "Deepseek Fish",
                modelPath = "model_deepseek_fish/deepseek_fish.model3.json",
                previewPath = "model_deepseek_fish/preview.png"
            ),
            Live2DSkin(
                id = "fox_miko",
                name = "Fox Miko",
                modelPath = "skins/fox_miko/fox_miko.model3.json",
                category = "和风"
            )
        )

        val merged = Live2DSkinCatalog.mergeSkins(manifest, discovered)

        assertEquals(2, merged.size)
        assertEquals("DeepSeek 蓝鲸鱼娘", merged[0].name)
        assertEquals("model_deepseek_fish/preview.png", merged[0].previewPath)
        assertEquals("fox_miko", merged[1].id)
    }

    @Test
    fun `search and categories scale across 25 built-in skins`() {
        val skins = (1..25).map { idx ->
            val cat = when {
                idx <= 8 -> "萌系"
                idx <= 16 -> "古风"
                else -> "科幻"
            }
            Live2DSkin(
                id = "skin_$idx",
                name = "角色皮套 $idx",
                modelPath = "skins/skin_$idx/skin_$idx.model3.json",
                category = cat,
                subtitle = if (idx == 22) "银发机械娘" else "内置形象 $idx",
                tags = if (idx == 7) listOf("狐耳", "巫女") else listOf(cat),
                isDefault = idx == 1
            )
        }

        assertEquals(listOf("萌系", "古风", "科幻"), Live2DSkinCatalog.categoriesOf(skins))
        assertEquals(8, Live2DSkinCatalog.search(skins, "", category = "古风").size)
        assertEquals(listOf("skin_22"), Live2DSkinCatalog.search(skins, "机械娘").map { it.id })
        assertEquals(listOf("skin_7"), Live2DSkinCatalog.search(skins, "巫女").map { it.id })
    }

    @Test
    fun `resolve follows friend override then global default then catalog default`() {
        val skins = listOf(
            Live2DSkin(id = "a", name = "A", modelPath = "a/a.model3.json", isDefault = true),
            Live2DSkin(id = "b", name = "B", modelPath = "b/b.model3.json"),
            Live2DSkin(id = "c", name = "C", modelPath = "c/c.model3.json")
        )

        assertNull(Live2DSkinCatalog.resolve(emptyList(), "a", "b"))
        assertEquals("c", Live2DSkinCatalog.resolve(skins, friendSkinId = "c", defaultSkinId = "b")?.id)
        assertEquals("b", Live2DSkinCatalog.resolve(skins, friendSkinId = null, defaultSkinId = "b")?.id)
        assertEquals("b", Live2DSkinCatalog.resolve(skins, friendSkinId = "missing", defaultSkinId = "b")?.id)
        assertEquals("a", Live2DSkinCatalog.resolve(skins, friendSkinId = null, defaultSkinId = null)?.id)
    }

    @Test
    fun `displayLabel renders clear status for default explicit and missing skins`() {
        val skins = listOf(
            Live2DSkin(id = "fish", name = "DeepSeek 蓝鲸鱼娘", modelPath = "m/f.model3.json", isDefault = true),
            Live2DSkin(id = "maid", name = "女仆猫娘", modelPath = "m/m.model3.json")
        )

        assertEquals("跟随默认 · DeepSeek 蓝鲸鱼娘", Live2DSkinCatalog.displayLabel(skins, null, null))
        assertEquals("女仆猫娘", Live2DSkinCatalog.displayLabel(skins, "maid", null))
        assertEquals("未知皮套（已回落：DeepSeek 蓝鲸鱼娘）", Live2DSkinCatalog.displayLabel(skins, "deleted_id", null))
    }

    @Test
    fun `infers VRM engine from vrm extension and discovers local vrm directories`() {
        val vrmSkin = Live2DSkin(
            id = "vrm_test",
            name = "Test VRM",
            modelPath = "local/vrm_test/avatar.vrm",
            isLocal = true
        )
        assertEquals(AvatarEngine.VRM, vrmSkin.engine)
        assertEquals(AvatarEngine.LIVE2D, AvatarEngine.fromPath("model_claude/claude.model3.json"))

        val root = java.nio.file.Files.createTempDirectory("vrm_catalog_test").toFile()
        try {
            val dir = java.io.File(root, "vrm_demo")
            dir.mkdirs()
            java.io.File(dir, "avatar.vrm").writeBytes(byteArrayOf(1, 2, 3))
            java.io.File(dir, "skin.json").writeText(
                """{"id":"vrm_demo","name":"示例 3D 角色","modelPath":"local/vrm_demo/avatar.vrm","category":"本地 VRM"}""",
                Charsets.UTF_8
            )
            val loaded = Live2DSkinCatalog.loadLocalVrms(root)
            assertEquals(1, loaded.size)
            assertEquals(AvatarEngine.VRM, loaded[0].engine)
            assertEquals(true, loaded[0].isLocal)
            assertEquals("示例 3D 角色", loaded[0].name)
            assertEquals("local/vrm_demo/avatar.vrm", loaded[0].modelPath)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `validateRemoteVrmUrl requires non-empty https url`() {
        val ok = Live2DSkinCatalog.validateRemoteVrmUrl(
            "  https://raw.githubusercontent.com/pixiv/three-vrm/dev/packages/three-vrm/examples/models/VRM1_Constraint_Twist_Sample.vrm  "
        )
        assertEquals(
            "https://raw.githubusercontent.com/pixiv/three-vrm/dev/packages/three-vrm/examples/models/VRM1_Constraint_Twist_Sample.vrm",
            ok
        )
        org.junit.Assert.assertTrue(runCatching { Live2DSkinCatalog.validateRemoteVrmUrl("") }.isFailure)
        org.junit.Assert.assertTrue(runCatching { Live2DSkinCatalog.validateRemoteVrmUrl("http://example.com/a.vrm") }.isFailure)
        org.junit.Assert.assertTrue(runCatching { Live2DSkinCatalog.validateRemoteVrmUrl("file:///sdcard/a.vrm") }.isFailure)
    }

    @Test
    fun `extractVrmsFromZip extracts VRM entries from BOOTH zip archives and rejects empty zips`() {
        val tempDir = java.nio.file.Files.createTempDirectory("vrm_zip_test").toFile()
        try {
            val zipWithVrm = java.io.File(tempDir, "booth_avatar.zip")
            val storeRoot = java.io.File(tempDir, "store")
            java.util.zip.ZipOutputStream(zipWithVrm.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("README.txt"))
                zos.write("BOOTH usage terms".toByteArray())
                zos.closeEntry()

                zos.putNextEntry(java.util.zip.ZipEntry("__MACOSX/._ModelA.vrm"))
                zos.write(buildGlbVrm("""{"extensions":{"VRM":{"meta":{"title":"Junk"}}}}"""))
                zos.closeEntry()

                zos.putNextEntry(java.util.zip.ZipEntry("Model/Casual.vrm"))
                zos.write(buildGlbVrm("""{"extensions":{"VRM":{"meta":{"title":"BOOTH 角色","author":"Creator"}}}}"""))
                zos.closeEntry()
            }

            val extracted = Live2DSkinCatalog.extractVrmsFromZip(zipWithVrm, storeRoot, "本地导入")
            assertEquals(1, extracted.size)
            assertEquals("BOOTH 角色", extracted[0].name)
            assertEquals(AvatarEngine.VRM, extracted[0].engine)
            assertEquals(true, extracted[0].isLocal)

            val zipNoVrm = java.io.File(tempDir, "no_vrm.zip")
            java.util.zip.ZipOutputStream(zipNoVrm.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("outfit.vroidcustomitem"))
                zos.write(byteArrayOf(1, 2, 3))
                zos.closeEntry()
            }
            val missingErr = runCatching {
                Live2DSkinCatalog.extractVrmsFromZip(zipNoVrm, storeRoot, "本地导入")
            }
            org.junit.Assert.assertTrue(missingErr.isFailure)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun buildGlbVrm(json: String): ByteArray {
        var jsonBytes = json.toByteArray(Charsets.UTF_8)
        val pad = (4 - (jsonBytes.size % 4)) % 4
        if (pad > 0) jsonBytes += ByteArray(pad) { 0x20 }
        val totalLen = 12 + 8 + jsonBytes.size
        val buf = java.nio.ByteBuffer.allocate(totalLen).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0x46546C67)
        buf.putInt(2)
        buf.putInt(totalLen)
        buf.putInt(jsonBytes.size)
        buf.putInt(0x4E4F534A)
        buf.put(jsonBytes)
        return buf.array()
    }
}
