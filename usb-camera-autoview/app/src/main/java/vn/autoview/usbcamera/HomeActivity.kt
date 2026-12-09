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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
private data class LauncherApp(val label: String, val packageName: String)

class HomeActivity : ComponentActivity() {
    private val homeRoleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { refreshHomeState() }
    private var forceLandscape by mutableStateOf(false)
    private var landscapeRotation by mutableIntStateOf(1)
    private var canWriteSettings by mutableStateOf(false)
    private var isDefaultHome by mutableStateOf(false)
    private var apps by mutableStateOf(emptyList<LauncherApp>())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        enterImmersiveMode()
        forceLandscape = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_FORCE, false)
        landscapeRotation = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY_LANDSCAPE_ROTATION, 1)
        applyActivityOrientation()
        apps = loadApps()
        setContent {
            LandscapeLauncherScreen(
                apps, forceLandscape, canWriteSettings, isDefaultHome, landscapeRotation,
                onToggleLandscape = { setLandscapeMode(it) },
                onSelectRotation = { setLandscapeDirection(it) },
                onGrantSettings = { openWriteSettings() },
                onSetDefaultHome = { requestDefaultHome() },
                onRefreshApps = { apps = loadApps() },
                onLaunchApp = { launchApp(it) }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        refreshHomeState()
        enterImmersiveMode()
    }

    private fun refreshHomeState() {
        canWriteSettings = Settings.System.canWrite(this)
        forceLandscape = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_FORCE, false)
        landscapeRotation = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY_LANDSCAPE_ROTATION, 1)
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
    apps: List<LauncherApp>, forceLandscape: Boolean, canWriteSettings: Boolean, isDefaultHome: Boolean, landscapeRotation: Int,
    onToggleLandscape: (Boolean) -> Unit, onSelectRotation: (Int) -> Unit, onGrantSettings: () -> Unit, onSetDefaultHome: () -> Unit,
    onRefreshApps: () -> Unit, onLaunchApp: (String) -> Unit
) {
    Surface(Modifier.fillMaxSize(), color = Color(0xFF101820)) {
        Row(Modifier.fillMaxSize().padding(22.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.width(250.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("LANDSCAPE", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Text("LAUNCHER", color = Color(0xFF67D5C2), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text("Luôn cố định màn hình ngang", color = Color(0xFFB8C7D2), fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ép xoay ngang", color = Color.White, modifier = Modifier.weight(1f))
                    Switch(checked = forceLandscape, onCheckedChange = onToggleLandscape)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onSelectRotation(1) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.outlinedButtonColors(contentColor = if (landscapeRotation == 1) Color(0xFF67D5C2) else Color.White)) { Text("◀ 90°") }
                    OutlinedButton(onClick = { onSelectRotation(3) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.outlinedButtonColors(contentColor = if (landscapeRotation == 3) Color(0xFF67D5C2) else Color.White)) { Text("270° ▶") }
                }
                if (!canWriteSettings) {
                    Button(onClick = onGrantSettings, modifier = Modifier.fillMaxWidth()) { Text("CẤP QUYỀN") }
                    Text("Cần quyền sửa cài đặt hệ thống để giữ hướng ngang ở các ứng dụng hỗ trợ xoay.", color = Color(0xFFFFD27A), fontSize = 11.sp)
                } else Text("Quyền xoay hệ thống: OK", color = Color(0xFF67D5C2), fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                Button(onClick = onSetDefaultHome, modifier = Modifier.fillMaxWidth()) {
                    Text(if (isDefaultHome) "ĐÃ LÀ HOME MẶC ĐỊNH" else "ĐẶT LÀM HOME")
                }
                Text("Ứng dụng tự khóa chiều dọc vẫn có thể không xoay ngang.", color = Color(0xFF8FA1AE), fontSize = 11.sp)
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("ỨNG DỤNG", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Text("${apps.size} ứng dụng", color = Color(0xFF8FA1AE), fontSize = 12.sp)
                    }
                    TextButton(onClick = onRefreshApps) { Text("LÀM MỚI", color = Color(0xFF67D5C2)) }
                }
                Spacer(Modifier.height(10.dp))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 135.dp), modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(apps) { app ->
                        Column(
                            Modifier.height(76.dp).background(Color(0xFF243746), RoundedCornerShape(14.dp))
                                .clickable { onLaunchApp(app.packageName) }.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(app.label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}
