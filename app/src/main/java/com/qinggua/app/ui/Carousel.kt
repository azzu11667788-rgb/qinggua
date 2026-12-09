package com.qinggua.app.ui

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.qinggua.app.data.AppViewModel
import com.qinggua.app.data.Bucket
import com.qinggua.app.data.Lane
import com.qinggua.app.data.MediaItem
import com.qinggua.app.data.SwipeAction
import com.qinggua.app.util.Format
import com.qinggua.app.util.ThumbnailCache
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * 转盘式整理：三张同屏（中间大、左右各露半张），手势连续翻页。
 * - 左滑：推进到下一张，当前这张默认保留
 * - 右滑：回看上一张，不改变分类、不计数
 * - 上滑：删除（小火箭发射飞出 + 金色碎片）
 * - 下滑：待定
 * 单向推进：只有 UNREVIEWED 的项被分类，回看已处理项不会重复计数。
 */
@Composable
fun CarouselSession(
    vm: AppViewModel,
    lane: Lane,
    sensitivity: Float,
    videoAutoPlay: Boolean,
    rocketModel: Any,
    deleteEffect: Int,
    onRequestLandscape: (MediaItem) -> Unit,
    banner: @Composable () -> Unit
) {
    val all by vm.all.collectAsState()
    val buckets by vm.buckets.collectAsState()
    val filter by vm.filter.collectAsState()
    // 读取以订阅变化：分类后中间卡/进度即时刷新
    val allSize = all.size
    val bucketsSize = buckets.size

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val cardStep = screenPx * 0.62f
    val threshold = screenPx * sensitivity
    // 顶部 banner（入口栏+进度栏）约占 100dp，卡片在剩余空间居中会偏下；统一上移补偿
    val centerLiftPx = with(density) { 46.dp.toPx() }
    val scope = rememberCoroutineScope()

    // 本次会话的浏览列表：所有符合入口/筛选的项（含已分类），保证可回看
    val session = remember(all, lane, filter) {
        var list = all.filter { item ->
            val laneOk = when (lane) {
                Lane.PHOTO -> !item.isVideo
                Lane.VIDEO -> item.isVideo
                Lane.ALL -> true
            }
            val albumOk = filter.bucketName == null || item.bucketName == filter.bucketName
            val ymOk = filter.yearMonth == null || Format.month(item.timeMs) == filter.yearMonth
            laneOk && albumOk && ymOk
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

    val page = remember { Animatable(0f) }
    val vert = remember { Animatable(0f) }
    // 绘制真值：拖动时直接写（零重组，graphicsLayer 绘制阶段读取），动画时由 lambda 回写
    var pageVal by remember { mutableFloatStateOf(0f) }
    var vertVal by remember { mutableFloatStateOf(0f) }
    var busy by remember { mutableStateOf(false) }
    var flying by remember { mutableStateOf(false) }   // 删除：飞出的那张卡 + 火箭
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    // 删除动画进度：0→1 同时驱动旧卡飞出和火箭飞出；下一张并行滑入
    val flight = remember { Animatable(0f) }
    var flightVal by remember { mutableFloatStateOf(0f) }
    val flightPx = with(density) { configuration.screenHeightDp.dp.toPx() * 1.25f }

    // 金色碎片：固定最多 2 份并发。快速连删时新碎片数量略增，但槽位只轮转复用
    val bursts = remember { mutableStateListOf<ShardBurst>() }
    var burstSeq by remember { mutableLongStateOf(0L) }
    var lastBurstAt by remember { mutableLongStateOf(0L) }

    fun spawnBurst() {
        val now = android.os.SystemClock.elapsedRealtime()
        val rapid = now - lastBurstAt < 900L           // 900ms 内再次删除视为快速连删
        val count = if (rapid) 26 else 18              // 金光碎片，连删时略增
        lastBurstAt = now
        burstSeq += 1
        bursts.add(ShardBurst(burstSeq, count))
        while (bursts.size > 2) bursts.removeAt(0)     // 最多同时 2 份
    }

    val canSwipe = configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    val prev = session.getOrNull(cursor - 1)
    val cur = session.getOrNull(cursor)
    val next = session.getOrNull(cursor + 1)
    val remaining = session.count { vm.bucketOf(it.id) == Bucket.UNREVIEWED }
    val keptCount = session.count { vm.bucketOf(it.id) == Bucket.KEPT }
    bucketsSize

    fun advance(action: SwipeAction) {
        val item = session.getOrNull(cursor) ?: return
        if (vm.bucketOf(item.id) == Bucket.UNREVIEWED) {
            vm.swipe(item, action, lane, cursor)
        }
        cursor += 1
        vm.setCursor(lane, cursor)
    }

    fun goBack() {
        if (cursor <= 0) return
        cursor -= 1
        vm.setCursor(lane, cursor)
    }

    banner()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(canSwipe, session.size, cursor) {
                detectDragGestures(
                    onDrag = { change, amount ->
                        if (!canSwipe || busy || flying) return@detectDragGestures
                        change.consume()
                        dragX += amount.x
                        dragY += amount.y
                        if (abs(dragX) > abs(dragY)) {
                            pageVal = (-dragX / cardStep).coerceIn(-1.2f, 1.2f)
                        } else {
                            vertVal = dragY.coerceIn(-cardStep * 1.4f, cardStep * 1.4f)
                        }
                    },
                    onDragEnd = {
                        scope.launch {
                            if (!canSwipe || busy || flying) {
                                dragX = 0f; dragY = 0f
                                page.snapTo(0f); pageVal = 0f; vert.snapTo(0f); vertVal = 0f
                                return@launch
                            }
                            when {
                                abs(dragX) > abs(dragY) && dragX < -threshold -> {
                                    busy = true
                                    page.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) { pageVal = value }
                                    advance(SwipeAction.KEEP)
                                    page.snapTo(0f); pageVal = 0f
                                    busy = false
                                }
                                abs(dragX) > abs(dragY) && dragX > threshold -> {
                                    busy = true
                                    page.animateTo(-1f, tween(320, easing = FastOutSlowInEasing)) { pageVal = value }
                                    goBack()
                                    page.snapTo(0f); pageVal = 0f
                                    busy = false
                                }
                                abs(dragY) > abs(dragX) && dragY < -threshold -> {
                                    // 删除：碎片爆开 + 按所选特效飞出，下一张同步滑入，一气呵成
                                    busy = true
                                    flying = true
                                    spawnBurst()
                                    // 图片飞出类需要更长距离/时间；火箭/碎裂用较短时长
                                    val flyOut = deleteEffect == 1 || deleteEffect == 3
                                    val duration = if (flyOut) 760 else 620
                                    val flightJob = launch {
                                        flight.animateTo(1f, tween(duration, easing = FastOutSlowInEasing)) { flightVal = value }
                                    }
                                    page.animateTo(1f, tween(duration, easing = FastOutSlowInEasing)) { pageVal = value }
                                    flightJob.join()
                                    advance(SwipeAction.TRASH)
                                    page.snapTo(0f); pageVal = 0f
                                    flight.snapTo(0f); flightVal = 0f
                                    flying = false
                                    busy = false
                                }
                                abs(dragY) > abs(dragX) && dragY > threshold -> {
                                    busy = true
                                    vert.animateTo(cardStep * 1.3f, tween(280, easing = FastOutSlowInEasing)) { vertVal = value }
                                    advance(SwipeAction.PENDING)
                                    vert.snapTo(0f); vertVal = 0f
                                    busy = false
                                }
                                else -> {
                                    page.animateTo(0f, tween(240, easing = FastOutSlowInEasing)) { pageVal = value }
                                    vert.animateTo(0f, tween(240, easing = FastOutSlowInEasing)) { vertVal = value }
                                }
                            }
                            dragX = 0f; dragY = 0f
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            page.animateTo(0f, tween(200)) { pageVal = value }
                            vert.animateTo(0f, tween(200)) { vertVal = value }
                            dragX = 0f; dragY = 0f
                        }
                    }
                )
            }
    ) {
        if (cur == null) {
            CarouselEmpty(onFilter = { vm.notify("可以点右上角筛选换个条件") })
            return@Box
        }
        // 左右半露的卡（静帧）
        prev?.let { item ->
            key("p_${item.id}") {
                CarouselCard(
                    item = item, slot = -1, pageProvider = { pageVal }, vertProvider = { vertVal }, cardStepPx = cardStep,
                    isCenter = false, centerLiftPx = centerLiftPx,
                    videoAutoPlay = false, onRequestLandscape = {}
                )
            }
        }
        next?.let { item ->
            key("n_${item.id}") {
                CarouselCard(
                    item = item, slot = 1, pageProvider = { pageVal }, vertProvider = { vertVal }, cardStepPx = cardStep,
                    isCenter = false, centerLiftPx = centerLiftPx,
                    videoAutoPlay = false, onRequestLandscape = {}
                )
            }
        }
        key("c_${cur.id}") {
            CarouselCard(
                item = cur, slot = 0, pageProvider = { pageVal }, vertProvider = { vertVal }, cardStepPx = cardStep,
                isCenter = true, centerLiftPx = centerLiftPx,
                flightProvider = { flightVal }, flightDistancePx = flightPx, deleteEffect = deleteEffect,
                videoAutoPlay = videoAutoPlay, onRequestLandscape = { onRequestLandscape(cur) }
            )
        }

        // 火箭只在"火箭升空"特效显示；图片飞出/金色碎裂不显示火箭
        if (flying && deleteEffect == 0) RocketFly(
            model = rocketModel,
            progressProvider = { flightVal },
            flightPx = flightPx,
            centerLiftPx = centerLiftPx,
            modifier = Modifier.fillMaxSize()
        )
        // 金色碎片：每份独立播放 1.5 秒后自动移除，最多 2 份并发
        bursts.forEach { burst ->
            key("burst_${burst.id}") {
                GoldShardBurst(
                    count = burst.count,
                    seed = burst.id,
                    centerLiftPx = centerLiftPx,
                    modifier = Modifier.fillMaxSize(),
                    onDone = { bursts.removeAll { it.id == burst.id } }
                )
            }
        }
    }
}

/** 一份碎片爆炸：id 决定随机形态 */
private data class ShardBurst(val id: Long, val count: Int)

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
    flightProvider: () -> Float = { 0f },
    flightDistancePx: Float = 0f,
    deleteEffect: Int = 0,
    centerLiftPx: Float = 0f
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

    val cardW = 0.62f
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = pageProvider()
                val f = flightProvider()
                val baseX = when (slot) {
                    0 -> -p
                    1 -> 1f - p
                    else -> -1f - p
                }
                // 删除时中间卡按特效飞出；左右卡仍随 page 平移
                var flyX = 0f
                var flyY = 0f
                var flyRot = 0f
                var shrink = 1f
                var fade = 1f
                if (isCenter && f > 0f) {
                    when (deleteEffect) {
                        1 -> { // 图片飞出：斜向右上匀速飞出并旋转
                            val a = f * f
                            flyX = a * flightDistancePx * 1.3f
                            flyY = -a * flightDistancePx * 1.5f
                            flyRot = f * 26f
                            fade = (1f - f).coerceIn(0f, 1f)
                        }
                        2 -> { // 金色碎裂：原地快速缩小淡出，交给碎片接管
                            shrink = 1f - f * 0.85f
                            fade = (1f - f * 1.6f).coerceIn(0f, 1f)
                        }
                        3 -> { // 图片先慢后快飞出：笔直向上三次曲线加速，先几乎不动再猛地飞出屏幕
                            val a = f * f * f
                            flyY = -a * flightDistancePx * 1.7f
                            shrink = 1f - a * 0.25f
                            fade = (1f - a).coerceIn(0f, 1f)
                        }
                        else -> { // 火箭升空：笔直上飞淡出
                            val a = f * f * f
                            flyY = -a * flightDistancePx
                            fade = (1f - f).coerceIn(0f, 1f)
                        }
                    }
                }
                translationX = if (isCenter && f > 0f) flyX else baseX * cardStepPx
                translationY = (if (slot == 0) vertProvider() + flyY else 0f) - centerLiftPx
                rotationZ = if (isCenter && f > 0f) flyRot else 0f
                val dist = abs(baseX).coerceAtMost(1.3f)
                val s = (1f - dist * 0.20f) * shrink
                scaleX = s
                scaleY = s
                alpha = (1f - dist * 0.32f) * fade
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
                        .align(Alignment.BottomStart)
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
private val MAX_H = 430.dp

@Composable
private fun CarouselEmpty(onFilter: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("✓", color = C.Keep, fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Text("这一组都整理完了", color = C.Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Text("可以换个筛选条件继续", color = C.Ink3, fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .clickable { onFilter() }
                    .background(C.KeepBg, RoundedCornerShape(10.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text("查看筛选", color = C.Keep, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/**
 * 删除火箭：箭头笔直朝上，先慢后快加速升空（自带尾焰抖动动画）。
 * 内置素材本身是斜 45°，整体旋转 -45° 让箭头指正上方、尾焰在正下方。
 * 内置素材用 painterResource 同步加载，杜绝异步解码导致动画跑完图才出来的问题。
 */
@Composable
fun RocketFly(
    model: Any,
    progressProvider: () -> Float,
    flightPx: Float,
    centerLiftPx: Float = 0f,
    modifier: Modifier = Modifier
) {
    // 尾焰持续抖动：火箭自带动画效果
    val flame by rememberInfiniteTransition(label = "flame").animateFloat(
        initialValue = 0.72f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(90, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "flameScale"
    )

    Box(
        modifier = modifier.graphicsLayer {
            val p = progressProvider().coerceIn(0f, 1f)
            // 0~0.16 点火：原地由小到大；0.16~1 笔直向上
            val launch = ((p - 0.16f) / 0.84f).coerceIn(0f, 1f)
            val accel = launch * launch * launch      // 三次曲线：先慢后快更明显
            translationX = 0f                        // 笔直：不横移
            translationY = -accel * flightPx - centerLiftPx
            val pop = if (p < 0.16f) 0.6f + (p / 0.16f) * 0.4f else 1f
            val s = pop * (0.95f + accel * 0.16f)
            scaleX = s
            scaleY = s
            alpha = if (p > 0.86f) ((1f - p) / 0.14f).coerceIn(0f, 1f) else 1f
            rotationZ = 0f
        },
        contentAlignment = Alignment.Center
    ) {
        // 火箭整体容器：图片单独旋转 -45° 让机头朝正上；尾焰独立放正下方不跟着转
        Box(modifier = Modifier.size(196.dp), contentAlignment = Alignment.Center) {
            // 尾焰（正下方居中）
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
            // 火箭本体：Int=内置同步加载，String=远程文件异步加载；旋转 -45° 转正箭头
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
 * 金色碎片爆开：删除瞬间从卡片中心炸开少量金色碎片，飘荡 1.5 秒后消失。
 * 每份独立播放，最多同时 2 份由外层槽位控制。
 */
@Composable
fun GoldShardBurst(
    count: Int,
    seed: Long,
    centerLiftPx: Float = 0f,
    modifier: Modifier = Modifier,
    onDone: () -> Unit
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(seed) {
        progress.animateTo(1f, tween(1500, easing = LinearEasing))
        onDone()
    }
    // 用 seed 生成确定性碎片参数，重组不会抖动
    val shards = remember(count, seed) {
        val rnd = Random(seed)
        val golds = listOf(
            Color(0xFFFFF176), Color(0xFFFFD54F), Color(0xFFFFC107),
            Color(0xFFFFB300), Color(0xFFFFE082), Color(0xFFFFF59D)
        )
        List(count) {
            Shard(
                angle = rnd.nextFloat() * 2f * PI.toFloat(),
                speed = 130f + rnd.nextFloat() * 300f,       // px/s 基准
                size = 9f + rnd.nextFloat() * 13f,            // px
                spin = (rnd.nextFloat() - 0.5f) * 460f,       // 度/秒
                color = golds[rnd.nextInt(golds.size)]
            )
        }
    }
    Canvas(modifier = modifier.graphicsLayer {
        // 前 70% 基本全亮，后 30% 渐隐
        alpha = if (progress.value < 0.7f) 1f else ((1f - progress.value) / 0.3f).coerceIn(0f, 1f)
    }) {
        val cx = size.width / 2f
        val cy = size.height / 2f - centerLiftPx      // 对齐卡片中心
        val t = progress.value * 1.5f                 // 秒

        // 爆炸瞬间的金色闪光（前 0.22 秒），增强"炸开"可见性
        if (t < 0.22f) {
            val k = t / 0.22f
            drawCircle(
                color = Color(0xFFFFE082).copy(alpha = (1f - k) * 0.55f),
                radius = 30f + k * 150f,
                center = Offset(cx, cy)
            )
        }

        shards.forEachIndexed { index, sh ->
            val px = cx + cos(sh.angle) * sh.speed * t
            val py = cy + sin(sh.angle) * sh.speed * t + 260f * t * t   // 重力下坠
            // 闪烁：每片按不同相位呼吸，营造金光闪闪
            val twinkle = 0.55f + 0.45f * abs(sin(t * 9f + index * 1.7f))
            // 金光光晕：碎片中心一层柔和的发光圆，营造金光闪闪
            drawCircle(
                color = sh.color.copy(alpha = 0.28f * twinkle),
                radius = sh.size * 1.7f,
                center = Offset(px, py)
            )
            // 关键修复：先平移到碎片中心，再绕局部原点自转，避免绕屏幕原点把碎片甩飞
            translate(left = px, top = py) {
                rotate(degrees = sh.spin * t) {
                    // 高光芯：更亮的细芯
                    drawRect(
                        color = Color(0xFFFFFFF3).copy(alpha = 0.85f * twinkle),
                        topLeft = Offset(-sh.size / 2f, -sh.size / 2f),
                        size = Size(sh.size * 0.45f, sh.size * 0.30f)
                    )
                    // 碎片本体
                    drawRect(
                        color = sh.color.copy(alpha = 0.6f + 0.4f * twinkle),
                        topLeft = Offset(-sh.size / 2f, -sh.size / 2f),
                        size = Size(sh.size, sh.size * 0.62f)
                    )
                }
            }
        }
    }
}

private data class Shard(
    val angle: Float,
    val speed: Float,
    val size: Float,
    val spin: Float,
    val color: Color
)
