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
        val count = if (rapid) 12 else 8               // 少量碎片，连删时略增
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
                                    // 删除：火箭发射 + 碎片爆开，下一张并行滑入
                                    busy = true
                                    flying = true
                                    spawnBurst()
                                    val flightJob = launch {
                                        flight.animateTo(1f, tween(900, easing = LinearEasing)) { flightVal = value }
                                    }
                                    page.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) { pageVal = value }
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
                    isCenter = false,
                    videoAutoPlay = false, onRequestLandscape = {}
                )
            }
        }
        next?.let { item ->
            key("n_${item.id}") {
                CarouselCard(
                    item = item, slot = 1, pageProvider = { pageVal }, vertProvider = { vertVal }, cardStepPx = cardStep,
                    isCenter = false,
                    videoAutoPlay = false, onRequestLandscape = {}
                )
            }
        }
        key("c_${cur.id}") {
            CarouselCard(
                item = cur, slot = 0, pageProvider = { pageVal }, vertProvider = { vertVal }, cardStepPx = cardStep,
                isCenter = true,
                flightProvider = { flightVal }, flightDistancePx = flightPx,
                videoAutoPlay = videoAutoPlay, onRequestLandscape = { onRequestLandscape(cur) }
            )
        }

        if (flying) RocketFly(
            model = rocketModel,
            progressProvider = { flightVal },
            flightPx = flightPx,
            modifier = Modifier.fillMaxSize()
        )
        // 金色碎片：每份独立播放 1.5 秒后自动移除，最多 2 份并发
        bursts.forEach { burst ->
            key("burst_${burst.id}") {
                GoldShardBurst(
                    count = burst.count,
                    seed = burst.id,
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
    flightDistancePx: Float = 0f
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
                translationX = baseX * cardStepPx
                // 删除时中间卡随火箭一起上飞并淡出
                val flightY = if (isCenter) -f * flightDistancePx else 0f
                translationY = if (slot == 0) vertProvider() + flightY else 0f
                val dist = abs(baseX).coerceAtMost(1.3f)
                val s = (1f - dist * 0.20f) * (1f - f * 0.12f)
                scaleX = s
                scaleY = s
                alpha = (1f - dist * 0.32f) * (1f - f)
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
 * 删除火箭：先点火升空（自带尾焰抖动动画），再斜向右上加速飞出。
 * 内置素材用 painterResource 同步加载，杜绝异步解码导致动画跑完图才出来的问题。
 */
@Composable
fun RocketFly(
    model: Any,
    progressProvider: () -> Float,
    flightPx: Float,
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
            // 0~0.16 点火：原地由小到大；0.16~1 升空加速
            val launch = ((p - 0.16f) / 0.84f).coerceIn(0f, 1f)
            val accel = launch * launch              // 加速上升
            translationX = accel * flightPx * 0.40f
            translationY = -accel * flightPx
            val pop = if (p < 0.16f) 0.55f + (p / 0.16f) * 0.45f else 1f
            val s = pop * (0.92f + accel * 0.22f)
            scaleX = s
            scaleY = s
            alpha = if (p > 0.82f) ((1f - p) / 0.18f).coerceIn(0f, 1f) else 1f
            rotationZ = -10f * accel
        },
        contentAlignment = Alignment.Center
    ) {
        // 尾焰（在火箭下层，尾部朝左下）
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(x = (-14).dp, y = 10.dp)
                .size(width = (22f * flame).dp, height = (46f * flame).dp)
                .clip(RoundedCornerShape(50))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFFFFF3C4), Color(0xFFFFB020), Color(0x00FF6A00))
                    )
                )
        )
        // 火箭本体：Int=内置同步加载，String=远程文件异步加载
        if (model is Int) {
            Image(
                painter = painterResource(model),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(132.dp)
            )
        } else {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(132.dp)
            )
        }
    }
}

/**
 * 金色碎片爆开：删除瞬间从卡片中心炸出少量金色碎片，飘荡 1.5 秒后消失。
 * 每份独立播放，最多同时 2 份由外层槽位控制。
 */
@Composable
fun GoldShardBurst(
    count: Int,
    seed: Long,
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
            Color(0xFFFFD54F), Color(0xFFFFC107),
            Color(0xFFFFB300), Color(0xFFFFE082)
        )
        List(count) {
            Shard(
                angle = rnd.nextFloat() * 2f * PI.toFloat(),
                speed = 160f + rnd.nextFloat() * 340f,        // px/s 基准
                size = 5f + rnd.nextFloat() * 9f,              // px
                spin = (rnd.nextFloat() - 0.5f) * 420f,        // 度/秒
                color = golds[rnd.nextInt(golds.size)]
            )
        }
    }
    Canvas(modifier = modifier.graphicsLayer {
        alpha = 1f - progress.value * progress.value  // 后段渐隐
    }) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val t = progress.value * 1.5f                 // 秒
        shards.forEach { sh ->
            val dx = cos(sh.angle) * sh.speed * t
            val dy = sin(sh.angle) * sh.speed * t + 240f * t * t  // 重力下坠
            rotate(sh.spin * t) {
                drawRect(
                    color = sh.color,
                    topLeft = Offset(cx + dx - sh.size / 2f, cy + dy - sh.size / 2f),
                    size = Size(sh.size, sh.size * 0.62f)
                )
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
