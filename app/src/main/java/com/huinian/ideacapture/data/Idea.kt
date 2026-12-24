package com.huinian.ideacapture.data

/**
 * 灵感数据结构
 * 云同步预留：updatedAt / deleted(软删除) / version(乐观锁) / dirty(同步队列)
 * v2 新增 mood / archived；v3 新增 remindAt；v4 新增 properties / snippet /
 * clientUpdatedAt / parentId / outboxState，对齐 Memos 的 Memo 实体范式。
 * 所有新增列均带默认值，旧档升级后原样保留，绝不重建表。
 */
data class Idea(
    val id: String,
    val content: String,
    val tags: List<String>,
    val source: String,      // "text" 或 "clip"，语音已移除，旧档 "voice" 仍可读
    val pinned: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean,
    val version: Int,
    val dirty: Boolean,
    val mood: String = "amber",     // 数据库保留，UI 层已停用
    val archived: Boolean = false,
    val remindAt: Long = 0L,        // 条目级提醒；0 = 不提醒
    val properties: String = "{}",  // 派生属性 JSON（has_link / has_task_list / title 等）
    val snippet: String = "",       // 派生摘要
    val clientUpdatedAt: Long = 0L, // 同步冲突判定，对齐 Memos update_time
    val parentId: String = "",      // 预留条目关联
    val outboxState: Int = 0,       // 0=已同步 1=待发送 2=冲突，语义化 dirty
) {
    companion object {
        fun create(
            content: String,
            tags: List<String>,
            source: String,
            mood: String = "amber",
            remindAt: Long = 0L,
        ): Idea {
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
                mood = mood,
                archived = false,
                remindAt = remindAt,
                properties = MarkdownParser.deriveProperties(content),
                snippet = MarkdownParser.snippet(content),
                clientUpdatedAt = now,
                outboxState = 1,
            )
        }
    }
}
