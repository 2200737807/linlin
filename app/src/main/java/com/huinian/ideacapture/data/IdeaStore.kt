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
        const val DB_VERSION = 1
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
                dirty INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 后续版本迁移在此处理，绝不破坏已有数据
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

    fun getAllActive(): List<Idea> {
        val list = mutableListOf<Idea>()
        val cursor: Cursor = readableDatabase.query(
            "ideas", null, "deleted=0", null, null, null, "createdAt DESC"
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
    )
}
