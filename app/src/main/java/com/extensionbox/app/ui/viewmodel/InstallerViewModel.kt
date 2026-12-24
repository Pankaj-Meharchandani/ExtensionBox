package com.extensionbox.app.ui.viewmodel

import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

sealed interface InstallState {
    data object Idle : InstallState
    data class Preparing(val message: String) : InstallState
    data object AwaitingConfirmation : InstallState
    data class Success(val message: String) : InstallState
    data class Failure(val message: String) : InstallState
}

/** Installs regular APKs and archives that contain a base APK and optional split APKs. */
class InstallerViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val INSTALL_STATUS_ACTION = "com.extensionbox.app.INSTALL_STATUS"
    }

    private val appContext = application.applicationContext
    private val _state = MutableStateFlow<InstallState>(InstallState.Idle)
    val state: StateFlow<InstallState> = _state.asStateFlow()

    private val _usingShizuku = MutableStateFlow(false)
    val usingShizuku: StateFlow<Boolean> = _usingShizuku.asStateFlow()

    private var statusReceiver: BroadcastReceiver? = null

    init {
        refreshShizuku()
    }

    fun refreshShizuku() {
        _usingShizuku.value = try {
            Shizuku.pingBinder() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
    }

    fun install(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            _state.value = InstallState.Preparing("Preparing package files…")
            try {
                // Use PackageInstaller for a single APK. This is the same reliable
                // session-based path used for split packages and does not depend on
                // the device having an external ACTION_INSTALL_PACKAGE handler.
                if (uris.size == 1 && displayName(uris.single()).endsWith(".apk", ignoreCase = true)) {
                    installSingleApkWithPackageInstaller(uris.single())
                    return@launch
                }

                val apkFiles = prepareApks(uris)
                if (apkFiles.isEmpty()) error("No APK files found in the selected package.")

                if (isShizukuAvailable()) {
                    _state.value = InstallState.Preparing("Installing with Shizuku…")
                    installWithShizuku(apkFiles)
                    _state.value = InstallState.Success("Installed with Shizuku")
                } else {
                    _state.value = InstallState.Preparing("Opening Android's install confirmation…")
                    installWithPackageInstaller(apkFiles)
                }
            } catch (e: Exception) {
                android.util.Log.e("InstallerVM", "Package install failed", e)
                _state.value = InstallState.Failure(e.message ?: "Could not install the selected package.")
            }
        }
    }

    private fun installSingleApkWithPackageInstaller(uri: Uri) {
        installWithPackageInstaller { session ->
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                session.openWrite("base.apk", 0, -1).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            } ?: error("Unable to open the selected APK.")
        }
    }

    fun clearMessage() {
        _state.value = InstallState.Idle
    }

    private fun prepareApks(uris: List<Uri>): List<File> {
        val names = uris.map { displayName(it) }
        if (names.any { it.endsWith(".aab", ignoreCase = true) }) {
            error("AAB files are app bundles, not installable APKs. Build an .apks archive with bundletool first, then select that file.")
        }
        val archiveSelections = names.count { isArchive(it) }
        if (archiveSelections > 0 && uris.size > 1) {
            error("Select one APK archive, or select the base APK and its split APK files together.")
        }

        val workDir = File(appContext.cacheDir, "installer/${System.currentTimeMillis()}").apply { mkdirs() }
        return if (archiveSelections == 1) {
            extractApks(uris.single(), workDir).sortedBy { if (it.name.equals("base.apk", true)) 0 else 1 }
        } else {
            uris.mapIndexed { index, uri ->
                val name = names[index]
                if (!name.endsWith(".apk", ignoreCase = true)) {
                    error("Unsupported file: $name. Choose APK, APKS, APKM, XAPK, or a ZIP containing APK files.")
                }
                copyUri(uri, File(workDir, safeApkName(name)))
            }
        }
    }

    private fun isArchive(name: String): Boolean = listOf(".apks", ".apkm", ".xapk", ".zip")
        .any { name.endsWith(it, ignoreCase = true) }

    private fun extractApks(uri: Uri, directory: File): List<File> {
        val apks = mutableListOf<File>()
        appContext.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.endsWith(".apk", ignoreCase = true)) {
                        val output = File(directory, safeApkName(entry.name.substringAfterLast('/')))
                        FileOutputStream(output).use { zip.copyTo(it) }
                        apks += output
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } ?: error("Unable to open the selected file.")
        if (apks.isEmpty()) error("This archive does not contain any APK files.")
        return apks
    }

    private fun copyUri(uri: Uri, output: File): File {
        appContext.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(output).use { input.copyTo(it) }
        } ?: error("Unable to open the selected APK.")
        return output
    }

    private fun displayName(uri: Uri): String {
        var name: String? = null
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor: Cursor ->
            if (cursor.moveToFirst()) name = cursor.getString(0)
        }
        return name ?: uri.lastPathSegment ?: "package.apk"
    }

    private fun safeApkName(name: String): String {
        val clean = name.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
        return if (clean.endsWith(".apk", true)) clean else "$clean.apk"
    }

    private fun isShizukuAvailable(): Boolean {
        refreshShizuku()
        return _usingShizuku.value
    }

    private fun installWithShizuku(apkFiles: List<File>) {
        val create = runShizuku("cmd", "package", "install-create", "-r")
        if (create.exitCode != 0 || !create.output.contains("Success", ignoreCase = true)) {
            error("Shizuku could not create an install session: ${create.message}")
        }
        val sessionId = Regex("\\[(\\d+)]").find(create.output)?.groupValues?.get(1)
            ?: error("Shizuku returned an invalid install session: ${create.output}")

        try {
            apkFiles.forEachIndexed { index, file ->
                val write = Shizuku.newProcess(
                    arrayOf("cmd", "package", "install-write", "-S", file.length().toString(), sessionId, installName(file, index), "-"),
                    null,
                    null
                )
                file.inputStream().use { input -> write.outputStream.use { input.copyTo(it) } }
                val output = write.inputStream.bufferedReader().use { it.readText().trim() }
                val error = write.errorStream.bufferedReader().use { it.readText().trim() }
                val exitCode = write.waitFor()
                if (exitCode != 0 || !output.contains("Success", ignoreCase = true)) {
                    error("Shizuku could not write ${file.name}: ${listOf(output, error).filter { it.isNotBlank() }.joinToString(" ")}")
                }
            }

            val commit = runShizuku("cmd", "package", "install-commit", sessionId)
            if (commit.exitCode != 0 || !commit.output.contains("Success", ignoreCase = true)) {
                error("Shizuku could not install the package: ${commit.message}")
            }
        } catch (e: Exception) {
            runShizuku("cmd", "package", "install-abandon", sessionId)
            throw e
        }
    }

    private fun runShizuku(vararg command: String): CommandResult {
        val process = Shizuku.newProcess(command, null, null)
        val output = process.inputStream.bufferedReader().use { it.readText().trim() }
        val error = process.errorStream.bufferedReader().use { it.readText().trim() }
        return CommandResult(process.waitFor(), output, error)
    }

    private fun installWithPackageInstaller(apkFiles: List<File>) {
        installWithPackageInstaller { session ->
            apkFiles.forEachIndexed { index, file ->
                file.inputStream().use { input ->
                    session.openWrite(installName(file, index), 0, file.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
            }
        }
    }

    private fun installWithPackageInstaller(writeSession: (PackageInstaller.Session) -> Unit) {
        unregisterStatusReceiver()
        val installer = appContext.packageManager.packageInstaller
        val sessionId = installer.createSession(
            PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        )
        try {
            installer.openSession(sessionId).use { session ->
                writeSession(session)
                registerStatusReceiver()
                val statusIntent = Intent(INSTALL_STATUS_ACTION).setPackage(appContext.packageName)
                val pendingIntent = PendingIntent.getBroadcast(
                    appContext,
                    sessionId,
                    statusIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                )
                session.commit(pendingIntent.intentSender)
            }
        } catch (e: Exception) {
            installer.abandonSession(sessionId)
            unregisterStatusReceiver()
            throw e
        }
    }

    /** PackageInstaller requires the base APK to be staged as base.apk. */
    private fun installName(file: File, index: Int): String = when {
        index == 0 || file.name.equals("base.apk", ignoreCase = true) -> "base.apk"
        file.name.startsWith("split_", ignoreCase = true) -> file.name
        else -> "split_$index.apk"
    }

    private fun registerStatusReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        _state.value = InstallState.AwaitingConfirmation
                        @Suppress("DEPRECATION")
                        val confirmation = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                        confirmation?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        if (confirmation != null) context.startActivity(confirmation)
                        else _state.value = InstallState.Failure("Android did not provide an install confirmation screen.")
                    }
                    PackageInstaller.STATUS_SUCCESS -> {
                        _state.value = InstallState.Success("App installed")
                        unregisterStatusReceiver()
                    }
                    else -> {
                        _state.value = InstallState.Failure(
                            intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Android could not install the package."
                        )
                        unregisterStatusReceiver()
                    }
                }
            }
        }
        statusReceiver = receiver
        ContextCompat.registerReceiver(
            appContext,
            receiver,
            IntentFilter(INSTALL_STATUS_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun unregisterStatusReceiver() {
        statusReceiver?.let {
            try {
                appContext.unregisterReceiver(it)
            } catch (_: IllegalArgumentException) {
                // Already unregistered after a final install status.
            }
        }
        statusReceiver = null
    }

    override fun onCleared() {
        unregisterStatusReceiver()
        super.onCleared()
    }

    private data class CommandResult(val exitCode: Int, val output: String, val error: String) {
        val message: String get() = listOf(output, error).filter { it.isNotBlank() }.joinToString(" ")
    }
}
