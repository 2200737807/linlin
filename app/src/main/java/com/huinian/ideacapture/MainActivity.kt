package com.huinian.ideacapture

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.huinian.ideacapture.data.Idea
import com.huinian.ideacapture.data.IdeaStore
import com.huinian.ideacapture.data.MarkdownParser
import com.huinian.ideacapture.data.TodoItem
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var store: IdeaStore
    private lateinit var adapter: IdeaAdapter
    private lateinit var calendarAdapter: IdeaAdapter
    private lateinit var todoAdapter: TodoAdapter
    private lateinit var remindAdapter: TodoAdapter

    private lateinit var editContent: EditText
    private lateinit var editSearch: EditText
    private lateinit var tvToday: TextView
    private lateinit var tvDraftStatus: TextView
    private lateinit var tvCalendarMonth: TextView
    private lateinit var tvCalendarDay: TextView
    private lateinit var calendarGrid: LinearLayout
    private lateinit var tagCloud: LinearLayout
    private lateinit var tvWanderContent: TextView
    private lateinit var tvStatus: TextView
    private lateinit var btnEditorRemind: TextView
    private lateinit var btnClearRemind: TextView
    private lateinit var btnSave: TextView
    private lateinit var tvStatCount: TextView
    private lateinit var tvStatSub: TextView
    private lateinit var statBars: LinearLayout
    private lateinit var statProgress: View
    private lateinit var tvStatPercent: TextView
    private lateinit var calendarStrip: LinearLayout
    private lateinit var tvTagCount: TextView
    private lateinit var tvTodoHeaderCount: TextView
    private lateinit var tvRemindHeaderCount: TextView

    private lateinit var pageTimeline: View
    private lateinit var pageCalendar: View
    private lateinit var pageOrganize: View

    private var allIdeas: List<Idea> = emptyList()
    private var currentTab = "timeline"
    private var currentFilter = "all"
    private var activeTag: String? = null
    private var editingId: String? = null
    private var draftRemindAt: Long = 0L

    private var calYear = Calendar.getInstance().get(Calendar.YEAR)
    private var calMonth = Calendar.getInstance().get(Calendar.MONTH)
    private var selectedDayMillis: Long = 0L

    private var archivedPool: List<Idea> = emptyList()
    private var archivedIndex = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        store = IdeaStore(this)
        bindViews()
        setupAdapters()
        setupEditor()
        setupNavigation()
        setupFilters()
        setupSearch()
        setupCalendarControls()
        setupOrganizeControls()

        tvToday.text = SimpleDateFormat("M月d日", Locale.getDefault()).format(Date())
        selectedDayMillis = startOfDay(System.currentTimeMillis())

        restoreDraft()
        refresh()
        showPage("timeline")
        requestNotificationPermission()
        handleNotificationOpen(intent)
    }

    private fun bindViews() {
        editContent = findViewById(R.id.editContent)
        editSearch = findViewById(R.id.editSearch)
        tvToday = findViewById(R.id.tvToday)
        tvDraftStatus = findViewById(R.id.tvDraftStatus)
        tvCalendarMonth = findViewById(R.id.tvCalendarMonth)
        tvCalendarDay = findViewById(R.id.tvCalendarDay)
        calendarGrid = findViewById(R.id.calendarGrid)
        tagCloud = findViewById(R.id.tagCloud)
        tvWanderContent = findViewById(R.id.tvWanderContent)
        tvStatus = findViewById(R.id.tvStatus)
        btnEditorRemind = findViewById(R.id.btnEditorRemind)
        btnClearRemind = findViewById(R.id.btnClearRemind)
        btnSave = findViewById(R.id.btnSave)
        tvStatCount = findViewById(R.id.tvStatCount)
        tvStatSub = findViewById(R.id.tvStatSub)
        statBars = findViewById(R.id.statBars)
        statProgress = findViewById(R.id.statProgress)
        tvStatPercent = findViewById(R.id.tvStatPercent)
        calendarStrip = findViewById(R.id.calendarStrip)
        tvTagCount = findViewById(R.id.tvTagCount)
        tvTodoHeaderCount = findViewById(R.id.tvTodoHeaderCount)
        tvRemindHeaderCount = findViewById(R.id.tvRemindHeaderCount)
        pageTimeline = findViewById(R.id.pageTimeline)
        pageCalendar = findViewById(R.id.pageCalendar)
        pageOrganize = findViewById(R.id.pageOrganize)
    }

    private fun setupAdapters() {
        adapter = IdeaAdapter(
            onEdit = { loadIdeaIntoEditor(it) },
            onPin = { togglePin(it) },
            onArchive = { archiveIdea(it) },
            onDelete = { confirmDelete(it) },
            onRemind = { loadIdeaIntoEditor(it) },
            store = store,
        )
        calendarAdapter = IdeaAdapter(
            onEdit = { loadIdeaIntoEditor(it) },
            onPin = { togglePin(it) },
            onArchive = { archiveIdea(it) },
            onDelete = { confirmDelete(it) },
            onRemind = { loadIdeaIntoEditor(it) },
            store = store,
        )
        findViewById<RecyclerView>(R.id.rvTimeline).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            this.adapter = this@MainActivity.adapter
        }
        findViewById<RecyclerView>(R.id.rvCalendar).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            this.adapter = this@MainActivity.calendarAdapter
        }

        todoAdapter = TodoAdapter(
            onToggle = { toggleTodo(it) },
            onRemind = { setTodoReminder(it) },
            onOpen = { openTodoSource(it) },
        )
        remindAdapter = TodoAdapter(
            onToggle = { toggleTodo(it) },
            onRemind = { setTodoReminder(it) },
            onOpen = { openTodoSource(it) },
        )
        findViewById<RecyclerView>(R.id.rvTodos).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            this.adapter = this@MainActivity.todoAdapter
        }
        findViewById<RecyclerView>(R.id.rvReminders).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            this.adapter = this@MainActivity.remindAdapter
        }
    }

    // ---------- 草稿自动保存与恢复 ----------
    private fun prefs() = getSharedPreferences("lzz_draft", MODE_PRIVATE)

    private fun saveDraft() {
        prefs().edit()
            .putString("content", editContent.text.toString())
            .putString("editingId", editingId)
            .putLong("remindAt", draftRemindAt)
            .apply()
    }

    private fun restoreDraft() {
        val text = prefs().getString("content", "").orEmpty()
        if (text.isNotEmpty()) {
            editContent.setText(text)
            editContent.setSelection(text.length)
            editingId = prefs().getString("editingId", null)
            draftRemindAt = prefs().getLong("remindAt", 0L)
            updateRemindUI()
            tvDraftStatus.text = "已恢复未写完的草稿"
            tvDraftStatus.visibility = View.VISIBLE
        }
    }

    private fun clearDraft() {
        prefs().edit().clear().apply()
        tvDraftStatus.visibility = View.GONE
    }

    private fun setupEditor() {
        editContent.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = saveDraft()
        })
        btnSave.setOnClickListener { save(it) }
        pressFeedback(btnSave)
        findViewById<TextView>(R.id.btnQuickTag).setOnClickListener {
            insertAtCursor("#")
            bounce(it)
        }
        btnEditorRemind.setOnClickListener { showRemindPicker { setDraftRemind(it) } }
        btnClearRemind.setOnClickListener {
            draftRemindAt = 0L
            updateRemindUI()
            saveDraft()
        }
        findViewById<View>(R.id.btnTopBell).setOnClickListener {
            currentFilter = "remind"
            activeTag = null
            updateFilterStyles()
            applyFilter()
            showStatus("已筛选有提醒的灵感")
            bounce(it)
        }
        findViewById<View>(R.id.btnTopSearch).setOnClickListener {
            editSearch.requestFocus()
            bounce(it)
        }
        pressFeedback(btnEditorRemind)
        updateRemindUI()
    }

    /** 统计卡：今日数量 + 近 7 日迷你柱 + 珊瑚粉进度条 */
    private fun renderStats() {
        val now = System.currentTimeMillis()
        val todayCount = allIdeas.count { isSameDay(it.createdAt, now) }
        val todoCount = store.getAllTodos().count { !it.done }
        val remindCount = allIdeas.count { it.remindAt > now } +
            store.getAllTodos().count { it.remindAt > now && !it.done }
        tvStatCount.text = todayCount.toString()
        tvStatSub.text = "共 ${allIdeas.size} 条 · $todoCount 项待办 · $remindCount 个提醒"

        statBars.removeAllViews()
        val days = (6 downTo 0).map { offset ->
            val ts = now - offset * 86400000L
            allIdeas.count { isSameDay(it.createdAt, ts) }
        }
        val max = maxOf(1, days.maxOrNull() ?: 1)
        val barWidth = dp(8)
        val maxBarHeight = dp(46)
        days.forEachIndexed { idx, count ->
            val h = if (count == 0) dp(4) else (dp(8) + (maxBarHeight - dp(8)) * count / max).toInt()
            val color = when (idx) {
                6 -> R.drawable.bg_progress_coral
                5 -> R.drawable.bg_progress_amber
                else -> R.drawable.bg_progress_mint
            }
            statBars.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(barWidth, h).apply {
                    if (idx > 0) leftMargin = dp(5)
                }
                background = ContextCompat.getDrawable(this@MainActivity, color)
            })
        }

        val goal = maxOf(3, todayCount)
        val percent = (todayCount * 100) / goal
        val lp = statProgress.layoutParams
        lp.width = (dp(240) * percent / 100).coerceAtLeast(dp(4))
        statProgress.layoutParams = lp
        tvStatPercent.text = "今天已捕捉 $todayCount 条 · 进度 $percent%"
    }

    private fun insertAtCursor(text: String) {
        val pos = editContent.selectionStart
        editContent.text.insert(pos, text)
        editContent.setSelection(pos + text.length)
        editContent.requestFocus()
    }

    private fun updateRemindUI() {
        if (draftRemindAt == 0L) {
            btnEditorRemind.text = "设提醒"
            btnClearRemind.visibility = View.GONE
        } else {
            btnEditorRemind.text = remindLabel(draftRemindAt)
            btnClearRemind.visibility = View.VISIBLE
        }
    }

    private fun setDraftRemind(ts: Long) {
        draftRemindAt = ts
        updateRemindUI()
        saveDraft()
        bounce(btnEditorRemind)
    }

    private fun showRemindPicker(onPicked: (Long) -> Unit) {
        val items = arrayOf("1 小时后", "今晚 21:00", "明天 09:00", "自定义时间…")
        AlertDialog.Builder(this)
            .setTitle("设置提醒")
            .setItems(items) { _, which ->
                val cal = Calendar.getInstance()
                when (which) {
                    0 -> { cal.add(Calendar.HOUR_OF_DAY, 1); onPicked(cal.timeInMillis) }
                    1 -> {
                        cal.set(Calendar.HOUR_OF_DAY, 21)
                        cal.set(Calendar.MINUTE, 0)
                        cal.set(Calendar.SECOND, 0)
                        if (cal.timeInMillis <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1)
                        onPicked(cal.timeInMillis)
                    }
                    2 -> {
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                        cal.set(Calendar.HOUR_OF_DAY, 9)
                        cal.set(Calendar.MINUTE, 0)
                        cal.set(Calendar.SECOND, 0)
                        onPicked(cal.timeInMillis)
                    }
                    3 -> showCustomDateTime(onPicked)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showCustomDateTime(onPicked: (Long) -> Unit) {
        val now = Calendar.getInstance()
        DatePickerDialog(
            this,
            { _, year, month, day ->
                TimePickerDialog(
                    this,
                    { _, hour, minute ->
                        val cal = Calendar.getInstance().apply {
                            set(year, month, day, hour, minute, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        if (cal.timeInMillis <= System.currentTimeMillis()) {
                            Toast.makeText(this@MainActivity, "请选未来的时间", Toast.LENGTH_SHORT).show()
                        } else {
                            onPicked(cal.timeInMillis)
                        }
                    },
                    now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), true
                ).show()
            },
            now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun save(button: View) {
        val content = editContent.text.toString().trim()
        if (content.isEmpty()) {
            showStatus("先写点什么吧")
            return
        }
        val now = System.currentTimeMillis()
        val derivedTags = MarkdownParser.parseTags(content)
        val oldManualTags = if (editingId != null) {
            allIdeas.firstOrNull { it.id == editingId }?.tags?.filter { it !in derivedTags } ?: emptyList()
        } else emptyList()
        val mergedTags = (oldManualTags + derivedTags).distinct()
        val props = MarkdownParser.deriveProperties(content)
        val snippet = MarkdownParser.snippet(content)
        val remind = draftRemindAt

        if (editingId != null) {
            val old = allIdeas.firstOrNull { it.id == editingId }
            if (old != null) {
                val updated = old.copy(
                    content = content,
                    tags = mergedTags,
                    remindAt = remind,
                    properties = props,
                    snippet = snippet,
                    updatedAt = now,
                    clientUpdatedAt = now,
                    version = old.version + 1,
                    dirty = true,
                    outboxState = 1,
                )
                store.update(updated)
                syncIdeaReminder(updated)
            }
        } else {
            val created = Idea.create(content, mergedTags, "text", remindAt = remind).copy(
                properties = props,
                snippet = snippet,
            )
            store.insert(created)
            syncIdeaReminder(created)
        }

        bounce(button)
        resetEditor()
        clearDraft()
        refresh()
        // 保存后留在时间轴流里，编辑器保持就绪
        showPage("timeline")
        editContent.post { editContent.requestFocus() }
        showStatus(if (remind > 0L) "已记下，提醒已设好" else "已记下")
    }

    private fun resetEditor() {
        editingId = null
        editContent.text.clear()
        draftRemindAt = 0L
        updateRemindUI()
        btnSave.text = "记下"
    }

    private fun loadIdeaIntoEditor(idea: Idea) {
        editingId = idea.id
        editContent.setText(idea.content)
        editContent.setSelection(editContent.text.length)
        draftRemindAt = idea.remindAt
        updateRemindUI()
        btnSave.text = "更新"
        showPage("timeline")
        editContent.requestFocus()
        saveDraft()
    }

    private fun syncIdeaReminder(idea: Idea) {
        if (idea.remindAt > System.currentTimeMillis()) {
            ReminderScheduler.schedule(this, idea)
        } else {
            ReminderScheduler.cancel(this, idea.id)
        }
    }

    // ---------- 卡片操作 ----------
    private fun togglePin(idea: Idea) {
        store.update(idea.copy(
            pinned = !idea.pinned,
            updatedAt = System.currentTimeMillis(),
            clientUpdatedAt = System.currentTimeMillis(),
            version = idea.version + 1,
            dirty = true,
            outboxState = 1,
        ))
        refresh()
    }

    private fun archiveIdea(idea: Idea) {
        ReminderScheduler.cancel(this, idea.id)
        store.getTodos(idea.id).forEach { ReminderScheduler.cancelTodo(this, idea.id, it.lineIndex) }
        store.archive(idea.id, System.currentTimeMillis(), idea.version + 1)
        if (editingId == idea.id) resetEditor()
        refresh()
        showStatus("已归档，去整理页唤醒")
    }

    private fun confirmDelete(idea: Idea) {
        AlertDialog.Builder(this)
            .setTitle("删除灵感")
            .setMessage("确定删除这条灵感吗？")
            .setPositiveButton("删除") { _, _ ->
                ReminderScheduler.cancel(this, idea.id)
                store.getTodos(idea.id).forEach { ReminderScheduler.cancelTodo(this, idea.id, it.lineIndex) }
                store.softDelete(idea.id, System.currentTimeMillis(), idea.version + 1)
                if (editingId == idea.id) resetEditor()
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------- 待办条目操作 ----------
    private fun toggleTodo(todo: TodoItem) {
        if (todo.lineIndex < 0) return
        val idea = store.getById(todo.memoId) ?: return
        val newContent = MarkdownParser.toggleTodoLine(idea.content, todo.lineIndex)
        if (newContent == idea.content) return
        val now = System.currentTimeMillis()
        val derived = MarkdownParser.parseTags(newContent)
        val updated = idea.copy(
            content = newContent,
            tags = (idea.tags.filter { it !in derived } + derived).distinct(),
            properties = MarkdownParser.deriveProperties(newContent),
            snippet = MarkdownParser.snippet(newContent),
            updatedAt = now,
            clientUpdatedAt = now,
            version = idea.version + 1,
            dirty = true,
            outboxState = 1,
        )
        store.update(updated)
        if (!todo.done) {
            store.updateTodoRemindAt(todo.memoId, todo.lineIndex, 0L)
            ReminderScheduler.cancelTodo(this, todo.memoId, todo.lineIndex)
        }
        refresh()
    }

    private fun setTodoReminder(todo: TodoItem) {
        if (todo.lineIndex < 0) {
            val idea = store.getById(todo.memoId) ?: return
            loadIdeaIntoEditor(idea)
            return
        }
        showRemindPicker { ts ->
            store.updateTodoRemindAt(todo.memoId, todo.lineIndex, ts)
            if (ts > System.currentTimeMillis()) {
                ReminderScheduler.scheduleTodo(this, todo.copy(remindAt = ts))
            } else {
                ReminderScheduler.cancelTodo(this, todo.memoId, todo.lineIndex)
            }
            refresh()
            showStatus(if (ts > 0L) "待办提醒已设好" else "已清除待办提醒")
        }
    }

    private fun openTodoSource(todo: TodoItem) {
        val idea = store.getById(todo.memoId) ?: return
        loadIdeaIntoEditor(idea)
    }

    // ---------- 导航与筛选 ----------
    private fun showPage(tab: String) {
        currentTab = tab
        pageTimeline.visibility = if (tab == "timeline") View.VISIBLE else View.GONE
        pageCalendar.visibility = if (tab == "calendar") View.VISIBLE else View.GONE
        pageOrganize.visibility = if (tab == "organize") View.VISIBLE else View.GONE
        updateTabStyles()
        when (tab) {
            "calendar" -> { renderCalendar(); fadeIn(pageCalendar) }
            "organize" -> { renderOrganize(); fadeIn(pageOrganize) }
            else -> fadeIn(pageTimeline)
        }
    }

    /** 三个 tab 完全同构：激活项换薄荷胶囊 + 明黄圆图标，结构一致，杜绝对齐跑偏 */
    private fun updateTabStyles() {
        val main = ContextCompat.getColor(this, R.color.text_main)
        val gray = ContextCompat.getColor(this, R.color.text_sub)
        val tabs = listOf(
            Triple("timeline", R.id.tabTimeline, Pair(R.id.iconTimeline, R.id.labelTimeline)),
            Triple("calendar", R.id.tabCalendar, Pair(R.id.iconCalendar, R.id.labelCalendar)),
            Triple("organize", R.id.tabOrganize, Pair(R.id.iconOrganize, R.id.labelOrganize)),
        )
        tabs.forEach { (key, tabId, childIds) ->
            val active = key == currentTab
            findViewById<View>(tabId).background = ContextCompat.getDrawable(
                this, if (active) R.drawable.bg_tab_active else R.drawable.bg_tab_inactive
            )
            val icon = findViewById<TextView>(childIds.first)
            val label = findViewById<TextView>(childIds.second)
            icon.background = ContextCompat.getDrawable(
                this, if (active) R.drawable.bg_icon_circle_yellow else R.drawable.bg_icon_circle_gray
            )
            icon.setTextColor(if (active) main else gray)
            label.setTextColor(if (active) main else gray)
        }
    }

    private fun setupNavigation() {
        findViewById<View>(R.id.tabTimeline).setOnClickListener {
            showPage("timeline")
            bounce(it)
        }
        findViewById<View>(R.id.tabCalendar).setOnClickListener {
            showPage("calendar")
            bounce(it)
        }
        findViewById<View>(R.id.tabOrganize).setOnClickListener {
            showPage("organize")
            bounce(it)
        }
    }

    private fun setupFilters() {
        val ids = mapOf(
            "all" to R.id.filterAll,
            "today" to R.id.filterToday,
            "week" to R.id.filterWeek,
            "remind" to R.id.filterRemind,
        )
        ids.forEach { (key, id) ->
            findViewById<View>(id).setOnClickListener {
                currentFilter = key
                activeTag = null
                updateFilterStyles()
                applyFilter()
                bounce(it)
            }
        }
        updateFilterStyles()
    }

    private fun updateFilterStyles() {
        val ids = mapOf(
            "all" to R.id.filterAll,
            "today" to R.id.filterToday,
            "week" to R.id.filterWeek,
            "remind" to R.id.filterRemind,
        )
        val amberText = ContextCompat.getColor(this, R.color.amber_deep_text)
        val gray = ContextCompat.getColor(this, R.color.text_sub)
        ids.forEach { (key, id) ->
            val tv = findViewById<TextView>(id)
            val active = key == currentFilter
            tv.background = ContextCompat.getDrawable(
                this, if (active) R.drawable.bg_amber_chip else R.drawable.bg_chip_unselected
            )
            tv.setTextColor(if (active) amberText else gray)
        }
    }

    private fun setupSearch() {
        editSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = applyFilter()
        })
    }

    // ---------- 日历 ----------
    private fun setupCalendarControls() {
        findViewById<View>(R.id.btnPrevMonth).setOnClickListener {
            calMonth -= 1
            if (calMonth < 0) { calMonth = 11; calYear -= 1 }
            selectedDayMillis = startOfDay(Calendar.getInstance().apply { set(calYear, calMonth, 1) }.timeInMillis)
            renderCalendar()
            bounce(it)
        }
        findViewById<View>(R.id.btnNextMonth).setOnClickListener {
            calMonth += 1
            if (calMonth > 11) { calMonth = 0; calYear += 1 }
            selectedDayMillis = startOfDay(Calendar.getInstance().apply { set(calYear, calMonth, 1) }.timeInMillis)
            renderCalendar()
            bounce(it)
        }
    }

    /** 仿参考图的横向 7 日日期条，选中日为明黄胶囊 */
    private fun renderCalendarStrip() {
        calendarStrip.removeAllViews()
        val base = Calendar.getInstance().apply {
            set(calYear, calMonth, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val sel = Calendar.getInstance().apply { timeInMillis = selectedDayMillis }
        val selDay = sel.get(Calendar.DAY_OF_MONTH)
        val daysInMonth = base.getActualMaximum(Calendar.DAY_OF_MONTH)
        val start = (selDay - 3).coerceIn(1, maxOf(1, daysInMonth - 6))
        val amberText = ContextCompat.getColor(this, R.color.amber_deep_text)
        val gray = ContextCompat.getColor(this, R.color.text_sub)
        for (d in start until minOf(daysInMonth + 1, start + 7)) {
            val millis = Calendar.getInstance().apply {
                set(calYear, calMonth, d, 0, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val active = d == selDay
            val cell = TextView(this).apply {
                width = dp(40)
                height = dp(34)
                gravity = Gravity.CENTER
                text = d.toString()
                textSize = 12f
                setTextColor(if (active) amberText else gray)
                background = ContextCompat.getDrawable(
                    this@MainActivity,
                    if (active) R.drawable.bg_amber_chip else R.drawable.bg_chip_unselected
                )
                setOnClickListener {
                    selectedDayMillis = millis
                    renderCalendar()
                    bounce(this, 0.8f)
                }
            }
            calendarStrip.addView(cell, LinearLayout.LayoutParams(dp(40), dp(34)).apply {
                if (d > start) leftMargin = dp(6)
            })
        }
    }

    private fun renderCalendar() {
        tvCalendarMonth.text = "${calYear}年${calMonth + 1}月"
        renderCalendarStrip()
        calendarGrid.removeAllViews()
        val first = Calendar.getInstance().apply {
            set(calYear, calMonth, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val offset = (first.get(Calendar.DAY_OF_WEEK) + 5) % 7
        val daysInMonth = first.getActualMaximum(Calendar.DAY_OF_MONTH)
        val marked = allIdeas.map { startOfDay(it.createdAt) }.toSet()
        val selected = startOfDay(selectedDayMillis)
        val totalCells = ((offset + daysInMonth + 6) / 7) * 7
        val amberText = ContextCompat.getColor(this, R.color.amber_deep_text)
        val accent = ContextCompat.getColor(this, R.color.accent)
        val main = ContextCompat.getColor(this, R.color.text_main)
        val cellSize = dp(40)

        for (row in 0 until totalCells / 7) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, cellSize)
                weightSum = 7f
            }
            for (col in 0 until 7) {
                val idx = row * 7 + col
                val dayNum = idx - offset + 1
                val cell = TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, cellSize, 1f)
                    gravity = Gravity.CENTER
                    textSize = 12f
                }
                if (dayNum in 1..daysInMonth) {
                    val millis = Calendar.getInstance().apply {
                        set(calYear, calMonth, dayNum, 0, 0, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    cell.text = dayNum.toString()
                    when {
                        millis == selected -> {
                            cell.background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_calendar_selected)
                            cell.setTextColor(amberText)
                        }
                        millis in marked -> {
                            cell.background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_calendar_marked)
                            cell.setTextColor(accent)
                        }
                        else -> cell.setTextColor(main)
                    }
                    cell.setOnClickListener {
                        selectedDayMillis = millis
                        renderCalendar()
                        bounce(cell, 0.8f)
                    }
                }
                rowLayout.addView(cell)
            }
            calendarGrid.addView(rowLayout)
        }
        renderCalendarDay()
    }

    private fun renderCalendarDay() {
        val items = allIdeas.filter { isSameDay(it.createdAt, selectedDayMillis) }
        val dateText = SimpleDateFormat("M月d日", Locale.getDefault()).format(Date(selectedDayMillis))
        tvCalendarDay.text = "$dateText · ${items.size} 条"
        calendarAdapter.submit(items)
    }

    // ---------- 整理 ----------
    private fun setupOrganizeControls() {
        findViewById<View>(R.id.btnPrevWander).setOnClickListener {
            if (archivedPool.isNotEmpty()) {
                archivedIndex = (archivedIndex - 1 + archivedPool.size) % archivedPool.size
                renderArchived()
                bounce(it)
            }
        }
        findViewById<View>(R.id.btnNextWander).setOnClickListener {
            if (archivedPool.isNotEmpty()) {
                archivedIndex = (archivedIndex + 1) % archivedPool.size
                renderArchived()
                bounce(it)
            }
        }
        findViewById<View>(R.id.btnUnarchive).setOnClickListener {
            if (archivedPool.isEmpty()) {
                showStatus("没有可唤醒的灵感")
                return@setOnClickListener
            }
            val idea = archivedPool[archivedIndex]
            store.unarchive(idea.id, System.currentTimeMillis(), idea.version + 1)
            archivedPool = archivedPool.filter { it.id != idea.id }
            archivedIndex = 0
            refresh()
            renderArchived()
            showStatus("已放回时间轴")
            bounce(it)
        }
    }

    private fun renderOrganize() {
        renderTagCloud()
        val todos = store.getAllTodos()
        val undone = todos.filter { !it.done }
        todoAdapter.submit(undone)
        tvTodoHeaderCount.text = "${undone.size} 项"
        val now = System.currentTimeMillis()
        val ideaReminders = allIdeas.filter { it.remindAt > now }.map {
            TodoItem(
                memoId = it.id,
                lineIndex = -1,
                text = it.snippet.ifEmpty { it.content.take(60) },
                remindAt = it.remindAt,
            )
        }
        val todoReminders = todos.filter { it.remindAt > now && !it.done }
        val upcoming = (ideaReminders + todoReminders).sortedBy { it.remindAt }
        remindAdapter.submit(upcoming)
        tvRemindHeaderCount.text = "${upcoming.size} 项"
        archivedPool = store.getArchived()
        if (archivedIndex >= archivedPool.size) archivedIndex = 0
        renderArchived()
    }

    private fun renderTagCloud() {
        tagCloud.removeAllViews()
        val counts = LinkedHashMap<String, Int>()
        allIdeas.forEach { idea ->
            val tags = (idea.tags + MarkdownParser.parseTags(idea.content)).distinct()
            tags.forEach { counts[it] = (counts[it] ?: 0) + 1 }
        }
        val sorted = counts.entries.sortedByDescending { it.value }.take(16)
        tvTagCount.text = "${sorted.size} 个"
        if (sorted.isEmpty()) {
            tagCloud.addView(TextView(this).apply {
                text = "在正文里写 #标签 即可自动归类"
                textSize = 11f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_hint))
            })
            return
        }
        sorted.forEach { (tag, count) ->
            val selected = activeTag == tag
            val chip = TextView(this).apply {
                text = "#$tag  $count"
                textSize = 11f
                setTextColor(ContextCompat.getColor(
                    this@MainActivity,
                    if (selected) R.color.amber_deep_text else R.color.sky_deep,
                ))
                background = ContextCompat.getDrawable(
                    this@MainActivity,
                    if (selected) R.drawable.bg_amber_chip else R.drawable.bg_sky_chip,
                )
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    activeTag = if (activeTag == tag) null else tag
                    currentFilter = "all"
                    updateFilterStyles()
                    renderTagCloud()
                    applyFilter()
                    showPage("timeline")
                    bounce(this)
                }
            }
            tagCloud.addView(chip)
        }
    }

    private fun renderArchived() {
        if (archivedPool.isEmpty()) {
            tvWanderContent.text = "还没有沉睡的灵感，归档后可以在这里唤醒"
            return
        }
        val idea = archivedPool[archivedIndex]
        val days = ((System.currentTimeMillis() - idea.createdAt) / 86400000L).toInt()
        tvWanderContent.text = "${idea.snippet.ifEmpty { idea.content.take(80) }}\n\n$days 天前"
    }

    private fun refresh() {
        allIdeas = store.getAllActive()
        renderStats()
        applyFilter()
        if (currentTab == "calendar") renderCalendar()
        if (currentTab == "organize") renderOrganize()
    }

    private fun applyFilter() {
        val keyword = editSearch.text.toString().trim().lowercase(Locale.getDefault())
        val now = System.currentTimeMillis()
        val result = allIdeas.filter { idea ->
            val tags = (idea.tags + MarkdownParser.parseTags(idea.content)).distinct()
            val matchTag = activeTag == null || tags.any {
                it.equals(activeTag, ignoreCase = true) || it.startsWith("$activeTag/", ignoreCase = true)
            }
            val matchKeyword = keyword.isEmpty() ||
                idea.content.lowercase(Locale.getDefault()).contains(keyword) ||
                tags.any { it.lowercase(Locale.getDefault()).contains(keyword) }
            val matchFilter = when (currentFilter) {
                "today" -> isSameDay(idea.createdAt, now)
                "week" -> now - idea.createdAt <= 7L * 86400000L
                "remind" -> idea.remindAt > 0L || store.getTodos(idea.id).any { it.remindAt > 0L }
                else -> true
            }
            matchTag && matchKeyword && matchFilter
        }.sortedWith(compareByDescending<Idea> { it.pinned }.thenByDescending { it.createdAt })
        adapter.submit(result)
    }

    // ---------- 通知点击直达 ----------
    private fun handleNotificationOpen(intent: Intent?) {
        val openId = intent?.getStringExtra(ReminderScheduler.EXTRA_OPEN_ID) ?: return
        val idea = store.getById(openId) ?: return
        loadIdeaIntoEditor(idea)
        val line = intent?.getIntExtra(ReminderScheduler.EXTRA_TODO_LINE, -1) ?: -1
        if (line >= 0) {
            val todo = store.getTodos(openId).firstOrNull { it.lineIndex == line }
            if (todo != null) showStatus("待办：${todo.text.take(30)}")
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2001)
        }
    }

    // ---------- 动效 ----------
    private fun bounce(view: View, scale: Float = 0.86f, damping: Float = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY, stiffness: Float = 420f) {
        view.scaleX = scale
        view.scaleY = scale
        SpringAnimation(view, DynamicAnimation.SCALE_X, 1f).apply {
            spring = SpringForce(1f).setDampingRatio(damping).setStiffness(stiffness)
        }.start()
        SpringAnimation(view, DynamicAnimation.SCALE_Y, 1f).apply {
            spring = SpringForce(1f).setDampingRatio(damping).setStiffness(stiffness)
        }.start()
    }

    private fun pressFeedback(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    SpringAnimation(v, DynamicAnimation.SCALE_X, 0.94f).apply {
                        spring = SpringForce(0.94f).setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY).setStiffness(600f)
                    }.start()
                    SpringAnimation(v, DynamicAnimation.SCALE_Y, 0.94f).apply {
                        spring = SpringForce(0.94f).setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY).setStiffness(600f)
                    }.start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> bounce(v, 0.94f)
            }
            false
        }
    }

    private fun fadeIn(view: View) {
        view.alpha = 0f
        view.translationY = 8f
        view.animate().alpha(1f).translationY(0f).setDuration(180)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    private fun showStatus(msg: String) {
        tvStatus.text = msg
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun isSameDay(a: Long, b: Long): Boolean {
        val ca = Calendar.getInstance().apply { timeInMillis = a }
        val cb = Calendar.getInstance().apply { timeInMillis = b }
        return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
            ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
    }

    private fun startOfDay(ts: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ts
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

/** 提醒时间文案：今天 / 明天 / M月d日 + HH:mm */
private fun remindLabel(ts: Long): String {
    val now = System.currentTimeMillis()
    val dayLabel = when {
        isSameDayStatic(ts, now) -> "今天"
        isSameDayStatic(ts, now + 86400000L) -> "明天"
        else -> SimpleDateFormat("M月d日", Locale.getDefault()).format(Date(ts))
    }
    return "$dayLabel ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))}"
}

private fun isSameDayStatic(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
        ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}

class IdeaAdapter(
    private val onEdit: (Idea) -> Unit,
    private val onPin: (Idea) -> Unit,
    private val onArchive: (Idea) -> Unit,
    private val onDelete: (Idea) -> Unit,
    private val onRemind: (Idea) -> Unit,
    private val store: IdeaStore,
) : RecyclerView.Adapter<IdeaAdapter.VH>() {

    private var items: List<Idea> = emptyList()
    fun submit(list: List<Idea>) { items = list; notifyDataSetChanged() }

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvTime: TextView = view.findViewById(R.id.tvTime)
        val tvDate: TextView = view.findViewById(R.id.tvDate)
        val tvTitle: TextView = view.findViewById(R.id.tvTitle)
        val tvContent: TextView = view.findViewById(R.id.tvContent)
        val tvTags: TextView = view.findViewById(R.id.tvTags)
        val tvPin: TextView = view.findViewById(R.id.tvPin)
        val tvTodoCount: TextView = view.findViewById(R.id.tvTodoCount)
        val tvRemind: TextView = view.findViewById(R.id.tvRemind)
        val btnPin: TextView = view.findViewById(R.id.btnPin)
        val btnEdit: TextView = view.findViewById(R.id.btnEdit)
        val btnArchive: TextView = view.findViewById(R.id.btnArchive)
        val btnDelete: TextView = view.findViewById(R.id.btnDelete)
        val card: View = view.findViewById(R.id.cardBody)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_idea, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val idea = items[position]
        val ctx = holder.itemView.context
        val accent = ContextCompat.getColor(ctx, R.color.sky_deep)
        holder.tvTime.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(idea.createdAt))
        holder.tvDate.text = SimpleDateFormat("M月d日", Locale.getDefault()).format(Date(idea.createdAt))

        val heading = MarkdownParser.firstHeading(idea.content)
        holder.tvTitle.text = heading
        holder.tvTitle.visibility = if (heading.isEmpty()) View.GONE else View.VISIBLE
        holder.tvContent.text = MarkdownParser.renderInline(idea.content, accent)

        val tags = (idea.tags + MarkdownParser.parseTags(idea.content)).distinct()
        holder.tvTags.text = if (tags.isEmpty()) "" else tags.joinToString("  ") { "#$it" }
        holder.tvTags.visibility = if (tags.isEmpty()) View.GONE else View.VISIBLE

        val todos = store.getTodos(idea.id).filter { !it.done }
        holder.tvTodoCount.visibility = if (todos.isEmpty()) View.GONE else View.VISIBLE
        holder.tvTodoCount.text = "${todos.size} 项待办"

        val todoRemind = store.getTodos(idea.id).filter { it.remindAt > 0L }.minOfOrNull { it.remindAt } ?: 0L
        val remindTs = maxOf(idea.remindAt, todoRemind)
        if (remindTs > 0L) {
            val expired = remindTs <= System.currentTimeMillis()
            holder.tvRemind.text = remindLabel(remindTs) + if (expired) " · 已过" else ""
            holder.tvRemind.visibility = View.VISIBLE
            holder.tvRemind.setOnClickListener { onRemind(idea) }
        } else {
            holder.tvRemind.visibility = View.GONE
        }

        holder.tvPin.visibility = if (idea.pinned) View.VISIBLE else View.GONE
        holder.btnPin.text = if (idea.pinned) "取消置顶" else "置顶"
        holder.btnPin.setOnClickListener { onPin(idea) }
        holder.btnEdit.setOnClickListener { onEdit(idea) }
        holder.btnArchive.setOnClickListener { onArchive(idea) }
        holder.btnDelete.setOnClickListener { onDelete(idea) }
        holder.card.setOnClickListener { onEdit(idea) }
    }

    override fun getItemCount() = items.size
}

class TodoAdapter(
    private val onToggle: (TodoItem) -> Unit,
    private val onRemind: (TodoItem) -> Unit,
    private val onOpen: (TodoItem) -> Unit,
) : RecyclerView.Adapter<TodoAdapter.VH>() {

    private var items: List<TodoItem> = emptyList()
    fun submit(list: List<TodoItem>) { items = list; notifyDataSetChanged() }

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val btnCheck: TextView = view.findViewById(R.id.btnCheck)
        val tvTodoText: TextView = view.findViewById(R.id.tvTodoText)
        val btnTodoRemind: TextView = view.findViewById(R.id.btnTodoRemind)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_todo, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val todo = items[position]
        val ctx = holder.itemView.context
        holder.btnCheck.background = ContextCompat.getDrawable(
            ctx, if (todo.done) R.drawable.bg_checkbox_done else R.drawable.bg_checkbox
        )
        holder.btnCheck.text = if (todo.done) "✓" else ""
        holder.btnCheck.visibility = if (todo.lineIndex >= 0) View.VISIBLE else View.GONE
        holder.tvTodoText.text = MarkdownParser.renderInline(
            todo.text, ContextCompat.getColor(ctx, R.color.accent)
        )
        holder.tvTodoText.paint.isStrikeThruText = todo.done
        holder.btnTodoRemind.text = if (todo.remindAt > 0L) remindLabel(todo.remindAt) else "设提醒"
        holder.btnCheck.setOnClickListener { onToggle(todo) }
        holder.tvTodoText.setOnClickListener { onOpen(todo) }
        holder.btnTodoRemind.setOnClickListener { onRemind(todo) }
    }

    override fun getItemCount() = items.size
}
