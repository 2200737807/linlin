package com.huinian.ideacapture.data

import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.util.Linkify
import org.json.JSONObject

/**
 * 轻量子集 Markdown 解析：原生实现，不引入解析库，保持单 dex 与 ≤2MB 包体。
 * 支持 #Tag / #标签/子标签、- [ ] 待办、首个 H1 标题、裸 URL、
 * **粗体** / *斜体* / `代码`、列表/引用/代码块、80 字摘要。
 */
object MarkdownParser {

    private val TAG_RE = Regex("(?<![\\w#])#([\\p{L}\\p{N}_\\-/]+)")
    private val TODO_RE = Regex("^\\s*[-*]\\s+\\[([ xX])\\]\\s*(.*)$")
    private val HEADING_RE = Regex("^#{1,6}\\s+(.+)$")
    private val URL_RE = Regex("https?://[^\\s]+")
    private val INLINE_RE = Regex("(\\*\\*[^*\\n]+\\*\\*|\\*[^*\\n]+\\*|`[^`\\n]+`)")

    /** 正文中的 #标签 自动派生；代码块与 "# 标题" 不计入；兼容 #标签/子标签 */
    fun parseTags(content: String): List<String> {
        val out = LinkedHashSet<String>()
        var inCode = false
        content.lines().forEach { line ->
            if (line.trim().startsWith("```")) {
                inCode = !inCode
                return@forEach
            }
            if (inCode) return@forEach
            if (line.trimStart().startsWith("# ")) return@forEach
            TAG_RE.findAll(line).forEach { m ->
                val tag = m.groupValues[1].trim('/')
                if (tag.isNotEmpty()) out.add(tag)
            }
        }
        return out.toList()
    }

    /** 提取所有 - [ ] / - [x] 待办，lineIndex 对应正文行号 */
    fun parseTodos(content: String): List<TodoItem> {
        val out = mutableListOf<TodoItem>()
        var inCode = false
        content.lines().forEachIndexed { idx, line ->
            if (line.trim().startsWith("```")) {
                inCode = !inCode
                return@forEachIndexed
            }
            if (inCode) return@forEachIndexed
            val m = TODO_RE.find(line) ?: return@forEachIndexed
            out.add(
                TodoItem(
                    lineIndex = idx,
                    text = m.groupValues[2].trim(),
                    done = m.groupValues[1].equals("x", ignoreCase = true),
                )
            )
        }
        return out
    }

    /** 首个 Markdown 标题作为卡片标题 */
    fun firstHeading(content: String): String {
        var inCode = false
        content.lines().forEach { line ->
            if (line.trim().startsWith("```")) {
                inCode = !inCode
                return@forEach
            }
            if (inCode) return@forEach
            val m = HEADING_RE.find(line.trimStart()) ?: return@forEach
            return m.groupValues[1].trim()
        }
        return ""
    }

    /** 去除标记后的前 80 字摘要 */
    fun snippet(content: String, maxLen: Int = 80): String {
        val plain = content.lines().joinToString(" ") { line ->
            var s = line
            s = s.replace(TODO_RE, "$2")
            s = s.replace(HEADING_RE, "$1")
            s = s.replace(INLINE_RE) { it.value.trim('*', '`') }
            s.trim()
        }.replace(Regex("\\s+"), " ").trim()
        return if (plain.length <= maxLen) plain else plain.take(maxLen) + "…"
    }

    /** 派生属性 JSON，对应 Memos 的 properties（Output only） */
    fun deriveProperties(content: String): String {
        val todos = parseTodos(content)
        return JSONObject().apply {
            put("has_link", URL_RE.containsMatchIn(content))
            put("has_task_list", todos.isNotEmpty())
            put("has_incomplete_tasks", todos.any { !it.done })
            put("has_code", content.contains("```"))
            put("title", firstHeading(content))
            put("has_inline_image", content.contains("![") && content.contains("]("))
            put("todo_count", todos.size)
            put("todo_done", todos.count { it.done })
        }.toString()
    }

    /** 勾选/取消勾选正文中的某一条待办，保持其余行不变 */
    fun toggleTodoLine(content: String, lineIndex: Int): String {
        val lines = content.lines().toMutableList()
        if (lineIndex < 0 || lineIndex >= lines.size) return content
        val line = lines[lineIndex]
        val m = TODO_RE.find(line) ?: return content
        val nextMark = if (m.groupValues[1].equals("x", ignoreCase = true)) " " else "x"
        val openIdx = line.indexOf('[', m.range.first)
        val closeIdx = if (openIdx >= 0) line.indexOf(']', openIdx + 1) else -1
        if (openIdx < 0 || closeIdx < 0) return content
        lines[lineIndex] = line.substring(0, openIdx + 1) + nextMark + line.substring(closeIdx)
        return lines.joinToString("\n")
    }

    /** 行内样式渲染，供时间轴卡片与待办列表使用 */
    fun renderInline(text: String, accent: Int): Spanned {
        val sp = SpannableString(text)
        INLINE_RE.findAll(text).forEach { m ->
            val v = m.value
            val span: Any = when {
                v.startsWith("**") -> StyleSpan(Typeface.BOLD)
                v.startsWith("*") -> StyleSpan(Typeface.ITALIC)
                else -> TypefaceSpan("monospace")
            }
            sp.setSpan(span, m.range.first, m.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (v.startsWith("`")) {
                sp.setSpan(
                    ForegroundColorSpan(accent),
                    m.range.first, m.range.last + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }
        Linkify.addLinks(sp, Linkify.WEB_URLS)
        return sp
    }
}
