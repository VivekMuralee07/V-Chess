package com.vchess.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.vchess.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

data class UpdateInfo(val version: String, val notes: String, val apkUrl: String, val sizeBytes: Long, val htmlUrl: String)

sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data object UpToDate : UpdateState()
    data class Available(val info: UpdateInfo) : UpdateState()
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState()
    data class ReadyToInstall(val info: UpdateInfo, val file: File) : UpdateState()
    data class Failed(val message: String) : UpdateState()
}

/**
 * In-app updates from GitHub Releases: checks the latest release of the app's repository,
 * downloads the attached APK with progress, and hands it to the system package installer.
 */
object AppUpdater {
    val state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    private val http by lazy { OkHttpClient() }
    private val json = Json { ignoreUnknownKeys = true }

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    suspend fun check(silent: Boolean = false): UpdateState = withContext(Dispatchers.IO) {
        if (!silent) state.value = UpdateState.Checking
        val result = runCatching {
            val req = Request.Builder()
                .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
                .header("Accept", "application/vnd.github+json").build()
            http.newCall(req).execute().use { resp ->
                if (resp.code == 404) return@runCatching UpdateState.UpToDate
                if (!resp.isSuccessful) error("GitHub responded ${resp.code}")
                val o = json.parseToJsonElement(resp.body!!.string()).jsonObject
                val tag = o["tag_name"]!!.jsonPrimitive.content.removePrefix("v")
                val asset = o["assets"]?.jsonArray?.map { it.jsonObject }
                    ?.firstOrNull { it["name"]!!.jsonPrimitive.content.endsWith(".apk") }
                if (asset == null || !isNewer(tag, currentVersion)) UpdateState.UpToDate
                else UpdateState.Available(UpdateInfo(
                    tag, o["body"]?.jsonPrimitive?.content ?: "",
                    asset["browser_download_url"]!!.jsonPrimitive.content,
                    asset["size"]?.jsonPrimitive?.long ?: 0L,
                    o["html_url"]?.jsonPrimitive?.content ?: "",
                ))
            }
        }.getOrElse { UpdateState.Failed(it.message ?: "Update check failed") }
        if (!silent || result is UpdateState.Available) state.value = result
        result
    }

    suspend fun download(context: Context, info: UpdateInfo) = withContext(Dispatchers.IO) {
        state.value = UpdateState.Downloading(info, 0f)
        runCatching {
            val dir = File(context.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val out = File(dir, "V-Chess-${info.version}.apk")
            http.newCall(Request.Builder().url(info.apkUrl).build()).execute().use { resp ->
                if (!resp.isSuccessful) error("Download failed (${resp.code})")
                val body = resp.body!!
                val total = body.contentLength().takeIf { it > 0 } ?: info.sizeBytes
                body.byteStream().use { input ->
                    out.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024); var read: Int; var done = 0L; var lastEmit = 0L
                        while (input.read(buf).also { read = it } >= 0) {
                            output.write(buf, 0, read); done += read
                            if (total > 0 && done - lastEmit > 256 * 1024) {
                                lastEmit = done; state.value = UpdateState.Downloading(info, done / total.toFloat())
                            }
                        }
                    }
                }
            }
            state.value = UpdateState.ReadyToInstall(info, out)
        }.onFailure { state.value = UpdateState.Failed(it.message ?: "Download failed") }
    }

    fun canInstall(context: Context) =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun requestInstallPermission(context: Context) {
        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun isNewer(remote: String, local: String): Boolean {
        fun parts(v: String) = v.split(".", "-").mapNotNull { it.toIntOrNull() }
        val r = parts(remote); val l = parts(local)
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }; val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }
}
