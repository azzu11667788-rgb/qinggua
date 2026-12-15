package com.qinggua.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qinggua.app.data.AppViewModel
import com.qinggua.app.data.Bucket
import com.qinggua.app.data.Lane
import com.qinggua.app.ui.C
import com.qinggua.app.ui.FilterScreen
import com.qinggua.app.ui.HandbookOverlay
import com.qinggua.app.ui.KeptScreen
import com.qinggua.app.ui.LockScreen
import com.qinggua.app.ui.PendingScreen
import com.qinggua.app.ui.QingGuaTheme
import com.qinggua.app.ui.SettingsScreen
import com.qinggua.app.ui.Skins
import com.qinggua.app.ui.SwipeScreen
import com.qinggua.app.ui.TrashScreen

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: AppViewModel = viewModel()
            val settings by vm.settings.collectAsState()
            val themeDark = when (settings.themeMode) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }
            // 选了具体皮肤后以皮肤本身配色为主，不再被显示模式的明暗覆盖。
            // 默认「清瓜本味」没有独立主张，仍按显示模式走浅色/夜间。
            val dark = if (settings.skin == Skins.FRESH) themeDark else false
            QingGuaTheme(darkTheme = dark, skin = settings.skin) {
                AppEntry(vm)
            }
        }
    }

    private fun mediaPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    private fun allGranted(context: Context): Boolean =
        mediaPermissions().all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    @Composable
    private fun AppEntry(vm: AppViewModel) {
        val context = LocalContext.current
        var granted by remember { mutableStateOf(allGranted(context)) }
        var unlocked by remember { mutableStateOf(false) }
        val settings by vm.settings.collectAsState()

        // App 从后台回到前台时重读本机媒体库：用户在系统相册里删掉的照片会被
        // MediaStore 移除，若不重扫就会在本 App 残留打不开的幽灵小图/全黑大图。
        val lifecycleOwner = context as? androidx.lifecycle.LifecycleOwner
        DisposableEffect(lifecycleOwner, granted) {
            if (lifecycleOwner != null) {
                val observer = object : androidx.lifecycle.DefaultLifecycleObserver {
                    override fun onResume(owner: androidx.lifecycle.LifecycleOwner) {
                        if (allGranted(context)) vm.resyncIfNeeded()
                    }
                }
                val lifecycle = lifecycleOwner.lifecycle
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer) }
            } else {
                onDispose { }
            }
        }

        val permLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { result ->
            granted = result.values.all { it }
            if (granted) vm.reload()
        }

        androidx.compose.runtime.LaunchedEffect(Unit) {
            if (!granted) permLauncher.launch(mediaPermissions())
            else vm.reload()
        }

        if (!granted) {
            PermissionGate(onRequest = { permLauncher.launch(mediaPermissions()) })
            return
        }

        if (settings.unlockEnabled && !unlocked) {
            BiometricGate(
                onSuccess = { unlocked = true },
                onFail = { vm.notify("验证失败，请重试") }
            )
            return
        }

        MainScaffold(vm)
    }

    @Composable
    private fun PermissionGate(onRequest: () -> Unit) {
        Box(Modifier.fillMaxSize().background(C.Surface).padding(32.dp), Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("需要相册权限", color = C.Ink, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                Text("清瓜需要读取你的照片和视频，才能开始整理。", color = C.Ink2, fontSize = 13.sp)
                Spacer(Modifier.height(24.dp))
                Box(
                    Modifier
                        .clickable { onRequest() }
                        .background(C.Keep, androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    Text("授予权限", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }

    @Composable
    private fun BiometricGate(onSuccess: () -> Unit, onFail: () -> Unit) {
        val context = LocalContext.current

        fun authenticate() {
            val executor = ContextCompat.getMainExecutor(context)
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }
                override fun onAuthenticationFailed() { onFail() }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_CANCELED) onFail()
                }
            }
            try {
                val prompt = BiometricPrompt(context as FragmentActivity, executor, callback)
                val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                val info = BiometricPrompt.PromptInfo.Builder()
                    .setTitle("解锁清瓜")
                    .setSubtitle("验证手机锁屏")
                    .setAllowedAuthenticators(authenticators)
                    .build()
                prompt.authenticate(info)
            } catch (e: Exception) {
                onSuccess() // 设备不支持生物识别时放行，避免卡死
            }
        }

        DisposableEffect(Unit) {
            authenticate()
            onDispose { }
        }
        LockScreen(onUnlockClick = { authenticate() })
    }

    @Composable
    private fun MainScaffold(vm: AppViewModel) {
        val activity = LocalContext.current as? android.app.Activity
        var tab by remember { mutableStateOf(Tab.SWIPE) }
        var lane by remember { mutableStateOf(Lane.PHOTO) }
        var showFilter by remember { mutableStateOf(false) }
        var showPending by remember { mutableStateOf(false) }
        // 自定义浮层提示：1 秒后自动消失，位置抬到页面底部按钮之上，不与其重叠
        var visibleToast by remember { mutableStateOf<String?>(null) }
        val toast by vm.toast.collectAsState()
        val settings by vm.settings.collectAsState()
        val handbookReq by vm.handbookRequest.collectAsState()
        var showHandbook by remember { mutableStateOf(!settings.handbookSeen) }
        var lastBackAt by remember { mutableLongStateOf(0L) }

        // 手动请求教学（手势说明 / 设置里重新学习）时显示
        androidx.compose.runtime.LaunchedEffect(handbookReq) {
            if (handbookReq > 0) showHandbook = true
        }

        // 切换页面立即清掉提示。放在 toast effect 之前声明，避免首帧把刚设置的提示误清。
        androidx.compose.runtime.LaunchedEffect(tab, showFilter, showPending, showHandbook) {
            visibleToast = null
        }

        // 显示并消费 toast。注意：不能在同一个 effect 里 clearToast + delay —— 
        // clearToast 会改变 toast 的值从而重启本 effect，delay 被取消，提示就永远不消失。
        androidx.compose.runtime.LaunchedEffect(toast) {
            toast?.let {
                visibleToast = it
                vm.clearToast()
            }
        }

        // 独立计时：提示显示 1 秒后消失
        androidx.compose.runtime.LaunchedEffect(visibleToast) {
            if (visibleToast != null) {
                kotlinx.coroutines.delay(1000)
                visibleToast = null
            }
        }

        fun dismissHandbook() {
            showHandbook = false
            if (!settings.handbookSeen) {
                vm.updateSettings { it.copy(handbookSeen = true) }
            }
        }

        // 注册顺序在子页面之前：子页面的全屏/对话框 BackHandler 后注册，优先接管。
        // 边缘滑动返回时先关浮层，再从子页回到「整理」主页，不会一步退回手机桌面。
        BackHandler(enabled = showHandbook || showFilter || showPending) {
            when {
                showHandbook -> dismissHandbook()
                showFilter -> showFilter = false
                showPending -> showPending = false
            }
        }
        BackHandler(enabled = !showHandbook && !showFilter && !showPending && tab != Tab.SWIPE) {
            tab = Tab.SWIPE
        }
        BackHandler(enabled = !showHandbook && !showFilter && !showPending && tab == Tab.SWIPE) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastBackAt < 2000L) {
                activity?.finish()
            } else {
                lastBackAt = now
                vm.notify("再滑一次返回键退出清瓜")
            }
        }

        Scaffold(
            bottomBar = {
                val buckets by vm.buckets.collectAsState()
                val counts = mapOf(
                    Tab.KEPT to buckets.values.count { it == Bucket.KEPT },
                    Tab.PENDING to buckets.values.count { it == Bucket.PENDING },
                    Tab.TRASH to buckets.values.count { it == Bucket.TRASH }
                )
                BottomBar(current = tab, counts = counts, onSelect = { tab = it })
            },
            containerColor = C.Page
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (tab) {
                    Tab.SWIPE -> SwipeScreen(
                        vm = vm,
                        lane = lane,
                        onLaneChange = { lane = it },
                        onOpenFilter = { showFilter = true },
                        onOpenPending = { showPending = true }
                    )
                    Tab.PENDING -> PendingScreen(vm, onBack = { tab = Tab.SWIPE })
                    Tab.TRASH -> TrashScreen(vm)
                    Tab.KEPT -> KeptScreen(vm)
                    Tab.SETTINGS -> SettingsScreen(vm, onBack = { tab = Tab.SWIPE })
                }

                // 覆盖页必须高于主页 banner（zIndex 10），
                // 否则顶部栏会浮在筛选/待定页上方，挡住返回箭头，看起来"退不出去"。
                if (showFilter) {
                    Box(Modifier.fillMaxSize().zIndex(20f)) {
                        FilterScreen(vm, onBack = { showFilter = false })
                    }
                }
                if (showPending) {
                    Box(Modifier.fillMaxSize().zIndex(20f)) {
                        PendingScreen(vm, onBack = { showPending = false })
                    }
                }
                if (showHandbook) {
                    HandbookOverlay(
                        left = settings.gestureLeft, right = settings.gestureRight,
                        up = settings.gestureUp, down = settings.gestureDown,
                        onDismiss = { dismissHandbook() }
                    )
                }

                // 提示浮层：底部抬高，避开各页底部的两个操作按钮；1 秒后由上面清理。
                visibleToast?.let { msg ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 92.dp)
                            .zIndex(60f)
                            .background(
                                C.Ink,
                                androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
                            )
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text(msg, color = C.Page, fontSize = 13.sp)
                    }
                }
            }
        }
    }

    private enum class Tab(val label: String, val icon: ImageVector) {
        SWIPE("整理", Icons.Rounded.Home),
        KEPT("已保留", Icons.Rounded.FavoriteBorder),
        PENDING("待定", Icons.Rounded.Schedule),
        TRASH("回收箱", Icons.Rounded.DeleteOutline),
        SETTINGS("设置", Icons.Rounded.Settings)
    }

    @Composable
    private fun BottomBar(current: Tab, counts: Map<Tab, Int>, onSelect: (Tab) -> Unit) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(C.Surface)
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Tab.values().forEach { tab ->
                val active = tab == current
                val count = counts[tab] ?: 0
                Column(
                    modifier = Modifier
                        .clickable { onSelect(tab) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box {
                        Icon(
                            tab.icon, tab.label,
                            tint = if (active) C.Keep else C.Ink3,
                            modifier = Modifier.size(22.dp)
                        )
                        if (count > 0) {
                            Text(
                                if (count > 999) "999+" else count.toString(),
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 8.dp, y = (-6).dp)
                                    .background(
                                        if (active) C.Keep else C.Ink3,
                                        androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        tab.label,
                        color = if (active) C.Keep else C.Ink3,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}
