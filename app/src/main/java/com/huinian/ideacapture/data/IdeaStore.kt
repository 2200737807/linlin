package com.huinian.ideacapture.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** SQLite 持久化；v4 对齐 Memos 派生属性与离线 outbox，所有旧列一字不动 */
class IdeaStore(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        const val DB_NAME = "idea_capture.db"
        const val DB_VERSION = 4
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE ideas (
                id TEXT PRIMARY KEY,
                content TEXT NOT NULL,
                tags TEXT NOT NULL,
                source TEXT NOT NULL,
                pinned INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                deleted INTEGER NOT NULL,
                version INTEGER NOT NULL,
                dirty INTEGER NOT NULL,
                mood TEXT NOT NULL DEFAULT 'amber',
                archived INTEGER NOT NULL DEFAULT 0,
                remindAt INTEGER NOT NULL DEFAULT 0,
                properties TEXT NOT NULL DEFAULT '{}',
                snippet TEXT NOT NULL DEFAULT '',
                clientUpdatedAt INTEGER NOT NULL DEFAULT 0,
                parentId TEXT NOT NULL DEFAULT '',
                outboxState INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        createTodoTable(db)
    }

    private fun createTodoTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS todo_items (
                memoId TEXT NOT NULL,
                lineIndex INTEGER NOT NULL,
                text TEXT NOT NULL,
                done INTEGER NOT NULL DEFAULT 0,
                remindAt INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (memoId, lineIndex)
            )
            """.trimIndent()
        )
    }

    /**
     * 逐级迁移：只增列、只建新辅助表，绝不重建表、不改写旧值。
     * v1 -> v2：mood='amber'、archived=0
     * v2 -> v3：remindAt=0
     * v3 -> v4：properties / snippet / clientUpdatedAt / parentId / outboxState + todo_items
     */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE ideas ADD COLUMN mood TEXT NOT NULL DEFAULT 'amber'")
            db.execSQL("ALTER TABLE ideas ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE ideas ADD COLUMN remindAt INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE ideas ADD COLUMN properties TEXT NOT NULL DEFAULT '{}'")
            db.execSQL("ALTER TABLE ideas ADD COLUMN snippet TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE ideas ADD COLUMN clientUpdatedAt INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE ideas ADD COLUMN parentId TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE ideas ADD COLUMN outboxState INTEGER NOT NULL DEFAULT 0")
            createTodoTable(db)
        }
    }

    fun insert(idea: Idea) {
        writableDatabase.insert("ideas", null, toValues(idea))
        replaceTodos(idea.id, MarkdownParser.parseTodos(idea.content))
    }

    fun update(idea: Idea) {
        writableDatabase.update("ideas", toValues(idea), "id=?", arrayOf(idea.id))
        replaceTodos(idea.id, MarkdownParser.parseTodos(idea.content))
    }

    /** 软删除：标记 deleted=1，数据保留供后续同步 */
    fun softDelete(id: String, updatedAt: Long, version: Int) {
        val cv = ContentValues().apply {
            put("deleted", 1)
            put("updatedAt", updatedAt)
            put("clientUpdatedAt", updatedAt)
            put("version", version)
            put("dirty", 1)
            put("outboxState", 1)
        }
        writableDatabase.update("ideas", cv, "id=?", arrayOf(id))
        deleteTodosForMemo(id)
    }

    /** 归档：标记 archived=1，从时间轴移出但数据保留 */
    fun archive(id: String, updatedAt: Long, version: Int) {
        val cv = ContentValues().apply {
            put("archived", 1)
            put("updatedAt", updatedAt)
            put("clientUpdatedAt", updatedAt)
            put("version", version)
            put("dirty", 1)
            put("outboxState", 1)
        }
        writableDatabase.update("ideas", cv, "id=?", arrayOf(id))
    }

    fun unarchive(id: String, updatedAt: Long, version: Int) {
        val cv = ContentValues().apply {
            put("archived", 0)
            put("updatedAt", updatedAt)
            put("clientUpdatedAt", updatedAt)
            put("version", version)
            put("dirty", 1)
            put("outboxState", 1)
        }
        writableDatabase.update("ideas", cv, "id=?", arrayOf(id))
    }

    fun getArchived(): List<Idea> = query("deleted=0 AND archived=1", null, "createdAt DESC")

    fun getAllActive(): List<Idea> = query("deleted=0 AND archived=0", null, "createdAt DESC")

    fun getById(id: String): Idea? = query("id=?", arrayOf(id), null).firstOrNull()

    /** 开机自启时恢复条目级提醒 */
    fun getPendingReminders(now: Long): List<Idea> = query(
        "deleted=0 AND archived=0 AND remindAt>?",
        arrayOf(now.toString()),
        "remindAt ASC",
    )

    private fun query(where: String, args: Array<String>?, order: String?): List<Idea> {
        val list = mutableListOf<Idea>()
        readableDatabase.query("ideas", null, where, args, null, null, order).use { c ->
            while (c.moveToNext()) list.add(fromCursor(c))
        }
        return list
    }

    // ---------- 待办条目与条目级提醒 ----------

    /** 用正文解析结果覆盖该灵感的待办条目；提醒时间按行号继承旧值 */
    fun replaceTodos(memoId: String, todos: List<TodoItem>) {
        val db = writableDatabase
        val oldReminders = getTodos(memoId).associateBy({ it.lineIndex }, { it.remindAt })
        db.beginTransaction()
        try {
            db.delete("todo_items", "memoId=?", arrayOf(memoId))
            todos.forEach { t ->
                val cv = ContentValues().apply {
                    put("memoId", memoId)
                    put("lineIndex", t.lineIndex)
                    put("text", t.text)
                    put("done", if (t.done) 1 else 0)
                    put("remindAt", if (t.remindAt > 0L) t.remindAt else (oldReminders[t.lineIndex] ?: 0L))
                }
                db.insert("todo_items", null, cv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getTodos(memoId: String): List<TodoItem> {
        val list = mutableListOf<TodoItem>()
        readableDatabase.query(
            "todo_items", null, "memoId=?", arrayOf(memoId), null, null, "lineIndex ASC"
        ).use { c ->
            while (c.moveToNext()) list.add(todoFromCursor(c, memoId))
        }
        return list
    }

    fun getAllTodos(): List<TodoItem> {
        val list = mutableListOf<TodoItem>()
        readableDatabase.query(
            "todo_items", null, "done=0", null, null, null, "remindAt DESC, rowid DESC"
        ).use { c ->
            while (c.moveToNext()) list.add(todoFromCursor(c, c.getString(c.getColumnIndexOrThrow("memoId"))))
        }
        return list
    }

    fun getPendingTodoReminders(now: Long): List<TodoItem> {
        val list = mutableListOf<TodoItem>()
        readableDatabase.query(
            "todo_items", null, "done=0 AND remindAt>?",
            arrayOf(now.toString()), null, null, "remindAt ASC"
        ).use { c ->
            while (c.moveToNext()) list.add(todoFromCursor(c, c.getString(c.getColumnIndexOrThrow("memoId"))))
        }
        return list
    }

    fun updateTodoRemindAt(memoId: String, lineIndex: Int, remindAt: Long, done: Boolean? = null) {
        val cv = ContentValues().apply {
            put("remindAt", remindAt)
            if (done != null) put("done", if (done) 1 else 0)
        }
        writableDatabase.update(
            "todo_items", cv, "memoId=? AND lineIndex=?",
            arrayOf(memoId, lineIndex.toString()),
        )
    }

    fun setTodoDone(memoId: String, lineIndex: Int, done: Boolean) {
        val cv = ContentValues().apply {
            put("done", if (done) 1 else 0)
            if (done) put("remindAt", 0L)
        }
        writableDatabase.update(
            "todo_items", cv, "memoId=? AND lineIndex=?",
            arrayOf(memoId, lineIndex.toString()),
        )
    }

    fun deleteTodosForMemo(memoId: String) {
        writableDatabase.delete("todo_items", "memoId=?", arrayOf(memoId))
    }

    private fun todoFromCursor(c: Cursor, memoId: String): TodoItem = TodoItem(
        memoId = memoId,
        lineIndex = c.getInt(c.getColumnIndexOrThrow("lineIndex")),
        text = c.getString(c.getColumnIndexOrThrow("text")),
        done = c.getInt(c.getColumnIndexOrThrow("done")) == 1,
        remindAt = c.getLong(c.getColumnIndexOrThrow("remindAt")),
    )

    private fun toValues(idea: Idea): ContentValues = ContentValues().apply {
        put("id", idea.id)
        put("content", idea.content)
        put("tags", idea.tags.joinToString("\u0001"))
        put("source", idea.source)
        put("pinned", if (idea.pinned) 1 else 0)
        put("createdAt", idea.createdAt)
        put("updatedAt", idea.updatedAt)
        put("deleted", if (idea.deleted) 1 else 0)
        put("version", idea.version)
        put("dirty", if (idea.dirty) 1 else 0)
        put("mood", idea.mood)
        put("archived", if (idea.archived) 1 else 0)
        put("remindAt", idea.remindAt)
        put("properties", idea.properties)
        put("snippet", idea.snippet)
        put("clientUpdatedAt", if (idea.clientUpdatedAt > 0L) idea.clientUpdatedAt else idea.updatedAt)
        put("parentId", idea.parentId)
        put("outboxState", idea.outboxState)
    }

    private fun fromCursor(c: Cursor): Idea = Idea(
        id = c.getString(c.getColumnIndexOrThrow("id")),
        content = c.getString(c.getColumnIndexOrThrow("content")),
        tags = c.getString(c.getColumnIndexOrThrow("tags")).split("\u0001").filter { it.isNotEmpty() },
        source = c.getString(c.getColumnIndexOrThrow("source")),
        pinned = c.getInt(c.getColumnIndexOrThrow("pinned")) == 1,
        createdAt = c.getLong(c.getColumnIndexOrThrow("createdAt")),
        updatedAt = c.getLong(c.getColumnIndexOrThrow("updatedAt")),
        deleted = c.getInt(c.getColumnIndexOrThrow("deleted")) == 1,
        version = c.getInt(c.getColumnIndexOrThrow("version")),
        dirty = c.getInt(c.getColumnIndexOrThrow("dirty")) == 1,
        mood = c.getColumnIndex("mood").let { idx -> if (idx >= 0) c.getString(idx) else "amber" },
        archived = c.getColumnIndex("archived").let { idx -> if (idx >= 0) c.getInt(idx) == 1 else false },
        remindAt = c.getColumnIndex("remindAt").let { idx -> if (idx >= 0) c.getLong(idx) else 0L },
        properties = c.getColumnIndex("properties").let { idx -> if (idx >= 0) c.getString(idx) else "{}" },
        snippet = c.getColumnIndex("snippet").let { idx -> if (idx >= 0) c.getString(idx) else "" },
        clientUpdatedAt = c.getColumnIndex("clientUpdatedAt").let { idx -> if (idx >= 0) c.getLong(idx) else 0L },
        parentId = c.getColumnIndex("parentId").let { idx -> if (idx >= 0) c.getString(idx) else "" },
        outboxState = c.getColumnIndex("outboxState").let { idx -> if (idx >= 0) c.getInt(idx) else 0 },
    )
}
