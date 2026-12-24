package com.extensionbox.app.ui.viewmodel

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.URL
import com.extensionbox.app.ui.screens.AppCategory
import com.extensionbox.app.ui.screens.AppInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlinx.coroutines.withContext
import android.widget.Toast

data class PackageDebugInfo(
    val packageName: String,
    val installed: Boolean,
    val isSystem: Boolean,
    val category: String,
    val hasLauncher: Boolean
)

enum class UninstallResult {
    REMOVED,
    STARTED,
    FAILED
}

class DebloatViewModel : ViewModel() {

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps: StateFlow<List<AppInfo>> = _apps

    private val _isRooted = MutableStateFlow(false)
    val isRooted: StateFlow<Boolean> = _isRooted

    private val _hasShizuku = MutableStateFlow(false)
    val hasShizuku: StateFlow<Boolean> = _hasShizuku

    private val _showSystemApps = MutableStateFlow(false)
    val showSystemApps: StateFlow<Boolean> = _showSystemApps
    // dynamic maps populated from UAD list
    private val removalMap = mutableMapOf<String, String>()
    private val descriptionMap = mutableMapOf<String, String>()
    // Common popular apps that should be treated as user apps for debloating purposes
    private val extraUserPackages = listOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.google.android.youtube",
        "com.google.android.youtube.tv",
        "com.google.android.apps.youtube.music",
        "com.google.android.apps.youtube.kids",
        "com.google.android.gms",
        "com.google.android.googlequicksearchbox",
        "com.google.android.apps.maps",
        "com.zhiliaoapp.musically", // TikTok
        "com.ubercab",
        "com.facebook.katana",
        "com.instagram.android",
        "com.snapchat.android",
        "com.whatsapp",
        "com.twitter.android",
        "com.netflix.mediaclient",
        "com.spotify.music"
    )

    // Completes when the UAD list has been fetched (or failed); app categories depend on it
    private var uadJob: Job? = null

    init {
        checkCapabilities()
        uadJob = fetchUadList()
    }

    /** Re-check this when the Shizuku service becomes available or grants permission. */
    fun refreshCapabilities() {
        checkCapabilities()
    }

    private fun checkCapabilities() {
        viewModelScope.launch(Dispatchers.IO) {
            _isRooted.value = isDeviceRooted()
            _hasShizuku.value = try {
                Shizuku.pingBinder() &&
                    Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun fetchUadList(): Job {
        return viewModelScope.launch(Dispatchers.IO) {
            try {
                val uadUrl = "https://raw.githubusercontent.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation/refs/heads/main/resources/assets/uad_lists.json"
                val text = URL(uadUrl).readText()
                val root = JSONObject(text)
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val obj = root.optJSONObject(key) ?: continue
                    val removal = obj.optString("removal", "")
                    val desc = obj.optString("description", "")
                    if (removal == "Recommended" || removal == "Advanced") {
                        removalMap[key] = removal
                        descriptionMap[key] = desc
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun loadApps(packageManager: PackageManager) {
        // IO dispatcher: with QUERY_ALL_PACKAGES this lists hundreds of packages and loads every label
        viewModelScope.launch(Dispatchers.IO) {
            // Wait briefly for the UAD list so system apps aren't all categorised EXTREME by a race
            withTimeoutOrNull(8_000L) { uadJob?.join() }
            val installedApps = packageManager.getInstalledPackages(PackageManager.GET_META_DATA)
            val appList = installedApps.map { packageInfo ->
                val appInfo = packageInfo.applicationInfo!!
                val label = appInfo.loadLabel(packageManager).toString()
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val pkg = packageInfo.packageName
                val category = when {
                    !isSystem -> AppCategory.SAFE
                    pkg in extraUserPackages -> AppCategory.SAFE
                    removalMap.containsKey(pkg) -> AppCategory.CAUTION
                    else -> AppCategory.EXTREME
                }
                val desc = descriptionMap[pkg] ?: if (pkg in extraUserPackages) "Common user app" else ""
                AppInfo(
                    packageName = pkg,
                    label = label,
                    isSystem = isSystem,
                    category = category,
                    description = desc
                )
            }.sortedBy { it.label }
            _apps.value = appList
        }
    }

    fun removeApp(packageName: String) {
        _apps.value = _apps.value.filter { it.packageName != packageName }
    }

    suspend fun inspectExtraPackages(packageManager: PackageManager): List<PackageDebugInfo> {
        return withContext(Dispatchers.IO) {
            val installed = packageManager.getInstalledPackages(PackageManager.GET_META_DATA)
                .associateBy { it.packageName }

            extraUserPackages.map { pkg ->
                val pInfo = installed[pkg]
                val installedFlag = pInfo != null
                val appInfo = pInfo?.applicationInfo
                val isSystemFlag = appInfo?.let { (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 } ?: false
                val category = when {
                    pInfo == null -> "missing"
                    !isSystemFlag -> "SAFE"
                    removalMap.containsKey(pkg) -> "CAUTION"
                    else -> "EXTREME"
                }
                val hasLauncher = packageManager.getLaunchIntentForPackage(pkg) != null
                PackageDebugInfo(
                    packageName = pkg,
                    installed = installedFlag,
                    isSystem = isSystemFlag,
                    category = category,
                    hasLauncher = hasLauncher
                )
            }
        }
    }

    suspend fun uninstallApp(context: Context, app: AppInfo, recoverable: Boolean = false): UninstallResult {
        android.util.Log.d("DebloatVM", "uninstallApp called for ${app.packageName}, system=${app.isSystem}, recoverable=$recoverable")
        // If we have elevated rights, prefer using pm uninstall directly for all packages
        if (_hasShizuku.value) {
            return if (uninstallWithShizuku(app.packageName, recoverable)) UninstallResult.REMOVED else UninstallResult.FAILED
        } else if (_isRooted.value) {
            return if (uninstallWithRoot(app.packageName, recoverable)) UninstallResult.REMOVED else UninstallResult.FAILED
        }

        // No elevation available: handle user apps via intent, system apps cannot be removed
        if (!app.isSystem) {
            // Launch uninstall prompt
            val deleteIntent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:${app.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val uninstallPkgIntent = Intent(Intent.ACTION_UNINSTALL_PACKAGE).apply {
                data = Uri.parse("package:${app.packageName}")
                putExtra(Intent.EXTRA_RETURN_RESULT, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                withContext(Dispatchers.Main) {
                    context.startActivity(uninstallPkgIntent)
                }
                return UninstallResult.STARTED
            } catch (e: Exception) {
                android.util.Log.w("DebloatVM", "uninstall intent failed, falling back: ${e.message}")
                try {
                    withContext(Dispatchers.Main) {
                        context.startActivity(deleteIntent)
                    }
                    return UninstallResult.STARTED
                } catch (ex: Exception) {
                    android.util.Log.e("DebloatVM", "fallback uninstall intent failed: ${ex.message}", ex)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Unable to start uninstall for ${app.packageName}: ${ex.message}", Toast.LENGTH_LONG).show()
                    }
                    return UninstallResult.FAILED
                }
            }
        } else {
            // system app without root/Shizuku
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "Cannot uninstall system app without root or Shizuku", Toast.LENGTH_LONG).show()
            }
            return UninstallResult.FAILED
        }
    }

    private fun uninstallWithShizuku(packageName: String, recoverable: Boolean): Boolean {
        // This is the same command used by `adb shell`: remove the package for the
        // owner user instead of attempting to delete its read-only system APK.
        // It works for both ordinary and preinstalled packages and remains reversible
        // for a preinstalled package via `cmd package install-existing --user 0`.
        val cmd = arrayOf("cmd", "package", "uninstall", "--user", "0", packageName)
        return try {
            val process = Shizuku.newProcess(cmd, null, null)
            val output = process.inputStream.bufferedReader().use { it.readText().trim() }
            val error = process.errorStream.bufferedReader().use { it.readText().trim() }
            val exitCode = process.waitFor()
            val succeeded = exitCode == 0 && output.contains("Success", ignoreCase = true)
            if (!succeeded) {
                android.util.Log.w(
                    "DebloatVM",
                    "Shizuku uninstall failed for $packageName (exit=$exitCode): $output $error"
                )
            }
            succeeded
        } catch (e: Exception) {
            android.util.Log.e("DebloatVM", "Shizuku uninstall failed for $packageName", e)
            false
        }
    }

    private fun uninstallWithRoot(packageName: String, recoverable: Boolean): Boolean {
        // Match the Shizuku/ADB behavior: system packages are removed for user 0,
        // not physically deleted from the read-only system partition.
        return try {
            val cmd = "cmd package uninstall --user 0 $packageName"
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
            val output = process.inputStream.bufferedReader().use { it.readText().trim() }
            val error = process.errorStream.bufferedReader().use { it.readText().trim() }
            val exitCode = process.waitFor()
            val succeeded = exitCode == 0 && output.contains("Success", ignoreCase = true)
            if (!succeeded) {
                android.util.Log.w(
                    "DebloatVM",
                    "Root uninstall failed for $packageName (exit=$exitCode): $output $error"
                )
            }
            succeeded
        } catch (e: Exception) {
            android.util.Log.e("DebloatVM", "Root uninstall failed for $packageName", e)
            false
        }
    }

    fun setShowSystemApps(show: Boolean) {
        _showSystemApps.value = show
    }

    private fun isDeviceRooted(): Boolean {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "echo test"))
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val output = reader.readLine()
            process.waitFor()
            output == "test"
        } catch (e: Exception) {
            false
        }
    }
}
