package com.nexa.finance

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The latest release, read from Firestore `appConfig/android` (you edit it when you publish):
 *   latestVersionCode (number), latestVersionName (text), apkUrl (https link to the APK),
 *   notes (what's new), minVersionCode (number; versions below it must update).
 */
data class UpdateInfo(val versionCode: Int, val versionName: String, val apkUrl: String, val notes: String, val minVersionCode: Int)

enum class UpdateNeed { NONE, OPTIONAL, REQUIRED }

/** Settings → "Check for updates" bumps this to run a manual check. */
object UpdateCheck { var request by mutableIntStateOf(0) }

object Updater {
    /** Pure decision so it can be unit-tested. A dismissed optional update stays quiet until a newer one. */
    fun need(current: Int, info: UpdateInfo?, dismissed: Int = 0): UpdateNeed = when {
        info == null || !info.apkUrl.startsWith("https://") || info.versionCode <= current -> UpdateNeed.NONE
        current < info.minVersionCode -> UpdateNeed.REQUIRED
        info.versionCode <= dismissed -> UpdateNeed.NONE
        else -> UpdateNeed.OPTIONAL
    }

    fun fromMap(m: Map<String, Any?>?): UpdateInfo? {
        if (m == null) return null
        val code = (m["latestVersionCode"] as? Number)?.toInt() ?: return null
        val url = (m["apkUrl"] as? String)?.trim().orEmpty()
        return UpdateInfo(code, (m["latestVersionName"] as? String).orEmpty().ifBlank { "v$code" }, url,
            (m["notes"] as? String).orEmpty(), (m["minVersionCode"] as? Number)?.toInt() ?: 0)
    }

    suspend fun fetch(context: Context): UpdateInfo? = runCatching {
        val ref = Cloud.db(context).collection("appConfig").document("android")
        val snap = runCatching { ref.get(Source.SERVER).await() }.getOrElse { ref.get(Source.CACHE).await() }
        fromMap(snap.data)
    }.getOrNull()

    private fun prefs(c: Context) = c.getSharedPreferences("updates", Context.MODE_PRIVATE)
    fun dismissed(c: Context) = prefs(c).getInt("dismissed", 0)
    fun dismiss(c: Context, code: Int) = prefs(c).edit().putInt("dismissed", code).apply()

    /** Android 8+: the user allows NEXA to install apps once (system screen). */
    fun canInstall(c: Context) = Build.VERSION.SDK_INT < 26 || c.packageManager.canRequestPackageInstalls()
    fun openInstallPermission(c: Context) {
        if (Build.VERSION.SDK_INT >= 26) c.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    sealed interface Progress {
        data class Downloading(val fraction: Float?) : Progress
        data class Failed(val reason: String) : Progress
        data object Ready : Progress
    }

    /** Downloads the APK into NEXA's own folder (no storage permission), reporting progress. */
    suspend fun download(c: Context, info: UpdateInfo, onProgress: (Progress) -> Unit): File? = withContext(Dispatchers.IO) {
        val dir = c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return@withContext null.also { onProgress(Progress.Failed("No storage available")) }
        dir.listFiles()?.filter { it.name.endsWith(".apk") }?.forEach { it.delete() }   // old downloads
        val file = File(dir, "NEXA-${info.versionName}.apk")
        val dm = c.getSystemService(DownloadManager::class.java)
        val id = dm.enqueue(DownloadManager.Request(Uri.parse(info.apkUrl))
            .setTitle("NEXA ${info.versionName}").setDescription("Downloading update")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationUri(Uri.fromFile(file)))
        while (true) {
            delay(400)
            dm.query(DownloadManager.Query().setFilterById(id)).use { cur ->
                if (!cur.moveToFirst()) { onProgress(Progress.Failed("Download was cancelled")); return@withContext null }
                val status = cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val done = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val total = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        val problem = verify(c, file, info)
                        if (problem != null) { file.delete(); onProgress(Progress.Failed(problem)); return@withContext null }
                        onProgress(Progress.Ready); return@withContext file
                    }
                    DownloadManager.STATUS_FAILED -> { onProgress(Progress.Failed("Download failed. Check your internet and try again.")); return@withContext null }
                    else -> onProgress(Progress.Downloading(if (total > 0) done.toFloat() / total else null))
                }
            }
        }
        @Suppress("UNREACHABLE_CODE") null
    }

    /** Only installs a real NEXA build that is newer and signed with the same key as this one. */
    private fun verify(c: Context, file: File, info: UpdateInfo): String? {
        val pm = c.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(file.path, flags) ?: return "The downloaded file isn't a valid app"
        if (archive.packageName != c.packageName) return "The download isn't NEXA"
        val newCode = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode.toInt() else @Suppress("DEPRECATION") archive.versionCode
        if (newCode <= currentVersionCode(c)) return "The download isn't newer than the version you have"
        if (Build.VERSION.SDK_INT >= 28) {
            val mine = pm.getPackageInfo(c.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
            archive.applicationInfo?.let { it.sourceDir = file.path; it.publicSourceDir = file.path }
            val theirs = archive.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
            if (mine != null && theirs != null && mine != theirs) return "The update is signed with a different key, so Android can't install it over this version"
        }
        return null
    }

    fun install(c: Context, file: File) {
        val uri = FileProvider.getUriForFile(c, "${c.packageName}.updates", file)
        c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun currentVersionCode(c: Context): Int = if (Build.VERSION.SDK_INT >= 28)
        c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode.toInt()
    else @Suppress("DEPRECATION") c.packageManager.getPackageInfo(c.packageName, 0).versionCode
}

/**
 * Checks for a new version when NEXA opens (and when asked from Settings).
 * Optional update: a dialog with Update / Later. Required update: a full screen until updated.
 */
@Composable
fun UpdateGate(checkRequest: Int, onChecked: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<UpdateInfo?>(null) }
    var need by remember { mutableStateOf(UpdateNeed.NONE) }
    var progress by remember { mutableStateOf<Updater.Progress?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    val current = remember { Updater.currentVersionCode(context) }

    LaunchedEffect(checkRequest) {
        val manual = checkRequest > 0
        val fresh = Updater.fetch(context)
        info = fresh
        need = Updater.need(current, fresh, if (manual) 0 else Updater.dismissed(context))
        if (manual) onChecked(when {
            fresh == null -> "Couldn't check for updates. Check your internet."
            need == UpdateNeed.NONE -> "You have the latest version (${BuildConfig.VERSION_NAME})"
            else -> "NEXA ${fresh.versionName} is available"
        })
    }

    fun start() {
        val i = info ?: return
        if (!Updater.canInstall(context)) { Updater.openInstallPermission(context); return }
        file?.let { Updater.install(context, it); return }
        progress = Updater.Progress.Downloading(null)
        scope.launch {
            val f = Updater.download(context, i) { p -> progress = p }
            if (f != null) { file = f; Updater.install(context, f) }
        }
    }

    val i = info ?: return
    when (need) {
        UpdateNeed.NONE -> {}
        UpdateNeed.OPTIONAL -> AlertDialog(
            onDismissRequest = { if (progress !is Updater.Progress.Downloading) { Updater.dismiss(context, i.versionCode); need = UpdateNeed.NONE } },
            icon = { Icon(Icons.Default.SystemUpdate, null, tint = limeText) },
            title = { Text(tr("NEXA %s is available").format(i.versionName)) },
            text = { UpdateBody(i, progress, context) },
            confirmButton = { Button(onClick = { start() }, enabled = progress !is Updater.Progress.Downloading,
                colors = ButtonDefaults.buttonColors(containerColor = lime, contentColor = onLime)) { Text(buttonText(progress, context)) } },
            dismissButton = { TextButton(onClick = { Updater.dismiss(context, i.versionCode); need = UpdateNeed.NONE },
                enabled = progress !is Updater.Progress.Downloading) { Text(tr("Later"), color = muted) } },
            containerColor = card,
        )
        UpdateNeed.REQUIRED -> Box(Modifier.fillMaxSize().background(bg), contentAlignment = Alignment.Center) {
            Column(Modifier.padding(28.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(lime), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.SystemUpdate, null, tint = onLime, modifier = Modifier.size(34.dp)) }
                Text(tr("Please update NEXA"), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = ink)
                Text("This version (${BuildConfig.VERSION_NAME}) is no longer supported. Update to ${i.versionName} to keep using NEXA. Your data stays on your phone.",
                    color = muted, textAlign = TextAlign.Center)
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(card).padding(16.dp)) { UpdateBody(i, progress, context) }
                Button(onClick = { start() }, Modifier.fillMaxWidth().height(52.dp), enabled = progress !is Updater.Progress.Downloading,
                    colors = ButtonDefaults.buttonColors(containerColor = lime, contentColor = onLime)) { Text(buttonText(progress, context), fontWeight = FontWeight.Bold) }
            }
        }
    }
}

private fun buttonText(p: Updater.Progress?, c: Context) = when {
    p is Updater.Progress.Downloading -> "Downloading…"
    !Updater.canInstall(c) -> "Allow install & update"
    p is Updater.Progress.Ready -> "Install"
    p is Updater.Progress.Failed -> "Try again"
    else -> "Update"
}

@Composable
private fun UpdateBody(i: UpdateInfo, p: Updater.Progress?, c: Context) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (i.notes.isNotBlank()) {
            Text(tr("What's new"), fontWeight = FontWeight.SemiBold, color = ink)
            Text(i.notes, color = muted, fontSize = 14.sp)
        }
        when (p) {
            is Updater.Progress.Downloading -> if (p.fraction != null) LinearProgressIndicator(progress = { p.fraction }, Modifier.fillMaxWidth(), color = lime, trackColor = raised)
                else LinearProgressIndicator(Modifier.fillMaxWidth(), color = lime, trackColor = raised)
            is Updater.Progress.Failed -> Text(p.reason, color = coral, fontSize = 13.sp)
            else -> {}
        }
        if (!Updater.canInstall(c)) Text(tr("Android will ask you once to allow NEXA to install updates. Turn it on, then come back."), color = muted, fontSize = 12.sp)
    }
}
