package com.qinggua.app.data

import android.net.Uri

/** 媒体项，字段来自 MediaStore */
data class MediaItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val bucketName: String,      // 相册名
    val dateAddedSec: Long,      // 加入相册时间（秒）
    val dateTakenSec: Long,      // 拍摄时间（秒），0 表示无
    val sizeBytes: Long,
    val mimeType: String,
    val isVideo: Boolean,
    val durationMs: Long = 0L,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val orientation: Int = 0,
    val width: Int = 0,
    val height: Int = 0
) {
    /** 卡片显示用的时间（毫秒） */
    val timeMs: Long get() = (if (dateTakenSec > 0) dateTakenSec else dateAddedSec) * 1000L

    /** 旋转后的实际宽高（部分手机 orientation=90/270 且宽高未交换） */
    val displayWidth: Int get() = if (orientation == 90 || orientation == 270) height else width
    val displayHeight: Int get() = if (orientation == 90 || orientation == 270) width else height

    /** 是否横屏视频（有明确宽高时才判断） */
    val isLandscapeVideo: Boolean get() =
        isVideo && displayWidth > 0 && displayHeight > 0 && displayWidth > displayHeight
}

/** 四个分类桶 */
enum class Bucket(val key: String) {
    UNREVIEWED("unreviewed"),   // 待整理
    KEPT("kept"),               // 已保留
    TRASH("trash"),             // 回收箱
    PENDING("pending");         // 待定

    companion object {
        fun from(key: String?): Bucket = values().find { it.key == key } ?: UNREVIEWED
    }
}

/** 三个入口 */
enum class Lane(val key: String) {
    PHOTO("photo"), VIDEO("video"), ALL("all");

    companion object {
        fun from(key: String?): Lane = values().find { it.key == key } ?: PHOTO
    }
}

/** 滑动动作 */
enum class SwipeAction { KEEP, TRASH, PENDING }

/**
 * 自定义手势动作：四个方向（左/右/上/下）各绑定一个。
 * KEEP/TRASH/PENDING = 处理当前图并前进一张；REVIEW = 退回上一张（不改变分类）。
 */
enum class GestureAction(val key: String, val label: String) {
    KEEP("keep", "保留"),
    TRASH("trash", "删除"),
    PENDING("pending", "待定"),
    REVIEW("review", "回看");

    companion object {
        fun from(key: String?): GestureAction = values().find { it.key == key } ?: KEEP
    }
}

/** 撤销记录：把某个 id 从 from 桶移回，取消这次分类 */
data class UndoEntry(
    val mediaId: Long,
    val previousBucket: Bucket,
    val lane: Lane,
    val cursorBefore: Int
)

/** 一次批量操作的可撤销记录 */
data class UndoBatch(
    val entries: List<UndoEntry>,
    val description: String
)

/** 筛选条件：日期精确到日，逐级为 年 → 月 → 日 */
data class FilterState(
    val sortNewestFirst: Boolean = true,
    val bucketName: String? = null,
    val year: Int? = null,
    val month: Int? = null,   // 1~12
    val day: Int? = null      // 1~31
)

/** 日期条件匹配：只选年份时匹配整年，选到月/日时逐级收窄 */
fun FilterState.matchesDate(timeMs: Long): Boolean {
    if (year == null) return true
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = timeMs }
    if (cal.get(java.util.Calendar.YEAR) != year) return false
    if (month != null && cal.get(java.util.Calendar.MONTH) + 1 != month) return false
    if (day != null && cal.get(java.util.Calendar.DAY_OF_MONTH) != day) return false
    return true
}

/** 用户设置 */
data class Settings(
    val unlockEnabled: Boolean = false,
    val gestureSensitivity: Float = 0.05f,   // 触发滑动的屏幕宽度比例：高=0.05、中=0.08、低=0.12（越小越灵敏）
    val undoLimit: Int = 20,
    val trashConfirm: Boolean = true,
    val videoAutoPlay: Boolean = true,
    val themeMode: Int = 0,  // 0=跟随系统 1=浅色 2=夜间
    val skin: Int = 0,  // 皮肤：0=清瓜本味(默认) 1=墨玉鎏金 2=极简留白 3=琉璃青冰
    val handbookSeen: Boolean = false,  // 是否看过手势教学
    val rocketId: String = "builtin_goldflux",  // 删除时飞出的火箭素材 id
    val deleteEffect: Int = 4,  // 删除特效：0=火箭升空 1=图片飞出 2=金粉爆炸 3=缓速飞出 4=功德+1（默认功德+1）
    val meritText: String = "功德 +1",  // 功德+1 特效的自定义文案
    // 四方向自定义手势，默认沿用老行为：左滑保留、右滑回看、上滑删除、下滑待定
    val gestureLeft: GestureAction = GestureAction.KEEP,
    val gestureRight: GestureAction = GestureAction.REVIEW,
    val gestureUp: GestureAction = GestureAction.TRASH,
    val gestureDown: GestureAction = GestureAction.PENDING
)
