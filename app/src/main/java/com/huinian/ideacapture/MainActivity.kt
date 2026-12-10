package com.huinian.ideacapture

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.random.Random

class MainActivity : AppCompatActivity() {

    private lateinit var store: IdeaStore
    private lateinit var adapter: IdeaAdapter
    private lateinit var recentAdapter: IdeaAdapter
    private lateinit var editContent: EditText
    private lateinit var editTag: EditText
    private lateinit var editSearch: EditText
    private lateinit var tvStatus: TextView
    private lateinit var tvCount: TextView
    private lateinit var rv: RecyclerView

    private lateinit var pageCapture: View
    private lateinit var pageFlow: View
    private lateinit var pageWander: View

    private var allIdeas: List<Idea> = emptyList()
    private var draftTags: MutableList<String> = mutableListOf()
    private var editingId: String? = null
    private var selectedMood = "amber"
    private var currentTab = "capture"
    private var awakenedToday = 0

    private val moodViews: MutableMap<String, View> = mutableMapOf()
    private val moodColors = mapOf(
        "amber" to R.color.mood_amber,
        "teal" to R.color.mood_teal,
        "purple" to R.color.mood_purple,
        "pink" to R.color.mood_pink,
        "mint" to R.color.mint,
    )
    private val moodDrawables = mapOf(
        "amber" to R.drawable.bg_mood_amber,
        "teal" to R.drawable.bg_mood_teal,
        "purple" to R.drawable.bg_mood_purple,
        "pink" to R.drawable.bg_mood_pink,
        "mint" to R.drawable.bg_mood_mint,
    )
    private val moodStrokeDrawables = mapOf(
        "amber" to R.drawable.bg_card_stroke_amber,
        "teal" to R.drawable.bg_card_stroke_teal,
        "purple" to R.drawable.bg_card_stroke_purple,
        "pink" to R.drawable.bg_card_stroke_pink,
        "mint" to R.drawable.bg_card_stroke_mint,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        store = IdeaStore(this)
        editContent = findViewById(R.id.editContent)
        editTag = findViewById(R.id.editTag)
        editSearch = findViewById(R.id.editSearch)
        tvStatus = findViewById(R.id.tvStatus)
        tvCount = findViewById(R.id.tvCount)
        rv = findViewById(R.id.rv)

        pageCapture = findViewById(R.id.pageCapture)
        pageFlow = findViewById(R.id.pageFlow)
        pageWander = findViewById(R.id.pageWander)

        moodViews["amber"] = findViewById(R.id.moodAmber)
        moodViews["teal"] = findViewById(R.id.moodTeal)
        moodViews["purple"] = findViewById(R.id.moodPurple)
        moodViews["pink"] = findViewById(R.id.moodPink)
        moodViews["mint"] = findViewById(R.id.moodMint)

        adapter = IdeaAdapter(
            onPin = { idea -> togglePin(idea) },
            onEdit = { idea -> startEdit(idea) },
            onDelete = { idea -> confirmDelete(idea) },
            onArchive = { idea -> archiveIdea(idea) },
            moodColors = moodColors,
            moodStrokeDrawables = moodStrokeDrawables,
        )
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter

        recentAdapter = IdeaAdapter(
            onPin = { idea -> togglePin(idea) },
            onEdit = { idea -> startEdit(idea) },
            onDelete = { idea -> confirmDelete(idea) },
            onArchive = { idea -> archiveIdea(idea) },
            moodColors = moodColors,
            moodStrokeDrawables = moodStrokeDrawables,
        )
        findViewById<RecyclerView>(R.id.rvRecent).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = recentAdapter
        }

        setupTagInput()
        setupSearch()
        setupButtons()
        setupNavigation()
        setupMoods()
        setupQuickTags()
        buildRhythmBar()

        refresh()
        showPage("capture")
    }

    // ---------- 弹簧动画 ----------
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
        view.translationY = 12f
        view.animate().alpha(1f).translationY(0f).setDuration(200)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    // ---------- 页面切换 ----------
    private fun showPage(tab: String) {
        currentTab = tab
        pageCapture.visibility = if (tab == "capture") View.VISIBLE else View.GONE
        pageFlow.visibility = if (tab == "flow") View.VISIBLE else View.GONE
        pageWander.visibility = if (tab == "wander") View.VISIBLE else View.GONE

        val activeTab = when (tab) {
            "flow" -> R.id.tabFlow
            "wander" -> R.id.tabWander
            else -> null
        }
        val white = ContextCompat.getColor(this, android.R.color.white)
        val dim = ContextCompat.getColor(this, R.color.teal_light)
        findViewById<TextView>(R.id.tabFlow).setTextColor(if (activeTab == R.id.tabFlow) white else dim)
        findViewById<TextView>(R.id.tabWander).setTextColor(if (activeTab == R.id.tabWander) white else dim)

        when (tab) {
            "capture" -> fadeIn(pageCapture)
            "flow" -> fadeIn(pageFlow)
            "wander" -> { renderWander(); fadeIn(pageWander) }
        }
    }

    private fun setupNavigation() {
        findViewById<TextView>(R.id.fabAdd).setOnClickListener {
            resetEditor()
            showPage("capture")
            bounce(it)
            editContent.post { editContent.requestFocus() }
        }
        pressFeedback(findViewById(R.id.fabAdd))
        findViewById<TextView>(R.id.tabFlow).setOnClickListener {
            showPage("flow"); applyFilter()
        }
        findViewById<TextView>(R.id.tabWander).setOnClickListener { showPage("wander") }
    }

    private fun setupMoods() {
        moodViews.forEach { (mood, view) ->
            view.setOnClickListener {
                selectedMood = mood
                updateMoodStyles()
                bounce(view, scale = 0.7f, stiffness = 500f)
            }
        }
        updateMoodStyles()
    }

    private fun updateMoodStyles() {
        moodViews.forEach { (mood, view) ->
            view.background = ContextCompat.getDrawable(this, moodDrawables[mood]!!)
            val p = view.layoutParams
            val size = if (mood == selectedMood) 38 else 30
            p.width = size; p.height = size
            view.layoutParams = p
        }
    }

    private fun setupQuickTags() {
        val chips = listOf(
            Triple(R.id.quickWork, "工作", "工作"),
            Triple(R.id.quickLife, "生活", "生活"),
            Triple(R.id.quickNote, "随记", "随记")
        )
        chips.forEach { (id, tag, _) ->
            val tv = findViewById<TextView>(id)
            tv.setOnClickListener {
                if (draftTags.contains(tag)) draftTags.remove(tag) else draftTags.add(tag)
                renderDraftTags()
                updateQuickTagStyles()
                bounce(tv)
            }
        }
        updateQuickTagStyles()
    }

    private fun updateQuickTagStyles() {
        val chips = listOf(R.id.quickWork to "工作", R.id.quickLife to "生活", R.id.quickNote to "随记")
        chips.forEach { (id, tag) ->
            val tv = findViewById<TextView>(id)
            val selected = draftTags.contains(tag)
            tv.background = ContextCompat.getDrawable(this, if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected)
            tv.setTextColor(ContextCompat.getColor(this, if (selected) android.R.color.white else R.color.text_sub))
        }
    }

    private fun setupTagInput() {
        findViewById<TextView>(R.id.btnAddTag).setOnClickListener { addTag() }
        editTag.setOnEditorActionListener { _, _, _ -> addTag(); true }
    }

    private fun addTag() {
        val tag = editTag.text.toString().trim().removePrefix("#")
        if (tag.isNotEmpty() && !draftTags.contains(tag)) {
            draftTags.add(tag)
            renderDraftTags()
            updateQuickTagStyles()
        }
        editTag.text.clear()
    }

    private fun renderDraftTags() {
        val container = findViewById<LinearLayout>(R.id.draftTags)
        container.removeAllViews()
        draftTags.forEach { tag ->
            val chip = TextView(this).apply {
                text = "#$tag ×"
                textSize = 11f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.teal_deep))
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_chip_unselected)
                setPadding(20, 8, 20, 8)
                setOnClickListener { draftTags.remove(tag); renderDraftTags(); updateQuickTagStyles() }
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
        val btnSave = findViewById<TextView>(R.id.btnSave)
        btnSave.setOnClickListener { save(it) }
        pressFeedback(btnSave)
        val btnWander = findViewById<TextView>(R.id.btnWander)
        btnWander.setOnClickListener { wanderNext(); bounce(btnWander, 0.8f) }
        pressFeedback(btnWander)
        findViewById<TextView>(R.id.btnPrevWander).setOnClickListener { wanderPrev() }
        findViewById<TextView>(R.id.btnNextWander).setOnClickListener { wanderNext() }
        findViewById<TextView>(R.id.btnUnarchive).setOnClickListener { unarchiveCurrent() }
    }

    private fun resetEditor() {
        editingId = null
        editContent.text.clear()
        editTag.text.clear()
        draftTags.clear()
        renderDraftTags()
        updateQuickTagStyles()
        selectedMood = "amber"
        updateMoodStyles()
        tvStatus.text = ""
        findViewById<TextView>(R.id.btnSave).text = "✓  保存灵感"
    }

    private fun save(button: View) {
        val content = editContent.text.toString().trim()
        if (content.isEmpty()) {
            tvStatus.text = "先写点什么吧"
            return
        }
        if (editingId != null) {
            val old = allIdeas.firstOrNull { it.id == editingId } ?: return
            val updated = old.copy(
                content = content, tags = draftTags.toList(), mood = selectedMood,
                updatedAt = System.currentTimeMillis(), version = old.version + 1, dirty = true,
            )
            store.update(updated)
            tvStatus.text = "已更新"
            editingId = null
        } else {
            store.insert(Idea.create(content, draftTags.toList(), "text", selectedMood))
            tvStatus.text = "已保存到本机"
        }
        bounce(button)
        refresh()
        resetEditor()
        showPage("flow")
        Toast.makeText(this, "已记下这条灵感", Toast.LENGTH_SHORT).show()
    }

    private fun startEdit(idea: Idea) {
        editingId = idea.id
        editContent.setText(idea.content)
        draftTags = idea.tags.toMutableList()
        renderDraftTags()
        updateQuickTagStyles()
        selectedMood = if (moodColors.containsKey(idea.mood)) idea.mood else "amber"
        updateMoodStyles()
        findViewById<TextView>(R.id.btnSave).text = "✓  更新灵感"
        showPage("capture")
        editContent.setSelection(editContent.text.length)
        editContent.requestFocus()
    }

    private fun togglePin(idea: Idea) {
        store.update(idea.copy(
            pinned = !idea.pinned, updatedAt = System.currentTimeMillis(),
            version = idea.version + 1, dirty = true,
        ))
        refresh()
    }

    private fun archiveIdea(idea: Idea) {
        store.archive(idea.id, System.currentTimeMillis(), idea.version + 1)
        refresh()
        Toast.makeText(this, "已归档，去智能整理箱可唤醒", Toast.LENGTH_SHORT).show()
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
        tvCount.text = "${allIdeas.size} 条灵感"
        applyFilter()
    }

    private fun applyFilter() {
        val keyword = editSearch.text.toString().trim().lowercase(Locale.getDefault())
        val result = allIdeas.filter { idea ->
            keyword.isEmpty() ||
                idea.content.lowercase(Locale.getDefault()).contains(keyword) ||
                idea.tags.any { it.lowercase(Locale.getDefault()).contains(keyword) }
        }.sortedWith(compareByDescending<Idea> { it.pinned }.thenByDescending { it.createdAt })
        adapter.submit(result)
        recentAdapter.submit(allIdeas.take(3))
    }

    // ---------- 智能整理箱 ----------
    private var wanderIndex = 0
    private var wanderPool: List<Idea> = emptyList()

    private fun buildRhythmBar() {
        val bar = findViewById<LinearLayout>(R.id.rhythmBar)
        for (i in 0 until 9) {
            val h = listOf(6, 12, 18, 9, 15, 7, 13, 5, 11)[i]
            val v = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(3, h).apply { marginStart = 4; marginEnd = 4 }
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_track)
            }
            bar.addView(v)
        }
    }

    private fun renderWander() {
        wanderPool = store.getArchived()
        val fallback = allIdeas.filter { System.currentTimeMillis() - it.createdAt > 7L * 24 * 60 * 60 * 1000 }
        if (wanderPool.isEmpty()) wanderPool = fallback
        val tvContent = findViewById<TextView>(R.id.tvWanderContent)
        val tvMeta = findViewById<TextView>(R.id.tvWanderMeta)
        if (wanderPool.isEmpty()) {
            tvContent.text = "还没有沉睡的灵感，先记一条吧"
            tvMeta.text = ""
            findViewById<TextView>(R.id.tvWanderHint).text = "随机漫步 · 今天已唤醒 $awakenedToday 条"
            findViewById<LinearLayout>(R.id.suggestTags).removeAllViews()
            return
        }
        if (wanderIndex >= wanderPool.size) wanderIndex = 0
        val idea = wanderPool[wanderIndex]
        tvContent.text = idea.content
        val days = ((System.currentTimeMillis() - idea.createdAt) / 86400000).toInt()
        tvMeta.text = "$days 天前 · ${moodName(idea.mood)}心情"
        findViewById<TextView>(R.id.tvWanderHint).text = "随机漫步 · 今天已唤醒 $awakenedToday 条"
        renderSuggestTags(idea)
    }

    private fun moodName(mood: String) = when (mood) {
        "amber" -> "琥珀"; "teal" -> "青绿"; "purple" -> "紫"; "pink" -> "粉"; else -> "薄荷"
    }

    private fun renderSuggestTags(idea: Idea) {
        val box = findViewById<LinearLayout>(R.id.suggestTags)
        box.removeAllViews()
        val candidates = buildList {
            idea.tags.forEach { add(it) }
            if (idea.content.contains("设计")) add("设计哲学")
            if (idea.content.contains("工具")) add("产品思考")
            add("灵感")
        }.distinct().take(3)
        candidates.forEach { tag ->
            val chip = TextView(this).apply {
                text = "#$tag"
                textSize = 11f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.purple_deep))
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_chip_unselected)
                setPadding(20, 8, 20, 8)
                setOnClickListener {
                    if (!draftTags.contains(tag)) { draftTags.add(tag); renderDraftTags(); updateQuickTagStyles() }
                    showPage("capture")
                    Toast.makeText(this@MainActivity, "已带上 #$tag", Toast.LENGTH_SHORT).show()
                }
            }
            box.addView(chip)
        }
    }

    private fun wanderNext() {
        if (wanderPool.isEmpty()) return
        wanderIndex = (wanderIndex + 1) % wanderPool.size
        renderWander()
    }

    private fun wanderPrev() {
        if (wanderPool.isEmpty()) return
        wanderIndex = (wanderIndex - 1 + wanderPool.size) % wanderPool.size
        renderWander()
    }

    private fun unarchiveCurrent() {
        if (wanderPool.isEmpty()) {
            Toast.makeText(this, "没有可唤醒的灵感", Toast.LENGTH_SHORT).show()
            return
        }
        val idea = wanderPool[wanderIndex]
        store.unarchive(idea.id, System.currentTimeMillis(), idea.version + 1)
        awakenedToday++
        refresh()
        wanderPool = wanderPool.filter { it.id != idea.id }
        wanderIndex = 0
        renderWander()
        Toast.makeText(this, "已放回时间轴", Toast.LENGTH_SHORT).show()
    }

    private fun isSameDay(a: Long, b: Long): Boolean {
        val ca = Calendar.getInstance().apply { timeInMillis = a }
        val cb = Calendar.getInstance().apply { timeInMillis = b }
        return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) && ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
    }
}

class IdeaAdapter(
    private val onPin: (Idea) -> Unit,
    private val onEdit: (Idea) -> Unit,
    private val onDelete: (Idea) -> Unit,
    private val onArchive: (Idea) -> Unit,
    private val moodColors: Map<String, Int>,
    private val moodStrokeDrawables: Map<String, Int>,
) : RecyclerView.Adapter<IdeaAdapter.VH>() {

    private var items: List<Idea> = emptyList()

    fun submit(list: List<Idea>) { items = list; notifyDataSetChanged() }

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvTime: TextView = view.findViewById(R.id.tvTime)
        val tvSource: TextView = view.findViewById(R.id.tvSource)
        val tvPin: TextView = view.findViewById(R.id.tvPin)
        val tvContent: TextView = view.findViewById(R.id.tvContent)
        val tvTags: TextView = view.findViewById(R.id.tvTags)
        val dot: View = view.findViewById(R.id.timelineDot)
        val card: View = view.findViewById(R.id.cardBody)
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
        holder.tvTime.text = SimpleDateFormat("MM月dd日 HH:mm", Locale.getDefault()).format(Date(idea.createdAt))
        holder.tvSource.text = if (idea.source == "voice") "文字" else "文字"
        holder.tvPin.visibility = if (idea.pinned) View.VISIBLE else View.GONE
        holder.tvContent.text = idea.content
        holder.tvTags.text = if (idea.tags.isEmpty()) "" else idea.tags.joinToString("  ") { "#$it" }
        holder.btnPin.text = if (idea.pinned) "★ 取消置顶" else "☆ 置顶"
        holder.btnPin.setOnClickListener { onPin(idea) }
        holder.btnEdit.setOnClickListener { onEdit(idea) }
        holder.btnDelete.setOnClickListener { onDelete(idea) }

        val mood = if (moodColors.containsKey(idea.mood)) idea.mood else "amber"
        val ctx = holder.itemView.context
        holder.dot.background = androidx.core.content.ContextCompat.getDrawable(ctx, moodStrokeDrawables[mood]!!)
        holder.card.background = androidx.core.content.ContextCompat.getDrawable(ctx, moodStrokeDrawables[mood]!!)
        holder.dot.layoutParams.height = 9
    }

    override fun getItemCount() = items.size
}
