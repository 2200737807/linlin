package com.huinian.ideacapture

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.huinian.ideacapture.data.Idea
import com.huinian.ideacapture.data.IdeaStore
import java.util.Calendar
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var store: IdeaStore
    private lateinit var adapter: IdeaAdapter
    private lateinit var editContent: EditText
    private lateinit var editTag: EditText
    private lateinit var editSearch: EditText
    private lateinit var btnVoice: Button
    private lateinit var tvStatus: TextView
    private lateinit var tvCount: TextView
    private lateinit var rv: RecyclerView

    private lateinit var pageHome: View
    private lateinit var pageCreate: View
    private lateinit var pageMine: View

    private var allIdeas: List<Idea> = emptyList()
    private var draftTags: MutableList<String> = mutableListOf()
    private var editingId: String? = null
    private var lastSource = "text"
    private var selectedCategory: String? = null
    private var currentTab = "home"

    companion object {
        private const val REQ_RECORD_AUDIO = 1001
        private const val REQ_SPEECH = 1002
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        store = IdeaStore(this)
        editContent = findViewById(R.id.editContent)
        editTag = findViewById(R.id.editTag)
        editSearch = findViewById(R.id.editSearch)
        btnVoice = findViewById(R.id.btnVoice)
        tvStatus = findViewById(R.id.tvStatus)
        tvCount = findViewById(R.id.tvCount)
        rv = findViewById(R.id.rv)

        pageHome = findViewById(R.id.pageHome)
        pageCreate = findViewById(R.id.pageCreate)
        pageMine = findViewById(R.id.pageMine)

        adapter = IdeaAdapter(
            onPin = { idea -> togglePin(idea) },
            onEdit = { idea -> startEdit(idea) },
            onDelete = { idea -> confirmDelete(idea) },
        )
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter

        setupTagInput()
        setupSearch()
        setupButtons()
        setupNavigation()
        setupCategoryChips()

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            btnVoice.isEnabled = false
            btnVoice.text = "语音不可用"
        }

        refresh()
    }

    // ---------- 页面切换 ----------
    private fun showPage(tab: String) {
        currentTab = tab
        pageHome.visibility = if (tab == "home" || tab == "timeline" || tab == "tags") View.VISIBLE else View.GONE
        pageCreate.visibility = if (tab == "create") View.VISIBLE else View.GONE
        pageMine.visibility = if (tab == "mine") View.VISIBLE else View.GONE

        val tabs = mapOf(
            "home" to R.id.tabHome,
            "timeline" to R.id.tabTimeline,
            "tags" to R.id.tabTags,
            "mine" to R.id.tabMine
        )
        val activeColor = ContextCompat.getColor(this, R.color.purple_deep)
        val inactiveColor = ContextCompat.getColor(this, R.color.text_hint)
        tabs.forEach { (key, id) ->
            findViewById<TextView>(id).setTextColor(if (key == tab || (tab == "create" && key == "home")) activeColor else inactiveColor)
        }
        if (tab == "mine") refreshStats()
        if (tab == "create") {
            editContent.requestFocus()
        }
    }

    private fun setupNavigation() {
        findViewById<TextView>(R.id.tabHome).setOnClickListener {
            selectedCategory = null
            editSearch.setText("")
            showPage("home")
            refresh()
        }
        findViewById<TextView>(R.id.tabTimeline).setOnClickListener {
            selectedCategory = null
            editSearch.setText("")
            showPage("timeline")
            applyFilter(sortByTime = true)
        }
        findViewById<TextView>(R.id.tabTags).setOnClickListener { showTagFilter() }
        findViewById<TextView>(R.id.tabMine).setOnClickListener { showPage("mine") }
        findViewById<TextView>(R.id.fabAdd).setOnClickListener {
            resetEditor()
            showPage("create")
        }
        findViewById<TextView>(R.id.btnBack).setOnClickListener { showPage("home") }
    }

    private fun showTagFilter() {
        val tags = allIdeas.flatMap { it.tags }.distinct().sorted()
        if (tags.isEmpty()) {
            Toast.makeText(this, "还没有标签，先记一条吧", Toast.LENGTH_SHORT).show()
            return
        }
        val items = arrayOf("全部") + tags.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("按标签筛选")
            .setItems(items) { _, which ->
                if (which == 0) {
                    selectedCategory = null
                    editSearch.setText("")
                } else {
                    selectedCategory = null
                    editSearch.setText(tags[which - 1])
                }
                showPage("home")
                applyFilter()
            }
            .show()
    }

    private fun setupCategoryChips() {
        val chips = listOf(
            Triple(R.id.chipWork, "工作", R.id.cardWork),
            Triple(R.id.chipLife, "生活", R.id.cardLife),
            Triple(R.id.chipNote, "随记", R.id.cardNote)
        )
        chips.forEach { (chipId, category, _) ->
            findViewById<TextView>(chipId).setOnClickListener {
                selectedCategory = if (selectedCategory == category) null else category
                updateChipStyles()
                showPage("create")
            }
        }
        findViewById<LinearLayout>(R.id.cardWork).setOnClickListener { filterByCategory("工作") }
        findViewById<LinearLayout>(R.id.cardLife).setOnClickListener { filterByCategory("生活") }
        findViewById<LinearLayout>(R.id.cardNote).setOnClickListener { filterByCategory("随记") }
    }

    private fun filterByCategory(category: String) {
        selectedCategory = category
        editSearch.setText("")
        showPage("home")
        applyFilter()
    }

    private fun updateChipStyles() {
        val chips = listOf(
            R.id.chipWork to "工作",
            R.id.chipLife to "生活",
            R.id.chipNote to "随记"
        )
        chips.forEach { (id, category) ->
            val tv = findViewById<TextView>(id)
            val selected = selectedCategory == category
            tv.background = ContextCompat.getDrawable(
                this,
                if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected
            )
            tv.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (selected) android.R.color.white else R.color.text_sub
                )
            )
        }
    }

    private fun resetEditor() {
        editingId = null
        editContent.text.clear()
        editTag.text.clear()
        draftTags.clear()
        renderDraftTags()
        selectedCategory = null
        updateChipStyles()
        lastSource = "text"
        tvStatus.text = ""
        (findViewById<Button>(R.id.btnSave)).text = "保存灵感"
    }

    // ---------- 原有数据逻辑 ----------
    private fun setupTagInput() {
        findViewById<TextView>(R.id.btnAddTag).setOnClickListener { addTag() }
        editTag.setOnEditorActionListener { _, _, _ -> addTag(); true }
    }

    private fun addTag() {
        val tag = editTag.text.toString().trim().removePrefix("#")
        if (tag.isNotEmpty() && !draftTags.contains(tag)) {
            draftTags.add(tag)
            renderDraftTags()
        }
        editTag.text.clear()
    }

    private fun renderDraftTags() {
        val container = findViewById<LinearLayout>(R.id.draftTags)
        container.removeAllViews()
        draftTags.forEach { tag ->
            val chip = TextView(this).apply {
                text = "#$tag ×"
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.purple_deep))
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_chip_unselected)
                setPadding(20, 8, 20, 8)
                setOnClickListener { draftTags.remove(tag); renderDraftTags() }
            }
            container.addView(chip)
        }
    }

    private fun setupSearch() {
        editSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = applyFilter()
        })
    }

    private fun setupButtons() {
        findViewById<Button>(R.id.btnSave).setOnClickListener { save() }
        btnVoice.setOnClickListener { requestAudioAndListen() }
    }

    private fun requestAudioAndListen() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.RECORD_AUDIO), REQ_RECORD_AUDIO
            )
            return
        }
        startSpeech()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_RECORD_AUDIO &&
            grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            startSpeech()
        } else {
            tvStatus.text = "需要麦克风权限才能语音输入"
        }
    }

    private fun startSpeech() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "说出你的灵感…")
        }
        try {
            startActivityForResult(intent, REQ_SPEECH)
        } catch (e: Exception) {
            tvStatus.text = "未找到语音识别应用：${e.message}"
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SPEECH && resultCode == Activity.RESULT_OK) {
            val results = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val text = results?.firstOrNull().orEmpty()
            if (text.isNotEmpty()) {
                val current = editContent.text.toString()
                editContent.setText(if (current.isEmpty()) text else "$current$text")
                lastSource = "voice"
                tvStatus.text = "已识别语音，确认后保存"
            }
        }
    }

    private fun save() {
        val content = editContent.text.toString().trim()
        if (content.isEmpty()) {
            tvStatus.text = "先写点什么吧"
            return
        }
        val finalTags = draftTags.toMutableList()
        selectedCategory?.let { if (!finalTags.contains(it)) finalTags.add(0, it) }

        if (editingId != null) {
            val old = allIdeas.firstOrNull { it.id == editingId } ?: return
            val updated = old.copy(
                content = content,
                tags = finalTags.toList(),
                updatedAt = System.currentTimeMillis(),
                version = old.version + 1,
                dirty = true,
            )
            store.update(updated)
            tvStatus.text = "已更新"
            editingId = null
        } else {
            store.insert(Idea.create(content, finalTags.toList(), lastSource))
            tvStatus.text = "已保存到本机"
        }
        resetEditor()
        refresh()
        showPage("home")
    }

    private fun startEdit(idea: Idea) {
        editingId = idea.id
        editContent.setText(idea.content)
        draftTags = idea.tags.toMutableList()
        renderDraftTags()
        selectedCategory = null
        updateChipStyles()
        (findViewById<Button>(R.id.btnSave)).text = "更新灵感"
        showPage("create")
        editContent.requestFocus()
    }

    private fun togglePin(idea: Idea) {
        val updated = idea.copy(
            pinned = !idea.pinned,
            updatedAt = System.currentTimeMillis(),
            version = idea.version + 1,
            dirty = true,
        )
        store.update(updated)
        refresh()
    }

    private fun confirmDelete(idea: Idea) {
        AlertDialog.Builder(this)
            .setTitle("删除灵感")
            .setMessage("确定删除这条灵感吗？")
            .setPositiveButton("删除") { _, _ ->
                store.softDelete(idea.id, System.currentTimeMillis(), idea.version + 1)
                if (editingId == idea.id) resetEditor()
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun refresh() {
        allIdeas = store.getAllActive()
        applyFilter()
        tvCount.text = "${allIdeas.size} 条灵感"
        val today = allIdeas.count { isSameDay(it.createdAt, System.currentTimeMillis()) }
        findViewById<TextView>(R.id.tvTodayCount).text = "今日灵感 $today 条"
        findViewById<TextView>(R.id.tvTodayHint).text = if (today == 0) "记一笔吧" else "继续保持"
    }

    private fun applyFilter(sortByTime: Boolean = false) {
        val keyword = editSearch.text.toString().trim().lowercase(Locale.getDefault())
        val result = allIdeas.filter { idea ->
            val matchKeyword = keyword.isEmpty() ||
                idea.content.lowercase(Locale.getDefault()).contains(keyword) ||
                idea.tags.any { tag -> tag.lowercase(Locale.getDefault()).contains(keyword) }
            val matchCategory = selectedCategory == null || idea.tags.contains(selectedCategory)
            matchKeyword && matchCategory
        }.sortedWith(
            if (sortByTime) compareByDescending<Idea> { it.createdAt }
            else compareByDescending<Idea> { it.pinned }.thenByDescending { it.createdAt }
        )
        adapter.submit(result)
    }

    // ---------- 统计 ----------
    private fun isSameDay(a: Long, b: Long): Boolean {
        val ca = Calendar.getInstance().apply { timeInMillis = a }
        val cb = Calendar.getInstance().apply { timeInMillis = b }
        return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
            ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
    }

    private fun refreshStats() {
        val now = System.currentTimeMillis()
        var streak = 0
        var dayOffset = 0
        while (dayOffset < 365) {
            val day = now - dayOffset * 24L * 60 * 60 * 1000
            val has = allIdeas.any { isSameDay(it.createdAt, day) }
            if (has) streak++ else if (dayOffset > 0) break
            dayOffset++
        }
        findViewById<TextView>(R.id.tvStreak).text = "$streak 天"

        val weekAgo = now - 7L * 24 * 60 * 60 * 1000
        findViewById<TextView>(R.id.tvWeekCount).text = allIdeas.count { it.createdAt >= weekAgo }.toString()

        val chars = allIdeas.sumOf { it.content.length }
        findViewById<TextView>(R.id.tvTotalChars).text = if (chars >= 1000) "${chars / 1000}k" else chars.toString()

        val work = allIdeas.count { it.tags.contains("工作") }
        val life = allIdeas.count { it.tags.contains("生活") }
        val note = allIdeas.count { it.tags.contains("随记") }
        findViewById<TextView>(R.id.tvDist).text = "工作 $work · 生活 $life · 随记 $note"

        val footList = findViewById<LinearLayout>(R.id.footList)
        footList.removeAllViews()
        val catStats = listOf("工作" to work, "生活" to life, "随记" to note)
            .filter { it.second > 0 }.sortedByDescending { it.second }
        if (catStats.isEmpty()) {
            val tv = TextView(this).apply {
                text = "还没有记录，去记第一条吧"
                textSize = 13f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_hint))
                setPadding(4, 20, 4, 20)
            }
            footList.addView(tv)
        } else {
            catStats.forEach { (name, count) ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setPadding(16, 14, 16, 14)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 8 }
                    background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_card_small)
                }
                val dot = TextView(this).apply {
                    text = name.take(1)
                    textSize = 12f
                    setTextColor(android.graphics.Color.WHITE)
                    gravity = android.view.Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(28, 28)
                    background = ContextCompat.getDrawable(
                        this@MainActivity,
                        when (name) {
                            "工作" -> R.drawable.bg_chip_peach
                            "生活" -> R.drawable.bg_chip_mint
                            else -> R.drawable.bg_chip_purple
                        }
                    )
                }
                val label = TextView(this).apply {
                    text = "${name}灵感"
                    textSize = 13f
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_main))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = 12
                    }
                }
                val countTv = TextView(this).apply {
                    text = "$count 条"
                    textSize = 12f
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.purple_deep))
                }
                row.addView(dot)
                row.addView(label)
                row.addView(countTv)
                footList.addView(row)
            }
        }
    }
}

class IdeaAdapter(
    private val onPin: (Idea) -> Unit,
    private val onEdit: (Idea) -> Unit,
    private val onDelete: (Idea) -> Unit,
) : RecyclerView.Adapter<IdeaAdapter.VH>() {

    private var items: List<Idea> = emptyList()

    fun submit(list: List<Idea>) {
        items = list
        notifyDataSetChanged()
    }

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvTime: TextView = view.findViewById(R.id.tvTime)
        val tvSource: TextView = view.findViewById(R.id.tvSource)
        val tvPin: TextView = view.findViewById(R.id.tvPin)
        val tvContent: TextView = view.findViewById(R.id.tvContent)
        val tvTags: TextView = view.findViewById(R.id.tvTags)
        val categoryDot: View = view.findViewById(R.id.categoryDot)
        val btnPin: TextView = view.findViewById(R.id.btnPin)
        val btnEdit: TextView = view.findViewById(R.id.btnEdit)
        val btnDelete: TextView = view.findViewById(R.id.btnDelete)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_idea, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val idea = items[position]
        val date = java.util.Date(idea.createdAt)
        val fmt = java.text.SimpleDateFormat("MM月dd日 HH:mm", Locale.getDefault())
        holder.tvTime.text = fmt.format(date)
        holder.tvSource.text = if (idea.source == "voice") "语音" else "文字"
        holder.tvPin.visibility = if (idea.pinned) View.VISIBLE else View.GONE
        holder.tvContent.text = idea.content
        holder.tvTags.text = if (idea.tags.isEmpty()) "" else idea.tags.joinToString("  ") { "#$it" }
        holder.btnPin.text = if (idea.pinned) "★ 取消置顶" else "☆ 置顶"
        holder.btnPin.setOnClickListener { onPin(idea) }
        holder.btnEdit.setOnClickListener { onEdit(idea) }
        holder.btnDelete.setOnClickListener { onDelete(idea) }

        val ctx = holder.itemView.context
        val color = when {
            idea.tags.contains("工作") -> R.color.peach
            idea.tags.contains("生活") -> R.color.mint
            idea.tags.contains("随记") -> R.color.purple
            else -> R.color.pink
        }
        val gd = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(androidx.core.content.ContextCompat.getColor(ctx, color))
        }
        holder.categoryDot.background = gd
    }

    override fun getItemCount() = items.size
}
