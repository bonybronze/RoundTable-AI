package com.core.table

import com.core.ai.model.TokenUsage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 可序列化的桌游单步/累计 token 用量载体（供各类需要快照持久化的桌游模块复用）。
 */
@Serializable
data class TableTokenUsage(
    val input: Int = 0,
    val output: Int = 0,
    val estimated: Boolean = false,
) {
    val total: Int get() = input + output

    operator fun plus(other: TableTokenUsage): TableTokenUsage = TableTokenUsage(
        input = input + other.input,
        output = output + other.output,
        estimated = estimated || other.estimated,
    )

    companion object {
        fun from(usage: TokenUsage): TableTokenUsage =
            TableTokenUsage(input = usage.input, output = usage.output, estimated = usage.estimated)
    }
}

/**
 * 通用桌游消息可见性模型：支撑公开发言、阵营频道、私聊（限定参与者集合）与单人私信。
 */
@Serializable
sealed interface TableVisibility {

    val isPublic: Boolean get() = this is Public

    fun visibleTo(seat: Int): Boolean

    @Serializable
    @SerialName("public")
    data object Public : TableVisibility {
        override fun visibleTo(seat: Int): Boolean = true
    }

    @Serializable
    @SerialName("participants")
    data class Participants(val seats: Set<Int>) : TableVisibility {
        override fun visibleTo(seat: Int): Boolean = seat in seats
    }

    @Serializable
    @SerialName("private")
    data class Private(val seat: Int) : TableVisibility {
        override fun visibleTo(seat: Int): Boolean = this.seat == seat
    }
}
