package vn.autoview.usbcamera

import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val PREFS = "landscape_launcher"
private const val KEY_FORCE = "force_landscape"
private const val KEY_SAVED = "saved_rotation"
private const val KEY_SAVED_ACCEL = "saved_accelerometer"
private const val KEY_HAS_SAVED = "has_saved_rotation"
private const val KEY_LANDSCAPE_ROTATION = "landscape_rotation"
private const val KEY_GAME_REVERSE = "game_reverse_rotation"
private data class LauncherApp(val label: String, val packageName: String)

class HomeActivity : ComponentActivity() {
    private val homeRoleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { refreshHomeState() }
    private var forceLandscape by mutableStateOf(false)
    private var landscapeRotation by mutableIntStateOf(1)
    private var gameReverse by mutableStateOf(true)
    private var canWriteSettings by mutableStateOf(false)
    private var canDrawOverlay by mutableStateOf(false)
    private var accessibilityEnabled by mutableStateOf(false)
    private var isDefaultHome by mutableStateOf(false)
    private var apps by mutableStateOf(emptyList<LauncherApp>())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        enterImmersiveMode()
        forceLandscape = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_FORCE, false)
        landscapeRotation = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY_LANDSCAPE_ROTATION, 1)
        gameReverse = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_GAME_REVERSE, true)
        applyActivityOrientation()
        apps = loadApps()
        setContent {
            val dark = androidx.compose.foundation.isSystemInDarkTheme()
            val scheme = if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
            MaterialTheme(colorScheme = scheme) {
            LandscapeLauncherScreen(
                apps, forceLandscape, canWriteSettings, canDrawOverlay, accessibilityEnabled, isDefaultHome, landscapeRotation, gameReverse,
                onToggleLandscape = { setLandscapeMode(it) },
                onSelectRotation = { setLandscapeDirection(it) },
                onGameReverseChange = { persistGameReverse(it) },
                onGrantSettings = { openWriteSettings() },
                onGrantOverlay = { openOverlaySettings() },
                onOpenAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                onSetDefaultHome = { requestDefaultHome() },
                onRefreshApps = { apps = loadApps() },
                onLaunchApp = { launchApp(it) }
            )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshHomeState()
        enterImmersiveMode()
    }

    private fun refreshHomeState() {
        canWriteSettings = Settings.System.canWrite(this)
        canDrawOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
        accessibilityEnabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.contains("$packageName/${RotationAccessibilityService::class.java.name}", ignoreCase = true) == true
        forceLandscape = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_FORCE, false)
        landscapeRotation = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY_LANDSCAPE_ROTATION, 1)
        gameReverse = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_GAME_REVERSE, true)
        applyActivityOrientation()
        if (forceLandscape && canWriteSettings) applyLandscape()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            isDefaultHome = getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true
        }
    }

    private fun setLandscapeMode(enabled: Boolean) {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (enabled && !Settings.System.canWrite(this)) {
            prefs.edit().putBoolean(KEY_FORCE, true).apply()
            forceLandscape = true
            openWriteSettings()
            return
        }
        if (enabled) {
            prefs.edit().putBoolean(KEY_FORCE, true).apply()
            forceLandscape = true
            applyLandscape()
        } else {
            restoreRotation()
            prefs.edit().putBoolean(KEY_FORCE, false).apply()
            forceLandscape = false
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    private fun setLandscapeDirection(rotation: Int) {
        if (rotation != 1 && rotation != 3) return
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(KEY_LANDSCAPE_ROTATION, rotation).apply()
        landscapeRotation = rotation
        applyActivityOrientation()
        if (forceLandscape && canWriteSettings) applyLandscape()
    }

    private fun persistGameReverse(enabled: Boolean) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_GAME_REVERSE, enabled).apply()
        gameReverse = enabled
    }

    private fun applyActivityOrientation() {
        requestedOrientation = if (landscapeRotation == 3) ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
    }

    private fun applyLandscape() {
        applyActivityOrientation()
        if (!Settings.System.canWrite(this)) return
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        runCatching {
            if (!prefs.getBoolean(KEY_HAS_SAVED, false)) {
                prefs.edit()
                    .putInt(KEY_SAVED_ACCEL, Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1))
                    .putInt(KEY_SAVED, Settings.System.getInt(contentResolver, Settings.System.USER_ROTATION, 0))
                    .putBoolean(KEY_HAS_SAVED, true).commit()
            }
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
            Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, prefs.getInt(KEY_LANDSCAPE_ROTATION, 1))
        }
    }

    private fun restoreRotation() {
        if (!Settings.System.canWrite(this)) return
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (prefs.getBoolean(KEY_HAS_SAVED, false)) {
            runCatching {
                Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, prefs.getInt(KEY_SAVED_ACCEL, 1))
                Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, prefs.getInt(KEY_SAVED, 0))
            }
            prefs.edit().putBoolean(KEY_HAS_SAVED, false).apply()
        } else {
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
        }
    }

    private fun openOverlaySettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply { data = android.net.Uri.parse("package:$packageName") })
        }
    }

    private fun openWriteSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply { data = android.net.Uri.parse("package:$packageName") })
        }
    }

    private fun requestDefaultHome() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                homeRoleRequest.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
                return
            }
        }
        startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
    }

    private fun loadApps(): List<LauncherApp> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(query, 0).mapNotNull { info ->
            val activity = info.activityInfo ?: return@mapNotNull null
            if (activity.packageName == packageName) return@mapNotNull null
            LauncherApp(info.loadLabel(packageManager).toString(), activity.packageName)
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    private fun launchApp(packageName: String) {
        // Keep launcher orientation, optionally rotate launched apps 180 degrees.
        if (forceLandscape && Settings.System.canWrite(this)) {
            applyLandscape()
            if (gameReverse) runCatching {
                Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
                Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, if (landscapeRotation == 1) 3 else 1)
            }
        }
        packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterImmersiveMode()
    }

    @Suppress("DEPRECATION")
    private fun enterImmersiveMode() {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }
}

@Composable
private fun LandscapeLauncherScreen(
    apps: List<LauncherApp>, forceLandscape: Boolean, canWriteSettings: Boolean, canDrawOverlay: Boolean, accessibilityEnabled: Boolean, isDefaultHome: Boolean, landscapeRotation: Int, gameReverse: Boolean,
    onToggleLandscape: (Boolean) -> Unit, onSelectRotation: (Int) -> Unit, onGameReverseChange: (Boolean) -> Unit, onGrantSettings: () -> Unit, onGrantOverlay: () -> Unit, onOpenAccessibility: () -> Unit, onSetDefaultHome: () -> Unit,
    onRefreshApps: () -> Unit, onLaunchApp: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var showInfo by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Row(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 18.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            Column(Modifier.width(252.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
                        Text("↗", color = colors.onPrimaryContainer, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    }
                    Column {
                        Text("LANDSCAPE", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                        Text("LAUNCHER", color = colors.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("Không gian của bạn", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Màn hình ngang · Truy cập nhanh", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Khóa xoay ngang", fontWeight = FontWeight.SemiBold)
                                Text(if (forceLandscape) "Đang bật" else "Đang tắt", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(checked = forceLandscape, onCheckedChange = onToggleLandscape)
                        }
                        HorizontalDivider(color = colors.outlineVariant)
                        Text("Hướng hiển thị", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = landscapeRotation == 1, onClick = { onSelectRotation(1) }, label = { Text("◀ 90°") })
                            FilterChip(selected = landscapeRotation == 3, onClick = { onSelectRotation(3) }, label = { Text("270° ▶") })
                        }
                        OutlinedButton(onClick = onOpenAccessibility, modifier = Modifier.fillMaxWidth()) {
                            Text(if (accessibilityEnabled) "✓ Trợ năng đã bật" else "Bật dịch vụ Trợ năng")
                        }
                        Text(
                            if (accessibilityEnabled) "Đã bật điều khiển xoay theo ứng dụng"
                            else "Bật dịch vụ này trong cài đặt Trợ năng Android",
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                        if (!canDrawOverlay) {
                            OutlinedButton(onClick = onGrantOverlay, modifier = Modifier.fillMaxWidth()) {
                                Text("Cấp quyền nút xoay nổi")
                            }
                            Text("Cho phép Launcher hiển thị nút xoay trên game và ứng dụng.", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        } else {
                            Text("✓ Nút xoay nổi đã được cấp quyền", color = colors.primary, style = MaterialTheme.typography.labelSmall)
                        }
                        HorizontalDivider(color = colors.outlineVariant)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Đảo chiều game 180°", fontWeight = FontWeight.SemiBold)
                                Text("Giữ nguyên chiều Launcher", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(checked = gameReverse, onCheckedChange = onGameReverseChange)
                        }
                        if (!canWriteSettings) {
                            Button(onClick = onGrantSettings, modifier = Modifier.fillMaxWidth()) { Text("Cấp quyền xoay hệ thống") }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF269B70)))
                                Text("Đã có quyền điều khiển xoay", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = onSetDefaultHome, modifier = Modifier.fillMaxWidth()) {
                    Text(if (isDefaultHome) "✓ Launcher mặc định" else "Đặt làm Launcher mặc định")
                }
                TextButton(onClick = { showInfo = !showInfo }, modifier = Modifier.align(Alignment.Start)) {
                    Text(if (showInfo) "Ẩn thông tin" else "Thông tin & lưu ý")
                }
                if (showInfo) {
                    Text("Một số trò chơi tự khóa hướng màn hình. Android hoặc chính trò chơi có thể ghi đè hướng xoay đã chọn.", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Ứng dụng", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(apps.size.toString() + " ứng dụng đã sẵn sàng", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    FilledTonalButton(onClick = onRefreshApps) { Text("Làm mới") }
                }
                Spacer(Modifier.height(14.dp))
                if (apps.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Chưa tìm thấy ứng dụng", color = colors.onSurfaceVariant) }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 142.dp), modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(apps, key = { it.packageName }) { app ->
                            Card(
                                modifier = Modifier.height(76.dp).clickable { onLaunchApp(app.packageName) },
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)
                            ) {
                                Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(colors.secondaryContainer), contentAlignment = Alignment.Center) {
                                        Text(app.label.take(1).uppercase(), color = colors.onSecondaryContainer, fontWeight = FontWeight.Bold)
                                    }
                                    Text(app.label, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
