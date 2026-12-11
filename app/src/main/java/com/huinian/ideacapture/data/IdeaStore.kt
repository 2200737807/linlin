package com.huinian.ideacapture.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** SQLite 持久化，字段与 Web 版保持一致，为云端同步预留 */
class IdeaStore(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        const val DB_NAME = "idea_capture.db"
        const val DB_VERSION = 3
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
                remindAt INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }

    /**
     * 逐级迁移：只新增列，绝不重建表、不改动旧数据。
     * v1 -> v2：mood='amber'、archived=0
     * v2 -> v3：remindAt=0（无提醒）
     * 旧记录全部原样保留，升级后自动可读。
     */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE ideas ADD COLUMN mood TEXT NOT NULL DEFAULT 'amber'")
            db.execSQL("ALTER TABLE ideas ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE ideas ADD COLUMN remindAt INTEGER NOT NULL DEFAULT 0")
        }
    }

    fun insert(idea: Idea) {
        writableDatabase.insert("ideas", null, toValues(idea))
    }

    fun update(idea: Idea) {
        writableDatabase.update("ideas", toValues(idea), "id=?", arrayOf(idea.id))
    }

    /** 软删除：标记 deleted=1，数据保留供后续同步 */
    fun softDelete(id: String, updatedAt: Long, version: Int) {
        val cv = ContentValues().apply {
            put("deleted", 1)
            put("updatedAt", updatedAt)
            put("version", version)
            put("dirty", 1)
        }
        writableDatabase.update("ideas", cv, "id=?", arrayOf(id))
    }

    /** 归档：标记 archived=1，从时间轴移出但数据保留 */
    fun archive(id: String, updatedAt: Long, version: Int) {
        val cv = ContentValues().apply {
            put("archived", 1)
            put("updatedAt", updatedAt)
            put("version", version)
            put("dirty", 1)
        }
        writableDatabase.update("ideas", cv, "id=?", arrayOf(id))
    }

    /** 取消归档 */
    fun unarchive(id: String, updatedAt: Long, version: Int) {
        val cv = ContentValues().apply {
            put("archived", 0)
            put("updatedAt", updatedAt)
            put("version", version)
            put("dirty", 1)
        }
        writableDatabase.update("ideas", cv, "id=?", arrayOf(id))
    }

    /** 已归档列表（智能整理箱"唤醒沉睡灵感"用） */
    fun getArchived(): List<Idea> {
        val list = mutableListOf<Idea>()
        val cursor: Cursor = readableDatabase.query(
            "ideas", null, "deleted=0 AND archived=1", null, null, null, "createdAt DESC"
        )
        cursor.use {
            while (it.moveToNext()) list.add(fromCursor(it))
        }
        return list
    }

    fun getAllActive(): List<Idea> {
        val list = mutableListOf<Idea>()
        val cursor: Cursor = readableDatabase.query(
            "ideas", null, "deleted=0 AND archived=0", null, null, null, "createdAt DESC"
        )
        cursor.use {
            while (it.moveToNext()) list.add(fromCursor(it))
        }
        return list
    }

    /** 开机自启时恢复提醒：取所有未删除、未归档且提醒时间在未来的记录 */
    fun getPendingReminders(now: Long): List<Idea> {
        val list = mutableListOf<Idea>()
        val cursor: Cursor = readableDatabase.query(
            "ideas", null,
            "deleted=0 AND archived=0 AND remindAt>?",
            arrayOf(now.toString()), null, null, "remindAt ASC"
        )
        cursor.use {
            while (it.moveToNext()) list.add(fromCursor(it))
        }
        return list
    }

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
    )
}
