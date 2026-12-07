package com.huinian.ideacapture.data

/**
 * 灵感数据结构
 * 字段为后续云端同步预留：updatedAt / deleted(软删除) / version(乐观锁) / dirty(同步队列)
 */
data class Idea(
    val id: String,
    val content: String,
    val tags: List<String>,
    val source: String,      // "text" 或 "voice"
    val pinned: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean,
    val version: Int,
    val dirty: Boolean,
) {
    companion object {
        fun create(content: String, tags: List<String>, source: String): Idea {
            val now = System.currentTimeMillis()
            return Idea(
                id = java.util.UUID.randomUUID().toString(),
                content = content.trim(),
                tags = tags,
                source = source,
                pinned = false,
                createdAt = now,
                updatedAt = now,
                deleted = false,
                version = 1,
                dirty = true,
            )
        }
    }
}
