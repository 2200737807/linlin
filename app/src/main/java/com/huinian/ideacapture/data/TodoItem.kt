package com.huinian.ideacapture.data

/** 正文 - [ ] 解析出的待办条目，支持条目级提醒 */
data class TodoItem(
    val memoId: String = "",
    val lineIndex: Int,
    val text: String,
    val done: Boolean = false,
    val remindAt: Long = 0L,
)
