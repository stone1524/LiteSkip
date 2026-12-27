package com.litejump.app.engine

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.litejump.app.data.appDataStore
import com.litejump.app.rules.RuleType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 自动点击日志: 最近 50 条, DataStore 持久化, 用于排查是哪条规则在什么时间点了什么 */
object ClickLog {

    @Serializable
    data class Entry(
        val time: Long,
        val packageName: String,
        val type: RuleType,
        val text: String,
        val ruleId: String? = null,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val KEY = stringPreferencesKey("click_log_json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries

    private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        loaded = true
        val app = context.applicationContext
        scope.launch {
            observe(app.appDataStore.data).collect { _entries.value = it }
        }
    }

    internal fun observe(data: Flow<Preferences>): Flow<List<Entry>> =
        data.map { it[KEY] }.distinctUntilChanged().map { decode(it) }

    private fun decode(saved: String?): List<Entry> =
        saved?.let { runCatching { json.decodeFromString<List<Entry>>(it) }.getOrNull() } ?: emptyList()

    fun record(context: Context, packageName: String, type: RuleType, text: String, ruleId: String? = null) {
        // 外部导入的 ID 可能极长，省略而非截断，避免误关联到另一条规则。
        val entry = Entry(System.currentTimeMillis(), packageName, type, text.take(120), ruleId?.takeIf { it.length <= 256 })
        scope.editClickData(context) { append(it, entry) }
    }

    /** 在同一事务内读取最新日志并递增统计，避免初始化或连续点击覆盖已保存的记录。 */
    internal fun append(p: MutablePreferences, entry: Entry) {
        val entries = listOf(entry) + decode(p[KEY]).take(49)
        p[KEY] = json.encodeToString(entries)
        Stats.increment(p, entry.type, entry.time)
    }

    fun clear(context: Context) {
        scope.editClickData(context) { it.remove(KEY) }
    }
}

// 先按调用顺序向 DataStore 提交事务，实际读写和序列化由 IO 协程完成。
internal fun CoroutineScope.editClickData(context: Context, change: (MutablePreferences) -> Unit) {
    val app = context.applicationContext
    launch(start = CoroutineStart.UNDISPATCHED) {
        app.appDataStore.edit { change(it) }
    }
}
