package com.qinggua.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 本机状态持久化（SharedPreferences + JSON）。
 * 只保存非 UNREVIEWED 的映射，避免存几千条默认值。
 */
class StateStore(context: Context) {

    private val prefs = context.getSharedPreferences("qinggua_state", Context.MODE_PRIVATE)

    companion object {
        private const val K_BUCKETS = "buckets"      // { "id": "kept|trash|pending" }
        private const val K_CURSORS = "cursors"      // { "photo": 12, "video": 0, "all": 8 }
        private const val K_UNDO = "undo"            // [ { desc, entries:[...] }, ... ]
        private const val K_FILTER = "filter"
        private const val K_SETTINGS = "settings"
        private const val K_EFFECT_MIGRATED = "effectDefaultMigrated"  // 删除特效默认改为功德+1 的一次性迁移标记
        private const val K_THEME_MIGRATED = "themeDefaultMigrated"    // 显示模式默认改为浅色的一次性迁移标记
    }

    // ---------- 分类状态 ----------

    fun loadBuckets(): MutableMap<Long, Bucket> {
        val map = mutableMapOf<Long, Bucket>()
        try {
            val obj = JSONObject(prefs.getString(K_BUCKETS, "{}") ?: "{}")
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val id = k.toLongOrNull() ?: continue
                map[id] = Bucket.from(obj.optString(k))
            }
        } catch (e: Exception) { }
        return map
    }

    fun saveBuckets(map: Map<Long, Bucket>) {
        val obj = JSONObject()
        map.forEach { (id, b) -> if (b != Bucket.UNREVIEWED) obj.put(id.toString(), b.key) }
        prefs.edit().putString(K_BUCKETS, obj.toString()).apply()
    }

    /** 真删后把 id 从状态里彻底移除 */
    fun removeIds(ids: Collection<Long>) {
        val map = loadBuckets()
        ids.forEach { map.remove(it) }
        saveBuckets(map)
    }

    // ---------- 断点进度 ----------

    fun loadCursors(): MutableMap<Lane, Int> {
        val map = mutableMapOf<Lane, Int>()
        try {
            val obj = JSONObject(prefs.getString(K_CURSORS, "{}") ?: "{}")
            Lane.values().forEach { lane -> map[lane] = obj.optInt(lane.key, 0) }
        } catch (e: Exception) {
            Lane.values().forEach { map[it] = 0 }
        }
        return map
    }

    fun saveCursors(map: Map<Lane, Int>) {
        val obj = JSONObject()
        map.forEach { (lane, idx) -> obj.put(lane.key, idx) }
        prefs.edit().putString(K_CURSORS, obj.toString()).apply()
    }

    // ---------- 撤销栈 ----------

    fun loadUndo(): MutableList<UndoBatch> {
        val list = mutableListOf<UndoBatch>()
        try {
            val arr = JSONArray(prefs.getString(K_UNDO, "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val entries = mutableListOf<UndoEntry>()
                val ea = o.optJSONArray("entries") ?: JSONArray()
                for (j in 0 until ea.length()) {
                    val e = ea.getJSONObject(j)
                    entries += UndoEntry(
                        mediaId = e.getLong("id"),
                        previousBucket = Bucket.from(e.optString("b")),
                        lane = Lane.from(e.optString("lane")),
                        cursorBefore = e.optInt("cur")
                    )
                }
                list += UndoBatch(entries, o.optString("desc"))
            }
        } catch (e: Exception) { }
        return list
    }

    fun saveUndo(list: List<UndoBatch>, limit: Int) {
        val arr = JSONArray()
        list.takeLast(limit).forEach { batch ->
            val o = JSONObject()
            o.put("desc", batch.description)
            val ea = JSONArray()
            batch.entries.forEach { e ->
                val x = JSONObject()
                x.put("id", e.mediaId)
                x.put("b", e.previousBucket.key)
                x.put("lane", e.lane.key)
                x.put("cur", e.cursorBefore)
                ea.put(x)
            }
            o.put("entries", ea)
            arr.put(o)
        }
        prefs.edit().putString(K_UNDO, arr.toString()).apply()
    }

    // ---------- 筛选 ----------

    fun loadFilter(): FilterState = try {
        val o = JSONObject(prefs.getString(K_FILTER, "{}") ?: "{}")
        // 兼容旧版只到月的 "ym" 字段，自动升级为年/月；新档优先
        val legacy = if (o.isNull("ym")) null else o.optString("ym").split("-")
        fun value(key: String, legacyIndex: Int?): Int? {
            val n = o.optInt(key, 0)
            return if (n > 0) n else legacyIndex?.let { legacy?.getOrNull(it)?.toIntOrNull() }
        }
        FilterState(
            sortNewestFirst = if (o.has("sort")) o.getBoolean("sort") else true,
            bucketName = if (o.isNull("bucket")) null else o.optString("bucket"),
            year = value("year", 0),
            month = value("month", 1),
            day = value("day", null)
        )
    } catch (e: Exception) { FilterState() }

    fun saveFilter(f: FilterState) {
        val o = JSONObject()
        o.put("sort", f.sortNewestFirst)
        o.put("bucket", f.bucketName)
        o.put("year", f.year ?: 0)
        o.put("month", f.month ?: 0)
        o.put("day", f.day ?: 0)
        prefs.edit().putString(K_FILTER, o.toString()).apply()
    }

    // ---------- 设置 ----------

    fun loadSettings(): Settings = try {
        val o = JSONObject(prefs.getString(K_SETTINGS, "{}") ?: "{}")
        Settings(
            unlockEnabled = o.optBoolean("unlock", false),
            // 旧档位逐级升级为更灵敏：0.20/0.28/0.35 → 0.12/0.18/0.26 → 0.05/0.08/0.12
            gestureSensitivity = when (val old = o.optDouble("sens", 0.05).toFloat()) {
                in 0.19f..0.21f -> 0.05f
                in 0.27f..0.29f -> 0.08f
                in 0.34f..0.36f -> 0.12f
                in 0.11f..0.13f -> 0.05f   // 上一版"高"
                in 0.17f..0.19f -> 0.08f   // 上一版"中"
                in 0.25f..0.27f -> 0.12f   // 上一版"低"
                else -> old.coerceIn(0.04f, 0.7f)
            },
            undoLimit = o.optInt("undoLimit", 20).coerceIn(1, 100),
            trashConfirm = if (o.has("confirm")) o.getBoolean("confirm") else true,
            videoAutoPlay = if (o.has("autoplay")) o.getBoolean("autoplay") else true,
            // 默认显示模式改为浅色：新档直接取 1；老档从未改过(仍是默认 0)的迁移一次到浅色，
            // 已经手动选过夜间(2)的保留用户选择。迁移只执行一次。
            themeMode = o.optInt("theme", 1).coerceIn(0, 2).let { mode ->
                if (!prefs.getBoolean(K_THEME_MIGRATED, false)) {
                    prefs.edit().putBoolean(K_THEME_MIGRATED, true).apply()
                    if (mode == 0) 1 else mode
                } else mode
            },
            skin = o.optInt("skin", 0).coerceIn(0, 3),
            handbookSeen = o.optBoolean("handbook", false),
            rocketId = o.optString("rocket", "builtin_goldflux"),
            // 默认特效改为功德+1：老存档里仍是旧默认值(火箭=0，即从未改过)才迁移；
            // 手动选过其它特效(非0)则保留用户选择。迁移只执行一次。
            deleteEffect = o.optInt("deleteEffect", 4).let { eff ->
                if (!prefs.getBoolean(K_EFFECT_MIGRATED, false)) {
                    prefs.edit().putBoolean(K_EFFECT_MIGRATED, true).apply()
                    if (eff == 0) 4 else eff
                } else eff
            },
            meritText = o.optString("meritText", "功德 +1").ifBlank { "功德 +1" },
            gestureLeft = GestureAction.from(o.optString("gestureLeft", "keep")),
            gestureRight = GestureAction.from(o.optString("gestureRight", "review")),
            gestureUp = GestureAction.from(o.optString("gestureUp", "trash")),
            gestureDown = GestureAction.from(o.optString("gestureDown", "pending"))
        )
    } catch (e: Exception) { Settings() }

    fun saveSettings(s: Settings) {
        val o = JSONObject()
        o.put("unlock", s.unlockEnabled)
        o.put("sens", s.gestureSensitivity.toDouble())
        o.put("undoLimit", s.undoLimit)
        o.put("confirm", s.trashConfirm)
        o.put("autoplay", s.videoAutoPlay)
        o.put("theme", s.themeMode)
        o.put("skin", s.skin)
        o.put("handbook", s.handbookSeen)
        o.put("rocket", s.rocketId)
        o.put("deleteEffect", s.deleteEffect)
        o.put("meritText", s.meritText)
        o.put("gestureLeft", s.gestureLeft.key)
        o.put("gestureRight", s.gestureRight.key)
        o.put("gestureUp", s.gestureUp.key)
        o.put("gestureDown", s.gestureDown.key)
        prefs.edit().putString(K_SETTINGS, o.toString()).apply()
    }
}
