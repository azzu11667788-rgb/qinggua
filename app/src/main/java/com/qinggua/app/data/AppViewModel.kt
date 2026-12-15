package com.qinggua.app.data

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.qinggua.app.util.ThumbnailCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 应用全局状态与业务逻辑 */
class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val store = StateStore(app)
    val assets = AssetCatalog(app)

    private val _all = MutableStateFlow<List<MediaItem>>(emptyList())
    val all: StateFlow<List<MediaItem>> = _all.asStateFlow()

    private val _buckets = MutableStateFlow<MutableMap<Long, Bucket>>(store.loadBuckets())
    val buckets: StateFlow<Map<Long, Bucket>> = _buckets.asStateFlow()

    private val _cursors = MutableStateFlow<MutableMap<Lane, Int>>(store.loadCursors())
    val cursors: StateFlow<Map<Lane, Int>> = _cursors.asStateFlow()

    private val _undo = MutableStateFlow<MutableList<UndoBatch>>(store.loadUndo())
    val undo: StateFlow<List<UndoBatch>> = _undo.asStateFlow()

    /** 撤销信号：每次撤销自增，转盘监听到后从 vm 重新读取光标，让被撤销的图回到主页供选 */
    private val _undoSignal = MutableStateFlow(0)
    val undoSignal: StateFlow<Int> = _undoSignal.asStateFlow()

    private val _filter = MutableStateFlow(store.loadFilter())
    val filter: StateFlow<FilterState> = _filter.asStateFlow()

    private val _settings = MutableStateFlow(store.loadSettings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private val _handbookRequest = MutableStateFlow(0)
    val handbookRequest: StateFlow<Int> = _handbookRequest.asStateFlow()

    /** 请求显示手势教学（首次自动 / 手动"手势说明" / 设置里"重新学习"） */
    fun requestHandbook() {
        _handbookRequest.value += 1
    }

    /** 拉取远端素材清单（火箭/特效/皮肤），失败静默 */
    fun refreshAssets() {
        viewModelScope.launch {
            assets.refresh()
            assets.lastMessage.value?.let { notify(it) }
            assets.clearMessage()
        }
    }

    /** 加载媒体（权限已授予时调用） */
    fun reload(includeImages: Boolean = true, includeVideos: Boolean = true) {
        _loading.value = true
        viewModelScope.launch {
            val list = MediaRepository.loadAll(getApplication(), includeImages, includeVideos)
            _all.value = list
            // 视频首帧放到独立后台协程生成：个别视频解码卡住也不会让相册空白
            viewModelScope.launch(Dispatchers.IO) {
                ThumbnailCache.preload(getApplication(), list.filter { it.isVideo })
            }
            // 清理已被系统删除、但状态里还留着的记录
            val alive = list.map { it.id }.toHashSet()
            val cleaned = _buckets.value.filterKeys { it in alive }.toMutableMap()
            if (cleaned.size != _buckets.value.size) {
                _buckets.value = cleaned
                store.saveBuckets(cleaned)
            }
            _loading.value = false
        }
    }

    fun notify(message: String) { _toast.value = message }
    fun clearToast() { _toast.value = null }

    // ---------- 分类队列 ----------

    /** 待整理卡片流：UNREVIEWED + 当前入口 + 筛选 */
    fun queueFor(lane: Lane, f: FilterState = _filter.value): List<MediaItem> {
        var list = _all.value.filter { item ->
            val laneOk = when (lane) {
                Lane.PHOTO -> !item.isVideo
                Lane.VIDEO -> item.isVideo
                Lane.ALL -> true
            }
            val bucketOk = (_buckets.value[item.id] ?: Bucket.UNREVIEWED) == Bucket.UNREVIEWED
            val albumOk = f.bucketName == null || item.bucketName == f.bucketName
            laneOk && bucketOk && albumOk && f.matchesDate(item.timeMs)
        }
        list = if (f.sortNewestFirst) list.sortedByDescending { it.timeMs }
               else list.sortedBy { it.timeMs }
        return list
    }

    fun itemsIn(bucket: Bucket, lane: Lane = Lane.ALL): List<MediaItem> =
        _all.value.filter {
            (_buckets.value[it.id] ?: Bucket.UNREVIEWED) == bucket &&
            when (lane) {
                Lane.PHOTO -> !it.isVideo
                Lane.VIDEO -> it.isVideo
                Lane.ALL -> true
            }
        }.sortedByDescending { it.timeMs }

    fun bucketOf(id: Long): Bucket = _buckets.value[id] ?: Bucket.UNREVIEWED

    fun albums(): List<String> = MediaRepository.allBuckets(_all.value)

    /** 日期候选来源：只看照片，且排除已删除（回收箱）的，避免选到只有视频或已清空的日期 */
    private fun dateSource(): List<MediaItem> = _all.value.filter {
        !it.isVideo && (_buckets.value[it.id] ?: Bucket.UNREVIEWED) != Bucket.TRASH
    }

    /** 有未删除照片的年份（降序），供筛选页逐级选择 */
    fun years(): List<Int> = dateSource().map { dateParts(it.timeMs).first }
        .distinct().sortedDescending()

    /** 指定年份下有未删除照片的月份（1~12，降序） */
    fun monthsOf(year: Int): List<Int> = dateSource().map { dateParts(it.timeMs) }
        .filter { it.first == year }.map { it.second }.distinct().sortedDescending()

    /** 指定年月下有未删除照片的日期（1~31，降序） */
    fun daysOf(year: Int, month: Int): List<Int> = dateSource().map { dateParts(it.timeMs) }
        .filter { it.first == year && it.second == month }
        .map { it.third }.distinct().sortedDescending()

    private fun dateParts(ms: Long): Triple<Int, Int, Int> {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        return Triple(
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH) + 1,
            cal.get(java.util.Calendar.DAY_OF_MONTH)
        )
    }

    // ---------- 光标（断点） ----------

    fun cursor(lane: Lane): Int = _cursors.value[lane] ?: 0

    fun setCursor(lane: Lane, index: Int) {
        val next = _cursors.value.toMutableMap()
        next[lane] = index.coerceAtLeast(0)
        _cursors.value = next
        store.saveCursors(next)
    }

    // ---------- 滑动分类 ----------

    fun swipe(item: MediaItem, action: SwipeAction, lane: Lane, cursorBefore: Int) {
        val target = when (action) {
            SwipeAction.KEEP -> Bucket.KEPT
            SwipeAction.TRASH -> Bucket.TRASH
            SwipeAction.PENDING -> Bucket.PENDING
        }
        val previous = bucketOf(item.id)
        moveTo(listOf(item.id), target)
        pushUndo(
            UndoBatch(
                listOf(UndoEntry(item.id, previous, lane, cursorBefore)),
                when (action) {
                    SwipeAction.KEEP -> "已保留"
                    SwipeAction.TRASH -> "移入回收箱"
                    SwipeAction.PENDING -> "移入待定"
                }
            )
        )
    }

    /**
     * 惯性连翻批量提交：一次动作把多张标记为保留，只写一次盘、只压一条撤销记录。
     * cursorAfter 为连翻结束后的新光标；ids 为需要保留的项（已是 KEPT 的会被忽略）。
     */
    fun swipeKeepRange(ids: Collection<Long>, lane: Lane, cursorBefore: Int, cursorAfter: Int) {
        val pending = ids.filter { bucketOf(it) == Bucket.UNREVIEWED }
        if (pending.isEmpty()) {
            setCursor(lane, cursorAfter)
            return
        }
        val entries = pending.map { UndoEntry(it, Bucket.UNREVIEWED, lane, cursorBefore) }
        val next = _buckets.value.toMutableMap()
        pending.forEach { next[it] = Bucket.KEPT }
        _buckets.value = next
        store.saveBuckets(next)
        pushUndo(UndoBatch(entries, "已保留 ${pending.size} 张"))
        setCursor(lane, cursorAfter)
    }

    /**
     * 批量分类（自定义手势用）：一次动作把划过的多张设为目标桶，只写一次盘、只压一条撤销记录。
     * 只处理仍待整理的项，已是其它桶的跳过。
     */
    fun swipeBatch(
        ids: Collection<Long>,
        action: SwipeAction,
        lane: Lane,
        cursorBefore: Int,
        cursorAfter: Int
    ) {
        val pending = ids.filter { bucketOf(it) == Bucket.UNREVIEWED }
        if (pending.isEmpty()) {
            setCursor(lane, cursorAfter)
            return
        }
        val target = when (action) {
            SwipeAction.KEEP -> Bucket.KEPT
            SwipeAction.TRASH -> Bucket.TRASH
            SwipeAction.PENDING -> Bucket.PENDING
        }
        val entries = pending.map { UndoEntry(it, Bucket.UNREVIEWED, lane, cursorBefore) }
        val next = _buckets.value.toMutableMap()
        pending.forEach { next[it] = target }
        _buckets.value = next
        store.saveBuckets(next)
        pushUndo(
            UndoBatch(
                entries,
                when (action) {
                    SwipeAction.KEEP -> "已保留 ${pending.size} 张"
                    SwipeAction.TRASH -> "移入回收箱 ${pending.size} 张"
                    SwipeAction.PENDING -> "移入待定 ${pending.size} 张"
                }
            )
        )
        setCursor(lane, cursorAfter)
    }

    /**
     * 右滑回看：把刚划过去的"已保留"项恢复到滑动前的分类（通常是待整理），
     * 底部"已保留"角标随 buckets 变化自动减少。同时剔除撤销栈里对应的保留记录，
     * 避免回看之后点撤销又把这几张设回已保留。
     * 只处理当前确实处于 KEPT 的项；回收箱/待定里的图不受影响。
     */
    fun revertKeepRange(ids: Collection<Long>, lane: Lane, cursorAfter: Int) {
        if (ids.isEmpty()) return
        val idSet = ids.toHashSet()

        // 从最近的保留记录里找每张图滑动前的分类
        val previous = mutableMapOf<Long, Bucket>()
        for (batch in _undo.value.asReversed()) {
            if (!batch.description.contains("已保留")) continue
            batch.entries.forEach { e ->
                if (e.mediaId in idSet && !previous.containsKey(e.mediaId)) {
                    previous[e.mediaId] = e.previousBucket
                }
            }
        }

        val next = _buckets.value.toMutableMap()
        ids.forEach { id ->
            if ((next[id] ?: Bucket.UNREVIEWED) == Bucket.KEPT) {
                val p = previous[id] ?: Bucket.UNREVIEWED
                if (p == Bucket.UNREVIEWED) next.remove(id) else next[id] = p
            }
        }
        _buckets.value = next
        store.saveBuckets(next)

        val trimmed = _undo.value.mapNotNull { batch ->
            if (!batch.description.contains("已保留")) return@mapNotNull batch
            val remain = batch.entries.filterNot { it.mediaId in idSet }
            when {
                remain.size == batch.entries.size -> batch
                remain.isEmpty() -> null
                else -> batch.copy(entries = remain, description = "已保留 ${remain.size} 张")
            }
        }.toMutableList()
        _undo.value = trimmed
        store.saveUndo(trimmed, _settings.value.undoLimit)

        setCursor(lane, cursorAfter)
    }

    private fun moveTo(ids: Collection<Long>, bucket: Bucket) {
        val next = _buckets.value.toMutableMap()
        ids.forEach { next[it] = bucket }
        _buckets.value = next
        store.saveBuckets(next)
    }

    /** 从待定/已保留批量移到目标桶 */
    fun moveBatch(ids: Collection<Long>, target: Bucket, lane: Lane = Lane.ALL, desc: String) {
        val entries = ids.map { UndoEntry(it, bucketOf(it), lane, 0) }
        moveTo(ids, target)
        pushUndo(UndoBatch(entries, desc))
    }

    /** 从任意桶移回待整理 */
    fun backToUnreviewed(ids: Collection<Long>, lane: Lane = Lane.ALL, desc: String = "已移回待整理") {
        val entries = ids.map { UndoEntry(it, bucketOf(it), lane, 0) }
        val next = _buckets.value.toMutableMap()
        ids.forEach { next.remove(it) }
        _buckets.value = next
        store.saveBuckets(next)
        pushUndo(UndoBatch(entries, desc))
    }

    // ---------- 撤销 ----------

    private fun pushUndo(batch: UndoBatch) {
        if (batch.entries.isEmpty()) return
        val next = _undo.value.toMutableList()
        next += batch
        val limit = _settings.value.undoLimit
        while (next.size > limit) next.removeAt(0)
        _undo.value = next
        store.saveUndo(next, limit)
    }

    fun canUndo(): Boolean = _undo.value.isNotEmpty()

    fun undoLast() {
        val stack = _undo.value
        if (stack.isEmpty()) { notify("没有可撤销的操作"); return }
        val batch = stack.last()
        val nextBuckets = _buckets.value.toMutableMap()
        batch.entries.forEach { e ->
            if (e.previousBucket == Bucket.UNREVIEWED) nextBuckets.remove(e.mediaId)
            else nextBuckets[e.mediaId] = e.previousBucket
        }
        _buckets.value = nextBuckets
        store.saveBuckets(nextBuckets)

        // 恢复该入口的光标到操作前，让被撤销的图重新回到转盘主页供选
        batch.entries.firstOrNull()?.let { e ->
            if (e.lane != Lane.ALL) setCursor(e.lane, e.cursorBefore)
        }

        val nextStack = stack.dropLast(1).toMutableList()
        _undo.value = nextStack
        store.saveUndo(nextStack, _settings.value.undoLimit)
        // 通知转盘重新读取光标（本地 remember 光标不会自动跟随 vm.cursors）
        _undoSignal.value += 1
        notify("已撤销，图片已回到主页供选")
    }

    // ---------- 真删 ----------

    /** 系统删除完成后调用，清理本地状态并立刻重读本机媒体库 */
    fun onDeleted(ids: Collection<Long>) {
        val nextBuckets = _buckets.value.toMutableMap()
        ids.forEach { nextBuckets.remove(it) }
        _buckets.value = nextBuckets
        store.removeIds(ids)
        _all.value = _all.value.filterNot { it.id in ids }
        // 立刻重扫 MediaStore：系统相册侧可能已经删掉了这些文件，本机列表若不同步
        // 就会残留"幽灵小图"，点开会因 uri 失效而全黑。
        reload()
        notify("已从手机删除 ${ids.size} 项")
    }

    /**
     * 从设置页/其它页面返回时调用：重读本机媒体库，剔除已被系统相册删掉的文件。
     * 只保留仍存在的 id 的分类状态，避免回收箱/已保留里出现失效条目。
     */
    fun resyncIfNeeded() = reload()

    // ---------- 设置与筛选 ----------

    fun updateSettings(block: (Settings) -> Settings) {
        val next = block(_settings.value)
        _settings.value = next
        store.saveSettings(next)
    }

    fun updateFilter(block: (FilterState) -> FilterState) {
        val next = block(_filter.value)
        _filter.value = next
        store.saveFilter(next)
    }

}
