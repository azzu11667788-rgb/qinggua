package com.qinggua.app.ui

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.qinggua.app.R
import com.qinggua.app.data.AppViewModel
import com.qinggua.app.data.Bucket
import com.qinggua.app.data.GestureAction
import com.qinggua.app.data.Lane
import com.qinggua.app.data.MediaItem
import com.qinggua.app.data.SwipeAction
import com.qinggua.app.data.matchesDate
import com.qinggua.app.util.Format
import com.qinggua.app.util.ThumbnailCache
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * 转盘式整理：三张同屏（中间大、左右各露半张），手势连续翻页。
 * - 左滑：推进到下一张，当前这张默认保留
 * - 右滑：回看上一张，把划过去的已保留项退回待整理，底部已保留数字同步减少
 * - 上滑：删除（按所选特效播放，飞出卡为独立覆盖层，绝不污染中间卡）
 * - 下滑：待定
 * 左滑把 UNREVIEWED 标记保留；右滑按原路退回，已保留计数与撤销栈同步回退。
 */
@Composable
fun CarouselSession(
    vm: AppViewModel,
    lane: Lane,
    sensitivity: Float,
    videoAutoPlay: Boolean,
    rocketModel: Any,
    deleteEffect: Int,
    meritText: String,
    gestureLeft: GestureAction,
    gestureRight: GestureAction,
    gestureUp: GestureAction,
    gestureDown: GestureAction,
    onRequestLandscape: (MediaItem) -> Unit,
    banner: @Composable () -> Unit
) {
    val all by vm.all.collectAsState()
    val buckets by vm.buckets.collectAsState()
    val filter by vm.filter.collectAsState()
    val allSize = all.size
    val bucketsSize = buckets.size

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val cardStep = screenPx * 0.50f              // 卡片间距收紧，左右露出更少
    val baseThreshold = screenPx * sensitivity
    // banner 占据顶部，卡片整体下移补偿，使中间卡落在可视区正中
    val centerLiftPx = with(density) { (-30).dp.toPx() }
    val flightPx = with(density) { configuration.screenHeightDp.dp.toPx() * 1.35f }
    val scope = rememberCoroutineScope()

    val session = remember(all, lane, filter) {
        var list = all.filter { item ->
            val laneOk = when (lane) {
                Lane.PHOTO -> !item.isVideo
                Lane.VIDEO -> item.isVideo
                Lane.ALL -> true
            }
            val albumOk = filter.bucketName == null || item.bucketName == filter.bucketName
            laneOk && albumOk && filter.matchesDate(item.timeMs)
        }
        list = if (filter.sortNewestFirst) list.sortedByDescending { it.timeMs }
               else list.sortedBy { it.timeMs }
        list
    }

    var cursor by remember(lane) { mutableIntStateOf(vm.cursor(lane).coerceAtMost(session.size)) }
    LaunchedEffect(session.size) {
        if (cursor > session.size) {
            cursor = session.size
            vm.setCursor(lane, cursor)
        }
    }
    // 撤销后强制同步光标：undoLast 把光标回退到操作前，
    // 本地 remember 光标不会自动跟随 vm.cursors，需监听撤销信号重新读取，
    // 这样被撤销的图才会重新出现在主页转盘中间供再次选择。
    val undoSignal by vm.undoSignal.collectAsState()
    LaunchedEffect(undoSignal) {
        if (undoSignal > 0) {
            cursor = vm.cursor(lane).coerceAtMost(session.size)
        }
    }
    // 换日期/相册/排序条件后从头开始，避免沿用旧光标导致新条件下看不到图；
    // 首次进入不重置，保留原来的断点续整进度。
    var lastFilter by remember { mutableStateOf(filter) }
    LaunchedEffect(filter) {
        if (filter != lastFilter) {
            lastFilter = filter
            cursor = 0
            vm.setCursor(lane, 0)
        }
    }

    val page = remember { Animatable(0f) }
    val vert = remember { Animatable(0f) }
    var pageVal by remember { mutableFloatStateOf(0f) }
    var vertVal by remember { mutableFloatStateOf(0f) }
    // 当前正在进行的收尾动画协程。新手势接管时取消它，
    // 配合 try/finally 统一复位，杜绝旧版 busy 标志因协程互相取消而永久卡死。
    var swipeJob by remember { mutableStateOf<Job?>(null) }
    // 轻点中间卡进入全屏看图；存 id 而不是 index，翻页/分类后仍能定位到同一张
    var viewingId by remember { mutableStateOf<Long?>(null) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var lastDragTime by remember { mutableLongStateOf(0L) }
    var velX by remember { mutableFloatStateOf(0f) }
    var velY by remember { mutableFloatStateOf(0f) }
    // 最近 ~130ms 的 (时刻, 横向位移) 采样：松手时用窗口平均速度判力度，
    // 避免单帧 dt 极小造成的速度尖峰把轻滑误判成中等甩。
    val velSamples = remember { mutableListOf<Pair<Long, Float>>() }

    // 惯性连翻期间展示的卡片：动画时 cursor 不动，靠这组卡连续位移，
    // 避免每张都改 cursor 触发重组 + 图片重载（那正是卡顿根源）。
    // slot 为相对起点的目标偏移（0,1,2... 左滑 / 0,-1,-2... 右滑）。
    var flingCards by remember { mutableStateOf<List<Pair<MediaItem, Int>>>(emptyList()) }
    // 本次横向滑动方向：-1 左滑推进 / +1 右滑回看。用于给"即将翻到的那张"置顶。
    var flingDir by remember { mutableIntStateOf(-1) }
    // 横向手势一旦判定就锁定，避免拖动中途轻微纵向分量导致画面跳回
    var horizontalLocked by remember { mutableStateOf(false) }
    // 本次手势锁定后绑定的动作（方向只负责触发，动作决定动画与数据方向）
    var lockedAction by remember { mutableStateOf<GestureAction?>(null) }
    val maxFling = 10   // 一次甩动最多跟手/惯性滑过的张数（同时铺卡数，兼顾低端机性能）

    // 统一复位所有手势瞬态。任何收尾路径（含被取消）都必须调用，
    // 保证下一次手势从干净状态开始——这是"连续重滑卡住"的根治点。
    // snapTo 是 suspend，故本函数也必须是 suspend，调用处需在协程中或再包一层 launch。
    suspend fun resetGesture() {
        dragX = 0f; dragY = 0f
        page.snapTo(0f); pageVal = 0f
        vert.snapTo(0f); vertVal = 0f
        flingCards = emptyList()
        horizontalLocked = false
        lockedAction = null
        velSamples.clear()
        lastDragTime = 0L
    }

    // 流水式收尾：松手后速度从最大值单调衰减到 0，先快后慢、平滑到位，绝不回弹。
    // 用 ease-out 曲线（前段冲得快、后段长尾缓缓贴合），像水流推过去后自然减速停下。
    // 滑得越多/甩得越用力，收尾时间略长；慢滑则短促，一张张翻。
    fun flowSpec(vx: Float, pages: Int): AnimationSpec<Float> {
        // 时长随张数平滑增长：多张滑过时从容、能看清每张掠过，单张短促利落。
        val base = 230 + pages * 42
        val duration = base.coerceAtMost(560)
        return tween(duration, easing = FlowEase)
    }

    // 无可用张数 / 未达阈值时平顺滑回原位（同样不回弹）
    fun flowBackSpec(): AnimationSpec<Float> = tween(150, easing = FlowEase)

    /**
     * 有效甩速（px/s）：取最近 140ms 窗口内的总位移 / 总时间。
     * 相比单帧瞬时速度，能滤掉"最后一帧 dt 极小"造成的尖峰——
     * 轻滑不会因为手抖一下就误触发中等甩。
     */
    fun effectiveVx(): Float {
        if (velSamples.size < 2) return abs(velX)
        val lastT = velSamples.last().first
        val cutoff = lastT - 140L
        var dx = 0f
        var firstT = lastT
        var n = 0
        for ((t, d) in velSamples) {
            if (t >= cutoff) { dx += d; if (n == 0) firstT = t; n++ }
        }
        val dt = (lastT - firstT).coerceAtLeast(16L)
        return abs(dx) * 1000f / dt
    }

    // 飞出的卡：独立覆盖层，每个实例自带动画状态，播完自动移除
    val flyers = remember { mutableStateListOf<Flyer>() }
    // 金粉爆裂：最多 3 份并发
    val bursts = remember { mutableStateListOf<ShardBurst>() }
    // 功德+1：多条独立叠加
    val merits = remember { mutableStateListOf<MeritItem>() }
    var seq by remember { mutableLongStateOf(0L) }
    var lastBurstAt by remember { mutableLongStateOf(0L) }

    fun spawnBurst(effect: Int) {
        val base = when (effect) {
            0 -> 18      // 火箭升空：少量金粉点缀
            2 -> 56      // 金粉爆炸：大量金粉
            3 -> 12      // 缓速飞出：极少金粉
            else -> 0    // 图片飞出 / 功德+1：无碎片，保证特效差异
        }
        if (base == 0) return
        val now = android.os.SystemClock.elapsedRealtime()
        val rapid = now - lastBurstAt < 900L
        lastBurstAt = now
        val count = if (rapid) (base * 1.25f).toInt() else base
        seq += 1
        // 金粉爆炸：等图片先缩成一个点，再开始炸开
        bursts.add(ShardBurst(seq, count, effect, if (effect == 2) 170 else 0))
        while (bursts.size > 3) bursts.removeAt(0)
    }

    val canSwipe = configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    // 左右槽各从 cursor±1 起，跳过已删（回收箱）的图，补上最近一张还在的图。
    // 这样删掉相邻那张后，该侧不会空着、也不会把删掉的图摆回来，而是接着显示再往外的那张。
    // 注意只在 session 边界内查找，越界（第一张的左边 / 最后一张的右边）仍留空。
    fun neighborAt(start: Int, step: Int): MediaItem? {
        var i = start
        while (i in session.indices) {
            val item = session[i]
            if (vm.bucketOf(item.id) != Bucket.TRASH) return item
            i += step
        }
        return null
    }
    val prev = neighborAt(cursor - 1, -1)
    val cur = session.getOrNull(cursor)
    val next = neighborAt(cursor + 1, 1)
    bucketsSize
    allSize

    fun advance(action: SwipeAction) {
        val item = session.getOrNull(cursor) ?: return
        // 删除/待定是明确的重新分类意图：即便这张图之前是 KEPT/PENDING（回看翻页后），
        // 也要真正改分类，否则飞出动画播了但角标数字不变。仅跳过已在回收箱的重复删除。
        val prev = vm.bucketOf(item.id)
        if (prev == Bucket.UNREVIEWED || (action != SwipeAction.KEEP && prev != Bucket.TRASH)) {
            vm.swipe(item, action, lane, cursor)
        }
        // 前进时跳过已删除（回收箱）的图，只停在未删除的图片上
        var target = cursor + 1
        while (target < session.size && vm.bucketOf(session[target].id) == Bucket.TRASH) target++
        cursor = target.coerceAtMost(session.size)
        vm.setCursor(lane, cursor)
    }

    fun goBack() {
        if (cursor <= 0) return
        // 回看同样跳过回收箱里的图，回到最近一张未删除的图片
        var target = cursor - 1
        while (target >= 0 && vm.bucketOf(session[target].id) == Bucket.TRASH) target--
        if (target >= 0) {
            cursor = target
            vm.setCursor(lane, cursor)
        }
    }

    /** 完成态（光标走到末尾）时，找第一张/最后一张未删除的图用于回看 */
    fun firstAliveIndex(): Int {
        for (i in session.indices) {
            if (vm.bucketOf(session[i].id) != Bucket.TRASH) return i
        }
        return -1
    }

    fun lastAliveIndex(): Int {
        for (i in session.indices.reversed()) {
            if (vm.bucketOf(session[i].id) != Bucket.TRASH) return i
        }
        return -1
    }

    fun jumpTo(index: Int) {
        cursor = index.coerceIn(0, session.size)
        vm.setCursor(lane, cursor)
    }

    /**
     * 动作决定画面方向：回看=往回翻(dir=+1)，其余=往前翻(dir=-1)。
     * 方向手势只负责触发哪个动作，动画与数据方向始终由动作本身决定，不会中途反转。
     */
    fun dirFor(action: GestureAction): Int = if (action == GestureAction.REVIEW) 1 else -1

    /**
     * 纵向单张动作：根据自定义映射处理当前图并前进。
     * 返回 true 表示已处理（含回看），false 表示这个方向没绑定有效动作。
     */
    suspend fun applyVertical(action: GestureAction) {
        if (action == GestureAction.REVIEW) {
            // 纵向绑了回看：退回上一张（不改变分类），动画走右滑回看的手感
            goBack()
            page.snapTo(1f); pageVal = 1f
            page.animateTo(0f, tween(180, easing = FastOutSlowInEasing)) { pageVal = value }
            return
        }
        val item = session.getOrNull(cursor) ?: return
        val swipeAction = when (action) {
            GestureAction.KEEP -> SwipeAction.KEEP
            GestureAction.TRASH -> SwipeAction.TRASH
            GestureAction.PENDING -> SwipeAction.PENDING
            GestureAction.REVIEW -> return
        }
        if (action == GestureAction.TRASH) {
            // 删除：飞出卡交给独立覆盖层
            seq += 1
            flyers.add(Flyer(seq, item, deleteEffect))
            spawnBurst(deleteEffect)
            if (deleteEffect == 4) {
                seq += 1
                merits.add(MeritItem(seq, ((seq % 3) - 1) * 58f))
                while (merits.size > 8) merits.removeAt(0)
            }
            page.animateTo(1f, tween(140, easing = FastOutSlowInEasing)) { pageVal = value }
        } else if (action == GestureAction.PENDING) {
            vert.animateTo(cardStep * 1.3f, tween(130, easing = FastOutSlowInEasing)) { vertVal = value }
        } else {
            page.animateTo(1f, tween(140, easing = FastOutSlowInEasing)) { pageVal = value }
        }
        advance(swipeAction)
    }

    /** 横向批量动作的提交：根据映射决定保留 / 回看 / 删除 / 待定 */
    fun commitHorizontal(ids: List<Long>, action: GestureAction, picked: List<Int>) {
        when (action) {
            GestureAction.REVIEW -> vm.revertKeepRange(ids, lane, picked.last())
            GestureAction.KEEP -> vm.swipeBatch(ids, SwipeAction.KEEP, lane, cursor, picked.last())
            GestureAction.TRASH -> vm.swipeBatch(ids, SwipeAction.TRASH, lane, cursor, picked.last())
            GestureAction.PENDING -> vm.swipeBatch(ids, SwipeAction.PENDING, lane, cursor, picked.last())
        }
    }

    /**
     * 拖动开始判定为横向时，一次性铺开滑动方向上要用的卡（跳过回收箱）。
     * 之后跟手阶段只改 pageVal（graphicsLayer 实时读取），不重组、不重载图片。
     * slot 相对当前 cursor：当前卡 0，左滑方向 +1/+2...，右滑方向 -1/-2...，反方向留 1 张供小幅回让。
     */
    fun prepareFling(dir: Int) {
        flingDir = dir
        val cards = mutableListOf<Pair<MediaItem, Int>>()
        session.getOrNull(cursor)?.let { cards += it to 0 }
        // 反方向留一张，手指小幅回让时不至于空白。
        // 注意：反方向是 cursor + dir（左滑 dir=-1 → cursor-1；右滑 dir=+1 → cursor+1），
        // 若写成 cursor - dir 会与滑动方向第一张重复，造成 key 冲突、重组崩溃卡死。
        val back = cursor + dir
        if (back in session.indices && vm.bucketOf(session[back].id) != Bucket.TRASH) {
            session.getOrNull(back)?.let { cards += it to dir }
        }
        // 滑动方向铺 maxFling 张（跳过 trash）。
        // dir=-1(左滑)推进 → index 增大(step=-dir=+1)；dir=+1(右滑)回看 → index 减小。
        var idx = cursor
        var n = 0
        while (n < maxFling) {
            idx -= dir
            if (idx !in session.indices) break
            if (vm.bucketOf(session[idx].id) == Bucket.TRASH) continue
            n++
            cards += session[idx] to (-dir * n)
        }
        flingCards = cards
    }

    /**
     * 甩动收尾：拖动阶段画面已跟手滑到 pageVal（相对旧 cursor 的张数，带小数）。
     * 这里叠加惯性、吸附到整数张，弹性收尾后一次性批量提交数据（只写一次盘）。
     * dir: -1 左滑(推进/保留)  1 右滑(回看)
     */
    suspend fun flingHorizontal(dir: Int, vx: Float, action: GestureAction) {
        // 有效速度仅用于收尾动画手感，不再作为档位判定——速度判定太容易和轻滑撞上。
        val speed = effectiveVx()
        // 改为「长滑」判定：看手指实际拖过的距离（跟手翻过的张数 abs(pageVal)），与速度无关。
        //   拖动 < 0.5 张  → 轻滑，只翻 1 张
        //   拖动 ≥ 0.5 张  → 长滑，一次翻 10 张
        // 0.5 张≈半张卡片宽度，手指划小半屏即可达到；2.5 张太长物理上划不到，故降到半张。
        val dragged = abs(pageVal)
        val heavy = dragged >= 0.5f
        // 方向侧实际铺出的可用张数
        val avail = flingCards.count { (_, slot) -> if (dir < 0) slot > 0 else slot < 0 }
        if (avail == 0) {
            flingCards = emptyList(); horizontalLocked = false; velSamples.clear()
            page.snapTo(pageVal)
            page.animateTo(0f, flowBackSpec()) { pageVal = value }
            return
        }
        // 轻滑=1 张、长滑=10 张，受可用张数限制。档位由拖动距离决定，末帧手速不再影响。
        val steps = (if (heavy) 10 else 1).coerceIn(1, avail)

        // 收集实际要处理的 index（跳过 trash），与 prepareFling 顺序一致。
        // dir=-1(左滑)推进 index 增大 → i -= dir；dir=+1(右滑)回看 index 减小。
        val picked = mutableListOf<Int>()
        var i = cursor
        while (picked.size < steps) {
            i -= dir
            if (i !in session.indices) break
            if (vm.bucketOf(session[i].id) == Bucket.TRASH) continue
            picked += i
        }
        val moved = picked.size
        if (moved == 0) {
            flingCards = emptyList(); horizontalLocked = false; velSamples.clear()
            page.snapTo(pageVal)
            page.animateTo(0f, flowBackSpec()) { pageVal = value }
            return
        }
        val target = (if (dir < 0) moved else -moved).toFloat()

        // 从当前跟手位置流水收尾：先快后慢、单调到位，不回弹
        page.snapTo(pageVal)
        page.animateTo(target, flowSpec(speed, moved)) { pageVal = value }

        // 一次性提交：按绑定的动作处理划过的这些张（保留/回看/删除/待定只写一次盘）
        val ids = picked.mapNotNull { session.getOrNull(it)?.id }
        commitHorizontal(ids, action, picked)
        cursor = picked.last()
        page.snapTo(0f); pageVal = 0f
        vert.snapTo(0f); vertVal = 0f
        flingCards = emptyList()
        horizontalLocked = false
        velSamples.clear()   // 本次甩动结束，清空速度采样，避免影响下次
    }

    // 顶部栏提到最上层：手势 Box 是 fillMaxSize 会盖住 banner，
    // 导致撤销/筛选/刷新等按钮点击被手势层吞掉。zIndex 保证按钮优先命中。
    Box(modifier = Modifier.zIndex(10f)) { banner() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(cur?.id, viewingId) {
                // 轻点中间卡：全屏看大图（拖动时点击检测自动取消，不影响滑动）
                detectTapGestures(onTap = {
                    if (viewingId == null) cur?.let { viewingId = it.id }
                })
            }
            .pointerInput(canSwipe, session.size, cursor, viewingId != null,
                gestureLeft, gestureRight, gestureUp, gestureDown) {
                if (viewingId != null) return@pointerInput
                detectDragGestures(
                    onDragStart = {
                        // 新手势开始：若上一次收尾动画还在跑，取消它并复位。
                        // 这样连续快速甩动时，每一次手势都能立即接管，不会卡住。
                        swipeJob?.cancel()
                        swipeJob = null
                        scope.launch { resetGesture() }
                    },
                    onDrag = { change, amount ->
                        if (!canSwipe) return@detectDragGestures
                        change.consume()
                        val now = change.uptimeMillis
                        if (lastDragTime > 0L) {
                            val dt = (now - lastDragTime).coerceAtLeast(1L)
                            velX = amount.x * 1000f / dt
                            velY = amount.y * 1000f / dt
                        }
                        lastDragTime = now
                        // 记录横向位移采样，剔除 200ms 之前的旧样本
                        velSamples.add(now to amount.x)
                        while (velSamples.isNotEmpty() && now - velSamples.first().first > 200L) {
                            velSamples.removeAt(0)
                        }
                        dragX += amount.x
                        dragY += amount.y
                        if (abs(dragX) > abs(dragY)) {
                            // 首次判定为横向：按物理方向查出绑定的动作，锁定并铺卡。
                            // 之后跟手阶段只改 pageVal，动作和方向都不再变，避免中途反转。
                            if (lockedAction == null) {
                                horizontalLocked = true
                                val a = if (dragX < 0) gestureLeft else gestureRight
                                lockedAction = a
                                prepareFling(dirFor(a))
                            }
                            // 画面方向由动作决定：前进类朝正向、回看朝反向；幅度跟手
                            val magnitude = (abs(dragX) / cardStep).coerceIn(0f, maxFling.toFloat())
                            pageVal = (if (dirFor(lockedAction!!) < 0) magnitude else -magnitude)
                            vertVal = 0f
                        } else if (!horizontalLocked) {
                            // 纵向：上/下查绑定动作（首次锁定后保持，不再随中途抖动换动作）
                            if (lockedAction == null) lockedAction = if (dragY < 0) gestureUp else gestureDown
                            vertVal = dragY.coerceIn(-cardStep * 1.4f, cardStep * 1.4f)
                            pageVal = 0f
                        }
                    },
                    onDragEnd = {
                        // 甩动快时进一步降低触发距离，轻扫即可切换
                        val speed = kotlin.math.hypot(velX, velY)
                        val threshold = if (speed > 900f) baseThreshold * 0.4f
                                        else if (speed > 450f) baseThreshold * 0.65f
                                        else baseThreshold
                        lastDragTime = 0L
                        // 每次收尾覆盖上一次：把旧协程记入 swipeJob，新协程开始时 cancel 它，
                        // 这样连续快速甩动不会出现两个协程争抢 Animatable。
                        val job = scope.launch {
                            try {
                                if (!canSwipe) return@launch
                                // 筛完一组后的完成态：左右滑可以回到未删除的图片回看
                                if (cursor >= session.size) {
                                    if (abs(dragX) > abs(dragY)) {
                                        if (dragX < -threshold) {
                                            val idx = firstAliveIndex()
                                            if (idx >= 0) {
                                                jumpTo(idx)
                                                page.snapTo(-1f); pageVal = -1f
                                                page.animateTo(0f, tween(180, easing = FastOutSlowInEasing)) { pageVal = value }
                                            }
                                        } else if (dragX > threshold) {
                                            val idx = lastAliveIndex()
                                            if (idx >= 0) {
                                                jumpTo(idx)
                                                page.snapTo(1f); pageVal = 1f
                                                page.animateTo(0f, tween(180, easing = FastOutSlowInEasing)) { pageVal = value }
                                            }
                                        }
                                    }
                                    return@launch
                                }
                                // 按锁定的方向/动作收尾：横向走批量 fling，纵向走单张动作。
                                // 动作在 onDrag 首次判定时就已锁定，这里不再重新判方向，避免中途反转。
                                val act = lockedAction
                                // 主轴位移是否达到触发距离（未达标就只弹回，不执行分类）
                                val travel = if (horizontalLocked) abs(dragX) else abs(dragY)
                                when {
                                    act == null || travel <= threshold -> {
                                        // 位移太小没锁方向或没滑够：直接弹回原位
                                        if (horizontalLocked) {
                                            page.snapTo(pageVal)
                                            page.animateTo(0f, flowBackSpec()) { pageVal = value }
                                        } else {
                                            page.animateTo(0f, tween(100, easing = FastOutSlowInEasing)) { pageVal = value }
                                            vert.animateTo(0f, tween(100, easing = FastOutSlowInEasing)) { vertVal = value }
                                        }
                                    }
                                    horizontalLocked -> {
                                        // 横向：只按锁定的动作决定画面方向；距离是否够由触发阶段保证
                                        if (!flingCards.any { it.second != 0 }) {
                                            prepareFling(dirFor(act))
                                        }
                                        flingHorizontal(dirFor(act), velX, act)
                                    }
                                    else -> {
                                        // 纵向单张动作：保留/删除/待定处理当前图并前进，回看退回上一张
                                        applyVertical(act)
                                    }
                                }
                            } finally {
                                // 被新手势 cancel 时 isActive=false，复位交给接管者 onDragStart，
                                // 避免旧协程迟到的 resetGesture 破坏新接管手势的跟手位移。
                                // 正常结束时 isActive=true，自己复位并清空引用。
                                val cancelled = currentCoroutineContext()[Job]?.isCancelled ?: false
                                if (!cancelled) {
                                    swipeJob = null
                                    resetGesture()
                                }
                            }
                        }
                        swipeJob = job
                    },
                    onDragCancel = {
                        // 手势被系统打断：复位到干净状态，保证下一次可用
                        swipeJob?.cancel()
                        swipeJob = null
                        scope.launch { resetGesture() }
                    }
                )
            }
    ) {
        if (flingCards.isNotEmpty()) {
            // 惯性连翻：整组卡一次铺开，靠 pageVal 连续位移，动画期间不重组、不重载图片
            flingCards.forEach { (item, slot) ->
                // 单张滑动时「即将翻到的那张」= 滑动方向紧邻的一张(slot=±1)，层级最高(0)；
                // 当前卡(-1)、其余方向卡(-2)、反方向回让卡(-3) 依次降低。
                // 全部 ≤0，不盖住删除特效覆盖层；静止三图用默认值 0，靠绘制顺序 cur 居中在上。
                val zBase = when {
                    slot == 0 -> -1f
                    slot * flingDir < 0 && kotlin.math.abs(slot) == 1 -> 0f
                    slot * flingDir < 0 -> -2f
                    else -> -3f
                }
                // key 只用 item.id，不带角色前缀。这样同一张图无论处于
                // prev/cur/next 还是跟手的某个 slot，key 都一致，切模式/收尾后
                // Compose 复用同一实例，不重建、不重载图片、不闪黑。
                key(item.id) {
                    CarouselCard(
                        item = item, slot = slot, pageProvider = { pageVal }, vertProvider = { vertVal },
                        cardStepPx = cardStep, isCenter = slot == 0, centerLiftPx = centerLiftPx,
                        videoAutoPlay = false, onRequestLandscape = {}, zOrder = zBase
                    )
                }
            }
        } else if (cur == null) {
            CarouselEmpty(onFilter = { vm.notify("可以点右上角筛选换个条件") })
            return@Box
        } else {
            prev?.let { item ->
                key(item.id) {
                    CarouselCard(
                        item = item, slot = -1, pageProvider = { pageVal }, vertProvider = { vertVal },
                        cardStepPx = cardStep, isCenter = false, centerLiftPx = centerLiftPx,
                        videoAutoPlay = false, onRequestLandscape = {}
                    )
                }
            }
            next?.let { item ->
                key(item.id) {
                    CarouselCard(
                        item = item, slot = 1, pageProvider = { pageVal }, vertProvider = { vertVal },
                        cardStepPx = cardStep, isCenter = false, centerLiftPx = centerLiftPx,
                        videoAutoPlay = false, onRequestLandscape = {}
                    )
                }
            }
            key(cur.id) {
                CarouselCard(
                    item = cur, slot = 0, pageProvider = { pageVal }, vertProvider = { vertVal },
                    cardStepPx = cardStep, isCenter = true, centerLiftPx = centerLiftPx,
                    videoAutoPlay = videoAutoPlay, onRequestLandscape = { onRequestLandscape(cur) }
                )
            }
        }

        // 飞出的卡 + 火箭：完全独立的层，不读取 page/flight 之外的任何会话状态
        flyers.forEach { flyer ->
            key("flyer_${flyer.id}") {
                FlyingOverlay(
                    item = flyer.item,
                    effect = flyer.effect,
                    rocketModel = rocketModel,
                    centerLiftPx = centerLiftPx,
                    flightPx = flightPx,
                    onDone = { flyers.removeAll { it.id == flyer.id } }
                )
            }
        }
        // 金粉
        bursts.forEach { burst ->
            key("burst_${burst.id}") {
                GoldShardBurst(
                    count = burst.count,
                    seed = burst.id,
                    effect = burst.effect,
                    centerLiftPx = centerLiftPx,
                    startDelay = burst.startDelay,
                    modifier = Modifier.fillMaxSize(),
                    onDone = { bursts.removeAll { it.id == burst.id } }
                )
            }
        }
        // 功德+1（多条叠加）
        merits.forEach { m ->
            key("merit_${m.id}") {
                MeritPopup(
                    offsetDp = m.offsetDp,
                    text = meritText,
                    onDone = { merits.removeAll { it.id == m.id } }
                )
            }
        }
    }

    // 全屏看图：zIndex 高于顶部 banner，放大时不受转盘手势影响
    val viewerItems = session.filter { vm.bucketOf(it.id) != Bucket.TRASH }
    val viewerIndex = viewingId?.let { id -> viewerItems.indexOfFirst { it.id == id } } ?: -1
    if (viewingId != null && viewerIndex < 0) {
        LaunchedEffect(viewingId) { viewingId = null }
    }
    androidx.activity.compose.BackHandler(viewingId != null) { viewingId = null }
    if (viewerIndex >= 0) {
        Box(modifier = Modifier.fillMaxSize().zIndex(50f)) {
            MediaViewer(
                items = viewerItems,
                initialIndex = viewerIndex,
                videoAutoPlay = videoAutoPlay,
                onClose = { page ->
                    // 回到小图时停在刚才看的最后一张，而不是最初点开的那张
                    viewerItems.getOrNull(page)?.let { target ->
                        val idx = session.indexOfFirst { it.id == target.id }
                        if (idx >= 0) jumpTo(idx)
                    }
                    viewingId = null
                },
                onRequestLandscape = onRequestLandscape
            )
        }
    }
}

/**
 * 流水缓动：ease-out cubic（1-(1-t)^3）。
 * 起步平滑、随后单调衰减到 0，全程不越界、不回弹——像水流推过后自然减速停住。
 * 相比 quint，起步不那么突兀，多张连续掠过时更丝滑。
 * fraction 是时间进度，返回的是位移比例。
 */
private val FlowEase = Easing { f ->
    val u = 1f - f
    1f - u * u * u
}

private data class Flyer(val id: Long, val item: MediaItem, val effect: Int)
private data class ShardBurst(val id: Long, val count: Int, val effect: Int, val startDelay: Int = 0)
private data class MeritItem(val id: Long, val offsetDp: Float)

/** 普通卡片：只受左右/上下翻页驱动，与删除特效完全解耦 */
@Composable
private fun CarouselCard(
    item: MediaItem,
    slot: Int,
    pageProvider: () -> Float,
    vertProvider: () -> Float,
    cardStepPx: Float,
    isCenter: Boolean,
    videoAutoPlay: Boolean,
    onRequestLandscape: () -> Unit,
    centerLiftPx: Float = 0f,
    zOrder: Float = 0f
) {
    val context = LocalContext.current
    val thumbVersion by ThumbnailCache.version.collectAsState()
    val stillModel = remember(item, thumbVersion) {
        if (item.isVideo) (ThumbnailCache.get(item) ?: item.uri) else item.uri
    }
    val imageLoader = remember { ThumbnailCache.imageLoader(context) }
    var playing by remember { mutableStateOf(false) }
    LaunchedEffect(item.id, videoAutoPlay, isCenter) {
        playing = isCenter && item.isVideo && videoAutoPlay
    }

    val cardW = 0.74f
    Box(
        modifier = Modifier
            .fillMaxSize()
            // 层级全部 ≤0：即将翻到的卡(slot=±1)最高，当前卡次之，其余更低；
            // 保证单张滑动全程目标卡压在当前卡之上，且不会盖住删除特效(zIndex 默认0、后绘制)。
            .zIndex(zOrder)
            .graphicsLayer {
                val p = pageProvider()
                // slot 为相对当前位置的偏移：0 居中，±1/±2... 依次排列。
                // baseX = slot - p：p 从 0 连续增到 moved 时，slot=moved 的卡滑到正中。
                val baseX = slot.toFloat() - p
                translationX = baseX * cardStepPx
                translationY = (if (slot == 0) vertProvider() else 0f) - centerLiftPx
                rotationZ = 0f
                val dist = abs(baseX).coerceAtMost(1.3f)
                val s = 1f - dist * 0.14f
                scaleX = s
                scaleY = s
                // 卡片恒为不透明：滑动到一半时下一张直接盖过来，
                // 不再半透明叠加出重影（原 alpha=1-dist*0.26 会在中途把两张都变淡）。
                alpha = 1f
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(cardW)
                .height(MAX_H)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF141414))
        ) {
            if (isCenter && item.isVideo && playing) {
                VideoPlayer(
                    item = item,
                    autoPlay = true,
                    showLandscapeButton = item.isLandscapeVideo,
                    onRequestLandscape = onRequestLandscape
                )
            } else {
                AsyncImage(
                    model = stillModel,
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Fit,
                    imageLoader = imageLoader,
                    modifier = Modifier.fillMaxSize()
                )
                if (item.isVideo) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(52.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x99000000)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                }
            }
            if (isCenter) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .background(Color(0x99000000))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Column {
                        Text(Format.dateTime(item.timeMs), color = Color.White, fontSize = 13.sp)
                        Spacer(Modifier.height(3.dp))
                        val bits = mutableListOf<String>()
                        Format.location(item)?.let { bits.add(it) }
                        bits.add(Format.size(item.sizeBytes))
                        if (item.isVideo && item.durationMs > 0) bits.add(Format.duration(item.durationMs))
                        Text(bits.joinToString(" · "), color = Color(0xDDFFFFFF), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

/** 卡片高度（dp） */
private val MAX_H = 500.dp

/**
 * 删除时飞出的那张卡：独立实例、独立动画、播完移除。
 * 五种特效各自有明显不同的运动轨迹：
 * 0 火箭升空（火箭 + 少量金粉）/ 1 图片飞出 / 2 金粉爆炸 / 3 缓速飞出 / 4 功德+1
 */
@Composable
private fun FlyingOverlay(
    item: MediaItem,
    effect: Int,
    rocketModel: Any,
    centerLiftPx: Float,
    flightPx: Float,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val progress = remember { Animatable(0f) }
    var p by remember { mutableFloatStateOf(0f) }
    val duration = when (effect) {
        1 -> 260       // 图片飞出：干脆利落
        2 -> 360       // 金粉爆炸：前 170ms 快速缩成一个点，随后炸开
        3 -> 450       // 缓速飞出：先慢后快
        4 -> 220       // 功德+1：原地淡出
        else -> 380    // 火箭升空
    }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(duration, easing = LinearEasing)) { p = value }
        onDone()
    }

    val stillModel = remember(item) {
        if (item.isVideo) (ThumbnailCache.get(item) ?: item.uri) else item.uri
    }
    val imageLoader = remember { ThumbnailCache.imageLoader(context) }

    // 图片卡与火箭必须完全分离：
    // 旧版把 RocketFly 放进这个带 alpha/scale 动画的 Box 里，
    // 图片缩小淡出时父级 alpha→0、scale→0.06，把火箭一起变成透明小点，火箭永远看不见。
    // 现在父 Box 只做定位容器、绝不设置 alpha/scale；火箭作为独立兄弟层自己控制显隐。
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val f = p
                    when (effect) {
                        1 -> { // 斜向右上加速飞出 + 旋转
                            val a = f * f
                            translationX = a * 950f
                            translationY = -a * 1150f - centerLiftPx
                            rotationZ = a * 40f
                            alpha = (1f - a).coerceIn(0f, 1f)
                        }
                        2 -> { // 金粉爆炸：前 170ms 快速缩成一个点，点停留后消失，金粉同时炸开
                            val shrink = (f / (170f / 360f)).coerceIn(0f, 1f)
                            // easeIn：先慢后猛地收拢，形成"缩成一个点"的观感
                            val eased = shrink * shrink * shrink
                            val s = 1f - eased * 0.985f
                            scaleX = s
                            scaleY = s
                            alpha = if (f < 0.47f) 1f else ((1f - f) / 0.53f).coerceIn(0f, 1f)
                            translationY = -centerLiftPx
                        }
                        3 -> { // 笔直向上，先慢后快（三次曲线）
                            val a = f * f * f
                            translationY = -a * 1700f - centerLiftPx
                            alpha = (1f - a).coerceIn(0f, 1f)
                        }
                        4 -> { // 功德+1：原地淡出微缩
                            alpha = (1f - f * 1.5f).coerceIn(0f, 1f)
                            scaleX = 1f - f * 0.14f
                            scaleY = 1f - f * 0.14f
                            translationY = -centerLiftPx
                        }
                        else -> { // 火箭升空：图片原地缩小化身为火箭，不跟着一起飞
                            val shrink = (f / 0.30f).coerceIn(0f, 1f)
                            val s = 1f - shrink * 0.94f
                            scaleX = s
                            scaleY = s
                            alpha = (1f - shrink).coerceIn(0f, 1f)
                            translationY = -centerLiftPx
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            // 飞出的只有图片本身：不加 clip / background，
            // 否则圆角深色卡片边框会跟着图片一起飞走，用户要的是"只有图片消失"。
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.74f)
                    .height(MAX_H)
            ) {
                AsyncImage(
                    model = stillModel,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    imageLoader = imageLoader,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        // 火箭：独立兄弟层，不继承图片卡的 alpha/scale，自己控制飞行与显隐
        if (effect == 0) {
            RocketFly(
                model = rocketModel,
                progressProvider = { p },
                flightPx = flightPx,
                centerLiftPx = centerLiftPx,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun CarouselEmpty(onFilter: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("✓", color = C.Keep, fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Text("这一组都整理完了", color = C.Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Text("可以换个筛选条件继续", color = C.Ink3, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            Text("左右滑动可回看未删除的图片", color = C.Ink3, fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .clickable { onFilter() }
                    .background(C.KeepBg, RoundedCornerShape(10.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text("查看筛选", color = C.Keep, fontSize = 13.sp)
            }
        }
    }
}

/**
 * 删除火箭：箭头笔直朝上，先慢后快加速升空（自带尾焰抖动动画）。
 * 内置素材本身是斜 45°，整体旋转 -45° 让箭头指正上方、尾焰在正下方。
 */
@Composable
fun RocketFly(
    model: Any,
    progressProvider: () -> Float,
    flightPx: Float,
    centerLiftPx: Float = 0f,
    modifier: Modifier = Modifier
) {
    val flame by rememberInfiniteTransition(label = "flame").animateFloat(
        initialValue = 0.72f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(45, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "flameScale"
    )

    Box(
        modifier = modifier.graphicsLayer {
            val p = progressProvider().coerceIn(0f, 1f)
            // 火箭全程 alpha=1（绝不出现延迟淡入），前 12% 原地放大接住缩小的图片，随后加速升空
            // 二次曲线先慢后快，380ms 内飞行轨迹清晰可见
            val launch = ((p - 0.12f) / 0.88f).coerceIn(0f, 1f)
            val accel = launch * launch
            translationX = 0f
            translationY = -accel * flightPx - centerLiftPx
            // 火箭从 0.5 放大到 1，正好接住缩小的图片，形成"图片变成火箭"
            val pop = if (p < 0.28f) 0.5f + (p / 0.28f) * 0.5f else 1f
            val s = pop * (0.95f + accel * 0.14f)
            scaleX = s
            scaleY = s
            alpha = if (p > 0.90f) ((1f - p) / 0.10f).coerceIn(0f, 1f) else 1f
            rotationZ = 0f
        },
        contentAlignment = Alignment.Center
    ) {
        Box(modifier = Modifier.size(196.dp), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = 22.dp)
                    .size(width = (26f * flame).dp, height = (56f * flame).dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFFFFF8D0), Color(0xFFFFC020), Color(0x00FF6A00))
                        )
                    )
            )
            if (model is Int) {
                Image(
                    painter = painterResource(model),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(150.dp).graphicsLayer { rotationZ = -45f }
                )
            } else {
                AsyncImage(
                    model = model,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(150.dp).graphicsLayer { rotationZ = -45f }
                )
            }
        }
    }
}

/**
 * 金粉爆裂：细密、高亮、带光晕和高频闪烁的金色粉尘。
 * 金粉爆炸（effect=2）数量多、范围大；其余特效少量点缀。
 */
@Composable
fun GoldShardBurst(
    count: Int,
    seed: Long,
    effect: Int,
    centerLiftPx: Float = 0f,
    startDelay: Int = 0,   // 金粉爆炸：等图片先缩成一个点再开始
    modifier: Modifier = Modifier,
    onDone: () -> Unit
) {
    val progress = remember { Animatable(0f) }
    var started by remember { mutableStateOf(false) }
    val life = if (effect == 2) 950 else 700            // 时长加快一倍
    LaunchedEffect(seed) {
        if (startDelay > 0) delay(startDelay.toLong())
        started = true
        progress.animateTo(1f, tween(life, easing = LinearEasing))
        onDone()
    }
    val shards = remember(count, seed, effect) {
        val rnd = Random(seed)
        val golds = listOf(
            Color(0xFFFFFDE7), Color(0xFFFFF59D), Color(0xFFFFE082),
            Color(0xFFFFD54F), Color(0xFFFFC107), Color(0xFFFFB300)
        )
        // speed 改为屏幕比例系数：金粉按屏幕宽高扩散到满屏，而非固定在中心一小块
        val spread = if (effect == 2) 1.15f else 0.55f
        List(count) {
            Shard(
                angle = rnd.nextFloat() * 2f * PI.toFloat(),
                speed = (0.45f + rnd.nextFloat() * 0.8f) * spread,
                size = 1.8f + rnd.nextFloat() * 4.2f,          // 细粉
                phase = rnd.nextFloat() * 6.28f,
                color = golds[rnd.nextInt(golds.size)]
            )
        }
    }
    Canvas(modifier = modifier.graphicsLayer {
        alpha = if (!started) 0f
                else if (progress.value < 0.70f) 1f
                else ((1f - progress.value) / 0.30f).coerceIn(0f, 1f)
    }) {
        val cx = size.width / 2f
        val cy = size.height / 2f - centerLiftPx
        val t = progress.value
        // easeOut：前期快速铺开，后期减速漂浮，观感更轻盈
        val reach = 1f - (1f - t) * (1f - t)
        // 爆开瞬间的柔光
        if (t < 0.22f) {
            val k = t / 0.22f
            drawCircle(
                color = Color(0xFFFFE082).copy(alpha = (1f - k) * 0.38f),
                radius = 20f + k * 150f,
                center = Offset(cx, cy)
            )
        }
        shards.forEachIndexed { index, sh ->
            // 按屏幕宽高计算落点，横向到边、纵向到顶/底，实现满屏纷飞
            val px = cx + cos(sh.angle) * sh.speed * size.width * 0.62f * reach
            val py = cy + sin(sh.angle) * sh.speed * size.height * 0.62f * reach + 46f * t * t
            // 高频闪烁：金光闪闪
            val twinkle = 0.22f + 0.78f * abs(sin(t * 22f + sh.phase + index * 0.37f))
            drawCircle(
                color = sh.color.copy(alpha = 0.16f * twinkle),
                radius = sh.size * 3.2f,
                center = Offset(px, py)
            )
            drawCircle(
                color = sh.color.copy(alpha = 0.85f * twinkle),
                radius = sh.size,
                center = Offset(px, py)
            )
            drawCircle(
                color = Color(0xFFFFFFFB).copy(alpha = 0.95f * twinkle),
                radius = sh.size * 0.45f,
                center = Offset(px, py)
            )
        }
    }
}

/** 功德+1：文字缩小版从卡片上方飘出，同时金色气泡如抖音点赞般连续上浮 */
@Composable
private fun MeritPopup(offsetDp: Float, text: String, onDone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    var p by remember { mutableFloatStateOf(0f) }
    val life = 900
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(life, easing = LinearEasing)) { p = value }
        onDone()
    }

    // 一批金色气泡：各自延迟冒出、横向摆动、上浮渐隐，模拟点赞连击
    val bubbles = remember(offsetDp) {
        val rnd = Random((offsetDp * 1000f).toLong() xor 0x5F3A7L)
        List(20) {
            MeritBubble(
                delay = rnd.nextFloat() * 0.38f,          // 错峰冒出形成连续感
                angle = rnd.nextFloat() * 2f * PI.toFloat(), // 从文字向四周发散的方向
                reach = 90f + rnd.nextFloat() * 210f,     // 发散半径
                size = 6f + rnd.nextFloat() * 13f,        // 大小不一
                sway = (rnd.nextFloat() - 0.5f) * 30f,    // 轻微摆动
                phase = rnd.nextFloat() * 6.28f,
                tint = if (rnd.nextFloat() > 0.5f) Color(0xFFFFD54F) else Color(0xFFFFF3B0)
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 气泡层：以"功德 +1"文字为中心，向外径向发散
        val density = LocalDensity.current
        val textBasePx = with(density) { 168.dp.toPx() }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val ox = w / 2f
            val oy = textBasePx + with(density) { offsetDp.dp.toPx() }  // 与文字相同的基准高度
            bubbles.forEach { b ->
                val bp = ((p - b.delay) / (1f - b.delay)).coerceIn(0f, 1f)
                if (bp <= 0f) return@forEach
                val ease = 1f - (1f - bp) * (1f - bp)      // 快速向外散开后减速
                val sway = sin(b.phase + bp * 7f) * b.sway
                val px = ox + cos(b.angle) * b.reach * ease + sway
                val py = oy + sin(b.angle) * b.reach * ease - bp * 26f  // 发散同时轻微上飘
                val fade = if (bp < 0.10f) bp / 0.10f else ((1f - bp) / 0.90f).coerceIn(0f, 1f)
                val grow = 0.55f + bp * 0.55f
                val r = b.size * grow
                // 光晕 + 本体 + 白色高光芯
                drawCircle(color = b.tint.copy(alpha = 0.18f * fade), radius = r * 2.2f, center = Offset(px, py))
                drawCircle(color = b.tint.copy(alpha = 0.9f * fade), radius = r, center = Offset(px, py))
                drawCircle(color = Color(0xFFFFFFFB).copy(alpha = 0.85f * fade), radius = r * 0.4f, center = Offset(px - r * 0.25f, py - r * 0.25f))
            }
        }
        // 文字层：缩小 30%（34sp → 24sp）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = -p * 110f
                    val grow = (p / 0.22f).coerceAtMost(1f)
                    scaleX = 0.82f + grow * 0.18f
                    scaleY = 0.82f + grow * 0.18f
                    alpha = if (p < 0.12f) p / 0.12f else ((1f - p) / 0.88f).coerceIn(0f, 1f)
                },
            contentAlignment = Alignment.TopCenter
        ) {
            Text(
                text = text.ifBlank { "功德 +1" },
                color = Color(0xFFFFD54F),
                fontSize = 26.sp,
                fontFamily = FontFamily(Font(R.font.zcool_kuaile)),
                modifier = Modifier.offset(y = 168.dp + offsetDp.dp)
            )
        }
    }
}

private data class MeritBubble(
    val delay: Float,
    val angle: Float,
    val reach: Float,
    val size: Float,
    val sway: Float,
    val phase: Float,
    val tint: Color
)

private data class Shard(
    val angle: Float,
    val speed: Float,
    val size: Float,
    val phase: Float,
    val color: Color
)
