package com.wifihires.audio.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.wifihires.audio.BuildConfig
import com.wifihires.audio.MainActivity
import com.wifihires.audio.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val version: String,
    val tagName: String,
    val title: String,
    val notes: String,
    val apkDownloadUrl: String,
    val apkName: String,
    val apkSizeBytes: Long,
    val htmlUrl: String
)

data class UpdateUiState(
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val checking: Boolean = false,
    val available: UpdateInfo? = null,
    val dismissedVersion: String? = null,
    val downloading: Boolean = false,
    val downloadProgress: Int = 0,
    val downloadedFile: File? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val showDialog: Boolean = false,
    val awaitingInstallPermission: Boolean = false
)

object AppUpdater {
    private const val TAG = "AppUpdater"
    const val GITHUB_REPO = "doanlongarx/wifi-hires-bridge"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
    private const val UPDATE_CHANNEL_ID = "wifi_hires_updates"
    private const val UPDATE_NOTIF_ID = 1099
    private const val PREFS_NAME = "wifi_hires_updater"
    private const val KEY_DISMISSED_VERSION = "dismissed_version"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    @Volatile private var checkedThisSession = false
    @Volatile private var pendingInstallFile: File? = null

    fun init(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val dismissed = prefs.getString(KEY_DISMISSED_VERSION, null)
        _state.update { it.copy(dismissedVersion = dismissed) }
    }

    fun checkForUpdate(context: Context, manual: Boolean = false, notifyIfNew: Boolean = true) {
        if (!manual && checkedThisSession) return
        if (_state.value.checking || _state.value.downloading) return
        checkedThisSession = true

        val appCtx = context.applicationContext
        init(appCtx)

        _state.update {
            it.copy(
                checking = true,
                errorMessage = null,
                statusMessage = if (manual) "Đang kiểm tra bản mới trên GitHub..." else it.statusMessage
            )
        }

        scope.launch {
            try {
                val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "WiFi-HiRes-Bridge/${BuildConfig.VERSION_NAME}")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val msg = if (code == 404) "Chưa có bản phát hành trên GitHub" else "Lỗi máy chủ GitHub (HTTP $code)"
                    _state.update {
                        it.copy(
                            checking = false,
                            errorMessage = if (manual) msg else null,
                            statusMessage = null
                        )
                    }
                    conn.disconnect()
                    return@launch
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                conn.disconnect()

                val info = parseReleaseJson(body)
                if (info == null) {
                    _state.update {
                        it.copy(
                            checking = false,
                            errorMessage = if (manual) "Không tìm thấy tệp APK trong bản phát hành" else null,
                            statusMessage = null
                        )
                    }
                    return@launch
                }

                val hasNewer = isNewerVersion(info.version, BuildConfig.VERSION_NAME)
                if (hasNewer) {
                    val shouldClearDismiss = manual || (_state.value.dismissedVersion != info.version)
                    if (shouldClearDismiss) {
                        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit().remove(KEY_DISMISSED_VERSION).apply()
                    }
                    _state.update {
                        it.copy(
                            checking = false,
                            available = info,
                            dismissedVersion = if (shouldClearDismiss) null else it.dismissedVersion,
                            showDialog = manual || it.showDialog,
                            statusMessage = "Có phiên bản mới v${info.version}",
                            errorMessage = null
                        )
                    }
                    if (notifyIfNew) {
                        showUpdateNotification(appCtx, info)
                    }
                } else {
                    _state.update {
                        it.copy(
                            checking = false,
                            available = null,
                            statusMessage = if (manual) "Bạn đang dùng bản mới nhất (v${BuildConfig.VERSION_NAME})" else null,
                            errorMessage = null
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Update check failed: ${e.message}")
                _state.update {
                    it.copy(
                        checking = false,
                        errorMessage = if (manual) "Không kết nối được GitHub (${e.javaClass.simpleName})" else null,
                        statusMessage = null
                    )
                }
            }
        }
    }

    fun openDialog() {
        _state.update { it.copy(showDialog = true) }
    }

    fun dismissDialog() {
        _state.update { it.copy(showDialog = false) }
    }

    fun dismissBanner(context: Context) {
        val ver = _state.value.available?.version ?: return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_DISMISSED_VERSION, ver).apply()
        _state.update { it.copy(dismissedVersion = ver, showDialog = false) }
    }

    fun downloadAndInstall(context: Context, info: UpdateInfo) {
        if (_state.value.downloading) return
        val appCtx = context.applicationContext
        _state.update {
            it.copy(
                downloading = true,
                downloadProgress = 0,
                downloadedFile = null,
                errorMessage = null,
                statusMessage = "Đang tải v${info.version}...",
                showDialog = true
            )
        }

        scope.launch {
            var conn: HttpURLConnection? = null
            try {
                val updatesDir = File(appCtx.cacheDir, "updates").apply { mkdirs() }
                // Clean old cached APKs
                updatesDir.listFiles()?.forEach { f -> if (f.name.endsWith(".apk")) f.delete() }
                val safeName = info.apkName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val outFile = File(updatesDir, safeName.ifBlank { "WiFi-HiRes-Bridge-update.apk" })

                conn = followRedirects(info.apkDownloadUrl)
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code")
                }
                val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: info.apkSizeBytes
                var downloaded = 0L
                var lastPct = -1

                conn.inputStream.use { inp ->
                    FileOutputStream(outFile).use { out ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = inp.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            downloaded += n
                            if (totalBytes > 0L) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    _state.update { it.copy(downloadProgress = pct) }
                                }
                            }
                        }
                    }
                }

                if (!outFile.exists() || outFile.length() < 100_000L) {
                    throw IllegalStateException("Tệp APK tải về không hợp lệ")
                }

                pendingInstallFile = outFile
                _state.update {
                    it.copy(
                        downloading = false,
                        downloadProgress = 100,
                        downloadedFile = outFile,
                        statusMessage = "Tải xong! Đang mở trình cài đặt..."
                    )
                }
                launchInstaller(context, outFile)
            } catch (e: Exception) {
                Log.e(TAG, "Download update failed: ${e.message}", e)
                _state.update {
                    it.copy(
                        downloading = false,
                        errorMessage = "Tải cập nhật thất bại: ${e.message}",
                        statusMessage = null
                    )
                }
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }
    }

    fun resumePendingInstallIfPermitted(context: Context) {
        val file = pendingInstallFile ?: _state.value.downloadedFile ?: return
        if (!_state.value.awaitingInstallPermission) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()) {
            _state.update { it.copy(awaitingInstallPermission = false) }
            launchInstaller(context, file)
        }
    }

    fun installDownloaded(context: Context) {
        val file = _state.value.downloadedFile ?: pendingInstallFile ?: return
        launchInstaller(context, file)
    }

    fun openReleasePage(context: Context, info: UpdateInfo) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(info.htmlUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }

    private fun launchInstaller(context: Context, apkFile: File) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                _state.update {
                    it.copy(
                        awaitingInstallPermission = true,
                        statusMessage = "Vui lòng bật 'Cho phép từ nguồn này' rồi quay lại để cài đặt v${it.available?.version ?: ""}"
                    )
                }
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(permIntent)
                return
            }

            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
        } catch (e: Exception) {
            Log.e(TAG, "launchInstaller failed: ${e.message}", e)
            _state.update {
                it.copy(
                    errorMessage = "Không mở được trình cài đặt: ${e.message}"
                )
            }
        }
    }

    private fun followRedirects(initialUrl: String): HttpURLConnection {
        var current = initialUrl
        repeat(6) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 10000
                readTimeout = 30000
                setRequestProperty("User-Agent", "WiFi-HiRes-Bridge/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in 301..303 || code == 307 || code == 308) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Redirect location missing")
                current = loc
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects")
    }

    private fun showUpdateNotification(context: Context, info: UpdateInfo) {
        try {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    UPDATE_CHANNEL_ID,
                    "Cập nhật ứng dụng",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Thông báo khi có phiên bản Wi-Fi Hi-Res Bridge mới trên GitHub"
                }
                nm.createNotificationChannel(ch)
            }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                putExtra("open_update_dialog", true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                UPDATE_NOTIF_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val body = info.notes.lineSequence()
                .map { it.trim().trimStart('-', '*', '•', ' ') }
                .firstOrNull { it.isNotBlank() }
                ?: "Chạm để tải và cài đặt trực tiếp trong ứng dụng."

            val notif = NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("Có bản mới Wi-Fi Hi-Res v${info.version}")
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            nm.notify(UPDATE_NOTIF_ID, notif)
        } catch (e: Exception) {
            Log.w(TAG, "Notification failed: ${e.message}")
        }
    }

    /**
     * Parses GitHub Release JSON payload and picks the APK asset.
     */
    fun parseReleaseJson(jsonStr: String): UpdateInfo? {
        return try {
            val obj = JSONObject(jsonStr)
            if (obj.optBoolean("draft", false)) return null
            val tagName = obj.optString("tag_name", "").trim()
            if (tagName.isBlank()) return null
            val cleanVersion = normalizeVersion(tagName)
            val title = obj.optString("name", tagName).ifBlank { tagName }
            val notes = obj.optString("body", "").trim()
            val htmlUrl = obj.optString("html_url", "https://github.com/$GITHUB_REPO/releases/latest")

            val assets = obj.optJSONArray("assets") ?: return null
            var bestUrl = ""
            var bestName = ""
            var bestSize = 0L

            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name", "")
                val dl = a.optString("browser_download_url", "")
                val sz = a.optLong("size", 0L)
                if (name.endsWith(".apk", ignoreCase = true) && dl.isNotBlank()) {
                    if (bestUrl.isBlank() || name.contains("WiFi-HiRes", ignoreCase = true)) {
                        bestUrl = dl
                        bestName = name
                        bestSize = sz
                    }
                }
            }
            if (bestUrl.isBlank()) return null

            UpdateInfo(
                version = cleanVersion,
                tagName = tagName,
                title = title,
                notes = notes,
                apkDownloadUrl = bestUrl,
                apkName = bestName,
                apkSizeBytes = bestSize,
                htmlUrl = htmlUrl
            )
        } catch (_: Exception) {
            null
        }
    }

    fun normalizeVersion(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V").substringBefore('-').trim()
    }

    /**
     * Returns true when [remoteVersion] is strictly newer than [currentVersion] (numeric semver comparison).
     */
    fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
        val rParts = normalizeVersion(remoteVersion).split('.').mapNotNull { it.toIntOrNull() }
        val cParts = normalizeVersion(currentVersion).split('.').mapNotNull { it.toIntOrNull() }
        if (rParts.isEmpty()) return false
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }
}
