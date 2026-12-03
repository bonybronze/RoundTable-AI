package com.core.vrm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 解析本地 `.vrm`（glTF 2.0 二进制容器）得到的精简元数据。 */
data class VrmMetadata(
    val specVersion: String,
    val title: String? = null,
    val author: String? = null
)

object VrmMetadataParser {

    private const val GLTF_MAGIC = 0x46546C67 // "glTF" little-endian
    private const val CHUNK_JSON = 0x4E4F534A // "JSON" little-endian
    private const val MAX_JSON_CHUNK_BYTES = 16 * 1024 * 1024
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(file: File): VrmMetadata {
        require(file.isFile && file.length() >= 20L) { "文件过小或不存在，无法识别为 VRM 模型" }
        return file.inputStream().buffered().use { parse(it) }
    }

    fun parse(input: InputStream): VrmMetadata {
        val stream = if (input is BufferedInputStream) input else BufferedInputStream(input)
        val header = readExact(stream, 12)
            ?: throw IllegalArgumentException("文件头不完整，无法识别为 VRM 模型")
        val hb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val magic = hb.int
        val version = hb.int
        val totalLen = hb.int.toLong() and 0xFFFFFFFFL
        if (magic != GLTF_MAGIC || version != 2 || totalLen < 20L) {
            throw IllegalArgumentException("不是有效的 VRM/glTF 2.0 二进制文件")
        }

        val chunkHeader = readExact(stream, 8)
            ?: throw IllegalArgumentException("缺少 glTF JSON 数据块")
        val cb = ByteBuffer.wrap(chunkHeader).order(ByteOrder.LITTLE_ENDIAN)
        val chunkLen = cb.int
        val chunkType = cb.int
        if (chunkType != CHUNK_JSON || chunkLen <= 2 || chunkLen > MAX_JSON_CHUNK_BYTES) {
            throw IllegalArgumentException("VRM JSON 头部块格式无效")
        }

        val jsonBytes = readExact(stream, chunkLen)
            ?: throw IllegalArgumentException("VRM JSON 数据块截断")
        return parseGltfJson(String(jsonBytes, Charsets.UTF_8))
    }

    internal fun parseGltfJson(rawJson: String): VrmMetadata {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: throw IllegalArgumentException("VRM JSON 解析失败")
        val extensions = root["extensions"] as? JsonObject
            ?: throw IllegalArgumentException("所选文件缺少 VRM 扩展信息，请确认是 .vrm 格式角色模型")

        val vrm1 = extensions["VRMC_vrm"] as? JsonObject
        if (vrm1 != null) {
            val meta = vrm1["meta"] as? JsonObject
            val name = meta?.get("name")?.jsonPrimitive?.stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            val authors = runCatching {
                meta?.get("authors")?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.stringOrNull()?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    ?.joinToString(" / ")
                    ?.takeIf { it.isNotEmpty() }
            }.getOrNull()
            return VrmMetadata(specVersion = "1.0", title = name, author = authors)
        }

        val vrm0 = extensions["VRM"] as? JsonObject
        if (vrm0 != null) {
            val meta = vrm0["meta"] as? JsonObject
            val title = meta?.get("title")?.jsonPrimitive?.stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            val author = meta?.get("author")?.jsonPrimitive?.stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            return VrmMetadata(specVersion = "0.x", title = title, author = author)
        }

        throw IllegalArgumentException("所选 GLB 文件未包含 VRM 或 VRMC_vrm 元数据")
    }

    private fun readExact(stream: InputStream, size: Int): ByteArray? {
        val buf = ByteArray(size)
        var offset = 0
        while (offset < size) {
            val read = stream.read(buf, offset, size - offset)
            if (read < 0) return null
            offset += read
        }
        return buf
    }
}

private fun JsonPrimitive.stringOrNull(): String? = if (isString) content else null
