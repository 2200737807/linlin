package com.huinian.ideacapture

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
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
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var store: IdeaStore
    private lateinit var adapter: IdeaAdapter
    private lateinit var editContent: EditText
    private lateinit var editTag: EditText
    private lateinit var editSearch: EditText
    private lateinit var btnVoice: Button
    private lateinit var tvStatus: TextView
    private lateinit var rv: RecyclerView

    private var allIdeas: List<Idea> = emptyList()
    private var draftTags: MutableList<String> = mutableListOf()
    private var editingId: String? = null
    private var lastSource = "text"

    companion object {
        private const val REQ_RECORD_AUDIO = 1001
        private const val REQ_SPEECH = 1002
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        supportActionBar?.title = "灵感捕获 · IDEA CAPTURE"

        store = IdeaStore(this)
        editContent = findViewById(R.id.editContent)
        editTag = findViewById(R.id.editTag)
        editSearch = findViewById(R.id.editSearch)
        btnVoice = findViewById(R.id.btnVoice)
        tvStatus = findViewById(R.id.tvStatus)
        rv = findViewById(R.id.rv)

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

        // 语音识别不可用时禁用按钮
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            btnVoice.isEnabled = false
            btnVoice.text = "语音不可用"
        }

        refresh()
    }

    private fun setupTagInput() {
        findViewById<Button>(R.id.btnAddTag).setOnClickListener { addTag() }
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
            val chip = Button(this).apply {
                text = "#$tag ×"
                textSize = 12f
                setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.accent_dark))
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.accent))
                setPadding(16, 4, 16, 4)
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
        if (editingId != null) {
            val old = allIdeas.firstOrNull { it.id == editingId } ?: return
            val updated = old.copy(
                content = content,
                tags = draftTags.toList(),
                updatedAt = System.currentTimeMillis(),
                version = old.version + 1,
                dirty = true,
            )
            store.update(updated)
            tvStatus.text = "已更新"
            editingId = null
        } else {
            store.insert(Idea.create(content, draftTags.toList(), lastSource))
            tvStatus.text = "已保存到本机"
        }
        editContent.text.clear()
        editTag.text.clear()
        draftTags.clear()
        renderDraftTags()
        lastSource = "text"
        refresh()
    }

    private fun startEdit(idea: Idea) {
        editingId = idea.id
        editContent.setText(idea.content)
        draftTags = idea.tags.toMutableList()
        renderDraftTags()
        findViewById<Button>(R.id.btnSave).text = "更新灵感"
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
                store.softDelete(
                    idea.id,
                    System.currentTimeMillis(),
                    idea.version + 1,
                )
                if (editingId == idea.id) {
                    editingId = null
                    editContent.text.clear()
                    draftTags.clear()
                    renderDraftTags()
                    findViewById<Button>(R.id.btnSave).text = "保存灵感"
                }
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun refresh() {
        allIdeas = store.getAllActive()
        applyFilter()
        findViewById<TextView>(R.id.tvCount).text = "${allIdeas.size} 条灵感"
    }

    private fun applyFilter() {
        val keyword = editSearch.text.toString().trim().lowercase(Locale.getDefault())
        val result = if (keyword.isEmpty()) {
            allIdeas
        } else {
            allIdeas.filter {
                it.content.lowercase(Locale.getDefault()).contains(keyword) ||
                    it.tags.any { tag -> tag.lowercase(Locale.getDefault()).contains(keyword) }
            }
        }.sortedWith(compareByDescending<Idea> { it.pinned }.thenByDescending { it.createdAt })
        adapter.submit(result)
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
        val btnPin: Button = view.findViewById(R.id.btnPin)
        val btnEdit: Button = view.findViewById(R.id.btnEdit)
        val btnDelete: Button = view.findViewById(R.id.btnDelete)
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
    }

    override fun getItemCount() = items.size
}
