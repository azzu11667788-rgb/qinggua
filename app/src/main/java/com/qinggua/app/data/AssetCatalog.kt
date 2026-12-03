package com.qinggua.app.data

import android.content.Context
import com.qinggua.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 可扩展素材目录（火箭 / 特效 / 皮肤）。
 *
 * 设计目的：以后新增火箭、特效或 App 皮肤，只需更新远端 catalog.json
 * 和对应图片，用户点「检查新素材」即可拉取，不需要重装 App。
 *
 * - 不登录、不上传任何用户数据，只做单向 GET。
 * - 远端不可达时静默失败，内置素材始终可用。
 * - 下载的素材缓存在 filesDir/asset-cache，离线也能用。
 */
data class RocketAsset(
    val id: String,
    val name: String,
    val model: Any,        // Int（内置 drawable）或 String（本地文件绝对路径）
    val builtin: Boolean
)

data class RemoteAssetMeta(
    val id: String,
    val name: String,
    val url: String,
    val type: String       // rocket / effect / skin
)

class AssetCatalog(private val context: Context) {

    companion object {
        /**
         * 素材清单地址。以后换服务器只改这一行。
         * 清单格式见仓库根目录 catalog.json。
         */
        const val CATALOG_URL =
            "https://raw.githubusercontent.com/azzu11667788-rgb/qinggua/main/catalog.json"

        private const val CACHE_DIR = "asset-cache"
        private const val CATALOG_FILE = "catalog_cache.json"
        private const val TIMEOUT_MS = 8000
    }

    private val builtinRockets = listOf(
        RocketAsset("builtin_goldflux", "黑金流光", R.drawable.rocket_goldflux, true),
        RocketAsset("builtin_amber", "琥珀琉璃", R.drawable.rocket_amber, true)
    )

    private val _rockets = MutableStateFlow(builtinRockets)
    val rockets: StateFlow<List<RocketAsset>> = _rockets.asStateFlow()

    /** 远端清单版本，0 表示尚未拉取到 */
    private val _catalogVersion = MutableStateFlow(0)
    val catalogVersion: StateFlow<Int> = _catalogVersion.asStateFlow()

    /** 远端特效 / 皮肤数量（预留展示用，后续版本启用） */
    private val _effectCount = MutableStateFlow(0)
    val effectCount: StateFlow<Int> = _effectCount.asStateFlow()
    private val _skinCount = MutableStateFlow(0)
    val skinCount: StateFlow<Int> = _skinCount.asStateFlow()

    /** 最近一次检查的结果说明，给设置页 toast 用 */
    private val _lastMessage = MutableStateFlow<String?>(null)
    val lastMessage: StateFlow<String?> = _lastMessage.asStateFlow()

    init {
        // 上次拉取过的清单和图片先加载回来，保证离线可用
        val cached = File(context.filesDir, CATALOG_FILE)
        if (cached.exists()) {
            try {
                applyCatalog(cached.readText(Charsets.UTF_8), download = false)
            } catch (_: Exception) { }
        }
    }

    fun rocketById(id: String): RocketAsset =
        _rockets.value.find { it.id == id } ?: builtinRockets[0]

    fun clearMessage() { _lastMessage.value = null }

    /** 拉取远端清单 + 新增图片。失败静默，保留已有素材。 */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        try {
            val conn = URL(CATALOG_URL).openConnection() as HttpURLConnection
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.requestMethod = "GET"
            val text = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            conn.disconnect()

            File(context.filesDir, CATALOG_FILE).writeText(text, Charsets.UTF_8)
            val added = applyCatalog(text, download = true)
            _lastMessage.value = "素材已是最新（新增 $added 款）"
        } catch (e: Exception) {
            _lastMessage.value = "暂无网络，继续使用本机素材"
        }
    }

    /** 解析清单；download=true 时把远端图片下载到本地缓存 */
    private fun applyCatalog(text: String, download: Boolean): Int {
        val obj = JSONObject(text)
        _catalogVersion.value = obj.optInt("version", 0)

        val dir = File(context.filesDir, CACHE_DIR)
        if (download && !dir.exists()) dir.mkdirs()

        val list = builtinRockets.toMutableList()
        var added = 0
        val arr = obj.optJSONArray("rockets") ?: org.json.JSONArray()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optString("id")
            val name = item.optString("name")
            val url = item.optString("url")
            if (id.isBlank() || url.isBlank()) continue
            val file = File(dir, "rocket_$id.png")
            if (download && !file.exists()) {
                try { downloadFile(url, file) } catch (_: Exception) { continue }
            }
            if (file.exists()) {
                // 同名 id 覆盖内置以外的旧项
                list.removeAll { it.id == id }
                list += RocketAsset(id, name.ifBlank { id }, file.absolutePath, false)
                added++
            }
        }
        _rockets.value = list
        _effectCount.value = obj.optJSONArray("effects")?.length() ?: 0
        _skinCount.value = obj.optJSONArray("skins")?.length() ?: 0
        return added
    }

    private fun downloadFile(url: String, dest: File) {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = TIMEOUT_MS
        conn.readTimeout = TIMEOUT_MS
        conn.requestMethod = "GET"
        val bytes = conn.inputStream.use { it.readBytes() }
        conn.disconnect()
        if (bytes.isEmpty()) throw IllegalStateException("empty download")
        dest.writeBytes(bytes)
    }
}
