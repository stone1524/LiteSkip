package com.litejump.app.rules

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.litejump.app.data.appDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * 规则仓库: 内置规则(assets/rules.json) + 用户自定义规则(DataStore) 在此合并。
 * 全部数据只存本机; 应用无网络权限, 没有任何上传通道。
 */
object RuleRepository {

    const val MAX_IMPORT_BYTES = 1_000_000

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private lateinit var appContext: Context

    private val KEY_MASTER = booleanPreferencesKey("master_enabled")
    private val KEY_BUILTIN_OFF = stringSetPreferencesKey("builtin_disabled")
    private val KEY_SPLASH_BLACKLIST = stringSetPreferencesKey("splash_blacklist")
    private val KEY_PAUSED_APPS = stringSetPreferencesKey("paused_apps")
    private val KEY_SMART_APPS = stringSetPreferencesKey("smart_apps")
    private val KEY_CUSTOM = stringPreferencesKey("custom_rules_json")
    private val KEY_ONBOARDED = booleanPreferencesKey("onboarding_done")
    private val KEY_TOAST_ENABLED = booleanPreferencesKey("toast_enabled")

    private val _ready = MutableStateFlow(false)
    private val _masterEnabled = MutableStateFlow(false)
    private val _builtinDisabled = MutableStateFlow<Set<String>>(emptySet())
    private val _splashBlacklist = MutableStateFlow<Set<String>>(emptySet())
    private val _pausedApps = MutableStateFlow<Set<String>>(emptySet())
    private val _smartApps = MutableStateFlow<Set<String>>(emptySet())
    private val _customRules = MutableStateFlow<List<Rule>>(emptyList())
    private val _builtinRules = MutableStateFlow(RuleFile())
    private val _onboarded = MutableStateFlow(false)
    private val _toastEnabled = MutableStateFlow(true)

    val ready: StateFlow<Boolean> = _ready
    val masterEnabled: StateFlow<Boolean> = _masterEnabled
    val builtinDisabled: StateFlow<Set<String>> = _builtinDisabled
    val splashBlacklist: StateFlow<Set<String>> = _splashBlacklist
    val pausedApps: StateFlow<Set<String>> = _pausedApps
    val smartApps: StateFlow<Set<String>> = _smartApps
    val customRules: StateFlow<List<Rule>> = _customRules
    val builtinRules: StateFlow<RuleFile> = _builtinRules
    val onboarded: StateFlow<Boolean> = _onboarded
    val toastEnabled: StateFlow<Boolean> = _toastEnabled

    @Volatile
    private var current = EffectiveRules(false, RuleFile(), emptySet(), emptySet(), emptyList())

    fun init(context: Context) {
        appContext = context.applicationContext
        scope.launch {
            _builtinRules.value = loadBuiltin()
            var previousJson: String? = null
            appContext.appDataStore.data.collect { p ->
                val master = p[KEY_MASTER] ?: true
                val disabled = p[KEY_BUILTIN_OFF] ?: emptySet()
                val blacklist = p[KEY_SPLASH_BLACKLIST] ?: emptySet()
                val paused = p[KEY_PAUSED_APPS] ?: emptySet()
                val smart = p[KEY_SMART_APPS] ?: emptySet()
                val toast = p[KEY_TOAST_ENABLED] ?: true
                val raw = p[KEY_CUSTOM]
                // 日志和统计与规则共用 DataStore，写日志时无需重新解析全部规则。
                if (!_ready.value || master != current.masterEnabled || disabled != current.builtinDisabled ||
                    paused != current.pausedApps || smart != current.smartApps ||
                    blacklist != current.splashBlacklist || toast != current.toastEnabled || raw != previousJson
                ) {
                    val custom = if (raw == previousJson) current.customRules
                        else raw?.let(::decodeRules) ?: emptyList()
                    previousJson = raw
                    current = EffectiveRules(master, _builtinRules.value, disabled, blacklist, custom, toast,
                        pausedApps = paused, smartApps = smart)
                    _masterEnabled.value = master
                    _builtinDisabled.value = disabled
                    _splashBlacklist.value = blacklist
                    _pausedApps.value = paused
                    _smartApps.value = smart
                    _customRules.value = custom
                    _toastEnabled.value = toast
                }
                _onboarded.value = p[KEY_ONBOARDED] ?: false
                _ready.value = true
            }
        }
    }

    private fun reservedIds(): Set<String> = buildSet {
        add("smart_splash")
        add("builtin_splash_global")
        add("builtin_confirm_global")
        val builtin = _builtinRules.value
        builtin.global.mapTo(this) { it.id }
        builtin.apps.mapTo(this) { it.id }
    }

    // 旧版本可能已经导入了与新内置规则同名的 ID。只重命名冲突项，保留内容与顺序。
    private fun avoidReservedIds(rules: List<Rule>): List<Rule> {
        val reserved = reservedIds()
        if (rules.none { it.id in reserved }) return rules
        val taken = rules.mapTo(reserved.toMutableSet()) { it.id }
        var n = 0
        return rules.map { rule ->
            if (rule.id !in reserved) return@map rule
            var id: String
            do { id = "custom_${n++}_${rule.id}" } while (!taken.add(id))
            rule.copy(id = id)
        }
    }

    private fun decodeRules(text: String): List<Rule>? =
        runCatching { avoidReservedIds(json.decodeFromString<List<Rule>>(text)) }.getOrNull()

    private fun loadBuiltin(): RuleFile = runCatching {
        appContext.assets.open("rules.json").bufferedReader().use { reader ->
            json.decodeFromString<RuleFile>(reader.readText())
        }
    }.getOrElse { RuleFile() }

    /** 服务端每次扫描用的即时快照, 规则计算不做任何 IO */
    fun snapshot(): EffectiveRules = current

    fun toggleMaster() = scope.launch {
        appContext.appDataStore.edit { p -> p[KEY_MASTER] = !(p[KEY_MASTER] ?: true) }
    }

    fun setMaster(enabled: Boolean) = scope.launch {
        appContext.appDataStore.edit { it[KEY_MASTER] = enabled }
    }

    fun setOnboarded(done: Boolean) = scope.launch {
        appContext.appDataStore.edit { it[KEY_ONBOARDED] = done }
    }

    fun setToastEnabled(enabled: Boolean) = scope.launch {
        appContext.appDataStore.edit { it[KEY_TOAST_ENABLED] = enabled }
    }

    private fun updateSet(key: Preferences.Key<Set<String>>, value: String, included: Boolean) =
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            appContext.appDataStore.edit { p ->
                val current = p[key].orEmpty()
                p[key] = if (included) current + value else current - value
            }
        }

    fun setBuiltinEnabled(id: String, enabled: Boolean) = updateSet(KEY_BUILTIN_OFF, id, !enabled)

    /** 全局开屏跳过对单个 App 的排除开关 */
    fun setSplashBlocked(pkg: String, blocked: Boolean) = updateSet(KEY_SPLASH_BLACKLIST, pkg, blocked)

    fun setAppPaused(pkg: String, paused: Boolean) = updateSet(KEY_PAUSED_APPS, pkg, paused)

    fun setSmartEnabled(pkg: String, enabled: Boolean) = updateSet(KEY_SMART_APPS, pkg, enabled)

    fun addCustom(rule: Rule, replaceGlobalFor: String? = null) =
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            appContext.appDataStore.edit { p -> saveCustom(p, rule, replaceGlobalFor) }
        }

    internal fun saveCustom(p: MutablePreferences, rule: Rule, replaceGlobalFor: String? = null) {
        val rules = p[KEY_CUSTOM]?.let(::decodeRules).orEmpty().toMutableList()
        val index = rules.indexOfFirst { it.id == rule.id }
        val old = rules.getOrNull(index)
        val keepOverride = if (old == null) rule.overridesGlobal else
            old.overridesGlobal && old.packageName == rule.packageName && old.type == rule.type
        val replace = !rule.packageName.isNullOrBlank() && (replaceGlobalFor == rule.packageName || keepOverride)
        val updated = rule.copy(overridesGlobal = replace)
        if (index < 0) rules.add(updated) else rules[index] = updated
        p[KEY_CUSTOM] = json.encodeToString(avoidReservedIds(rules))
    }

    fun removeCustom(id: String) = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        appContext.appDataStore.edit { p ->
            val cur = p[KEY_CUSTOM]?.let(::decodeRules) ?: emptyList()
            p[KEY_CUSTOM] = json.encodeToString(cur.filterNot { it.id == id })
        }
    }

    /** 导出只含"我的规则", 内置规则随 APK 分发 */
    fun exportJson(): String = json.encodeToString(_customRules.value)

    /** 即使文档提供方没有声明文件大小，也最多读取上限外的一个字节。 */
    fun readImportText(input: InputStream): String {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        val bytes = ByteArrayOutputStream()
        while (true) {
            val count = input.read(buffer, 0, minOf(buffer.size, MAX_IMPORT_BYTES + 1 - bytes.size()))
            if (count < 0) break
            require(bytes.size() + count <= MAX_IMPORT_BYTES)
            bytes.write(buffer, 0, count)
        }
        return bytes.toString("UTF-8").removePrefix("\uFEFF")
    }

    internal fun parseImport(text: String): List<Rule> {
        require(text.length <= MAX_IMPORT_BYTES && text.toByteArray().size <= MAX_IMPORT_BYTES)
        val incoming = when (val root = json.parseToJsonElement(text)) {
            is JsonArray -> json.decodeFromJsonElement<List<Rule>>(root)
            is JsonObject -> {
                require("global" in root || "apps" in root)
                val file = json.decodeFromJsonElement<RuleFile>(root)
                file.global + file.apps
            }
            else -> throw IllegalArgumentException("Expected a rule list or rule file")
        }
        require(incoming.isEmpty() || incoming.any { RuleMerger.isUsable(it) })
        return incoming
    }

    /** 在同一笔事务中合并和写入，避免并发编辑丢失。返回实际追加条数。 */
    suspend fun importJson(text: String): Int {
        val incoming = parseImport(text)
        var added = 0
        appContext.appDataStore.edit { p ->
            added = mergeImport(p, incoming)
        }
        return added
    }

    internal fun mergeImport(p: MutablePreferences, incoming: List<Rule>): Int {
        val existing = p[KEY_CUSTOM]?.let { requireNotNull(decodeRules(it)) }.orEmpty()
        val merged = RuleMerger.merge(existing, incoming, reservedIds())
        if (merged.isNotEmpty()) p[KEY_CUSTOM] = json.encodeToString(existing + merged)
        return merged.size
    }
}
