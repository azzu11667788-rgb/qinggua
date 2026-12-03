package com.qinggua.app.ui

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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

/**
 * 转盘式整理：三张同屏（中间大、左右各露半张），手势连续翻页。
 * - 左滑：推进到下一张，当前这张默认保留
 * - 右滑：回看上一张，不改变分类、不计数
 * - 上滑：删除（金色火箭写"发财"飞出）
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
                                    // 删除：旧卡 + 火箭飞出，同时下一张滑入，最后才提交状态
                                    busy = true
                                    flying = true
                                    val flightJob = launch {
                                        flight.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) { flightVal = value }
                                    }
                                    page.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) { pageVal = value }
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

        if (flying) RocketFly(model = rocketModel, progressProvider = { flightVal }, flightPx = flightPx, modifier = Modifier.fillMaxSize())
    }
}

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

/** 删除火箭：从可选素材目录加载，随删除进度飞出 */
@Composable
fun RocketFly(
    model: Any,
    progressProvider: () -> Float,
    flightPx: Float,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .graphicsLayer {
                val p = progressProvider()
                // 斜向右上飞出：与火箭图片 45° 朝向一致
                translationX = p * flightPx * 0.42f
                translationY = -p * flightPx
                alpha = (1f - p).coerceAtLeast(0f)
                val s = 0.85f + p * 0.35f
                scaleX = s
                scaleY = s
                rotationZ = -8f * p
            },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(190.dp)
        )
    }
}
