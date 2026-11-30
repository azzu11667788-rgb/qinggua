package com.qinggua.app.util

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import coil.ImageLoader
import coil.decode.VideoFrameDecoder
import com.qinggua.app.data.MediaItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 视频首帧缓存。
 * 直接从 MediaStore 的 video uri 解码，Coil 通常拿不到画面，
 * 因此用 MediaMetadataRetriever 在 IO 线程提前取首帧并缓存成 Bitmap。
 */
object ThumbnailCache {

    private const val MAX_ENTRIES = 300
    // MediaStore 的图片表和视频表 id 会重复，必须带类型做 key，否则视频首帧会串到照片上
    private val cache = object : LinkedHashMap<String, Bitmap>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean = size > MAX_ENTRIES
    }

    private fun keyOf(item: MediaItem): String = "${if (item.isVideo) "v" else "i"}_${item.id}"

    // 后台首帧生成完成后通知界面取新图，否则网格会一直停留在空白格
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    fun get(item: MediaItem): Bitmap? = synchronized(cache) { cache[keyOf(item)] }

    @Volatile
    private var sharedLoader: ImageLoader? = null

    /**
     * 统一的图片加载器：带视频帧解码能力。
     * 系统缩略图/手写缓存拿不到时，Coil 仍可直接从 video uri 解出首帧，避免视频格空白。
     */
    fun imageLoader(context: Context): ImageLoader = sharedLoader ?: synchronized(this) {
        sharedLoader ?: ImageLoader.Builder(context.applicationContext)
            .components { add(VideoFrameDecoder.Factory()) }
            .build().also { sharedLoader = it }
    }

    /** 在独立后台协程中调用，提前生成所有视频首帧 */
    fun preload(context: Context, videos: List<MediaItem>) {
        val cr = context.contentResolver
        videos.forEach { item ->
            if (get(item) != null) return@forEach
            // 优先用系统媒体库缩略图：最稳定，且不会被视频解码器卡住
            val bitmap = try {
                val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cr.loadThumbnail(item.uri, android.util.Size(480, 480), null)
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Video.Thumbnails.getThumbnail(
                        cr, item.id, MediaStore.Video.Thumbnails.MINI_KIND, null
                    )
                }
                raw?.let { scale(it) }
            } catch (e: Exception) {
                null
            } ?: try {
                // 系统缩略图拿不到时再退回解码首帧
                val retriever = MediaMetadataRetriever()
                val raw = try {
                    retriever.setDataSource(context, item.uri)
                    retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.getFrameAtTime(-1L)
                } finally {
                    try { retriever.release() } catch (ignored: Exception) { }
                }
                raw?.let { scale(it) }
            } catch (e: Exception) {
                null
            }
            if (bitmap != null) {
                synchronized(cache) { cache[keyOf(item)] = bitmap }
                _version.value = _version.value + 1
            }
        }
    }

    private fun scale(src: Bitmap): Bitmap {
        val maxSide = 480
        val ratio = minOf(1f, maxSide.toFloat() / maxOf(src.width, src.height))
        if (ratio >= 1f) return src
        return Bitmap.createScaledBitmap(
            src,
            (src.width * ratio).toInt().coerceAtLeast(1),
            (src.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }
}
