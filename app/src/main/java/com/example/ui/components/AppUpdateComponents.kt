package com.example.ui.components

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.cloud.AppReleaseConfig
import com.example.ui.theme.*
import com.example.util.AppUpdateHelper
import com.example.util.Formatters
import com.example.util.QrCodeGenerator

@Composable
fun AppUpdateAvailableDialog(
    release: AppReleaseConfig,
    onDismiss: () -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    var isDownloading by remember { mutableStateOf(false) }
    var activeDownloadId by remember { mutableStateOf(-1L) }
    var isReadyToInstall by remember { mutableStateOf(false) }
    var downloadError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(activeDownloadId) {
        if (activeDownloadId <= 0L) return@DisposableEffect onDispose {}
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
                if (id == activeDownloadId) {
                    isDownloading = false
                    isReadyToInstall = true
                    onNotify("Unduhan selesai. Membuka konfirmasi instalasi...")
                    AppUpdateHelper.launchApkInstaller(context).onSuccess { launched ->
                        if (!launched) {
                            onNotify("Aktifkan izin 'Instal aplikasi tidak dikenal' untuk MY RIMUT, lalu tekan Instal Sekarang.")
                        }
                    }.onFailure { err ->
                        downloadError = err.message ?: "Gagal membuka installer APK."
                    }
                }
            }
        }
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(receiver, filter)
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    val hasDirectApk = AppUpdateHelper.isSafeHttpsUrl(release.apkDownloadUrl)
    val hasWebPage = AppUpdateHelper.isSafeHttpsUrl(release.webPageUrl)

    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        icon = {
            Icon(
                Icons.Outlined.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
     title = {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            "Pembaruan Aplikasi Tersedia",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )

        StatusPill(
            text = "v${BuildConfig.VERSION_NAME} → v${release.latestVersionName}",
            containerColor = Gold50,
            contentColor = Gold700
        )
        val sizeText = AppUpdateHelper.formatApkSize(release.apkSizeBytes, release.apkSizeLabel)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusPill(
                text = if (release.isForceUpdate) "Wajib (Opsional Ditunda)" else "Opsional",
                containerColor = if (release.isForceUpdate) Gold50 else Emerald50,
                contentColor = if (release.isForceUpdate) Gold700 else Emerald800
            )
            if (sizeText.isNotBlank()) {
                StatusPill(
                    text = sizeText,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
},
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (release.releaseNotes.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Yang Baru di Versi ${release.latestVersionName}:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text(release.releaseNotes, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                val sizeLabel = AppUpdateHelper.formatApkSize(release.apkSizeBytes, release.apkSizeLabel)
                val metaParts = buildList {
                    if (release.publishedDate.isNotBlank()) add("Tanggal rilis: ${release.publishedDate}")
                    add("Kode versi: ${release.latestVersionCode}")
                    if (sizeLabel.isNotBlank()) add("Ukuran: $sizeLabel")
                }
                Text(
                    metaParts.joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (isDownloading) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(
                            "Mengunduh APK pembaruan... Lihat progres di notifikasi HP.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                downloadError?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = StatusDanger)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isDownloading && (hasDirectApk || hasWebPage),
                onClick = {
                    downloadError = null
                    when {
                        isReadyToInstall -> {
                            AppUpdateHelper.launchApkInstaller(context).onSuccess { launched ->
                                if (!launched) {
                                    onNotify("Aktifkan izin 'Instal aplikasi tidak dikenal', lalu coba lagi.")
                                }
                            }.onFailure { err ->
                                downloadError = err.message
                            }
                        }
                        hasDirectApk -> {
                            AppUpdateHelper.enqueueApkDownload(context, release).onSuccess { dlId ->
                                activeDownloadId = dlId
                                isDownloading = true
                                onNotify("Mulai mengunduh MY RIMUT v${release.latestVersionName}...")
                            }.onFailure { err ->
                                downloadError = err.message
                                if (hasWebPage) AppUpdateHelper.openUrlInBrowser(context, release.webPageUrl)
                            }
                        }
                        hasWebPage -> {
                            AppUpdateHelper.openUrlInBrowser(context, release.webPageUrl)
                                .onFailure { err -> downloadError = err.message }
                        }
                    }
                },
                modifier = Modifier.testTag("btn_confirm_app_update")
            ) {
                Text(
                    when {
                        isReadyToInstall -> "Instal Sekarang"
                        isDownloading -> "Mengunduh..."
                        hasDirectApk -> "Unduh & Instal"
                        else -> "Buka Web Download"
                    }
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (hasWebPage && hasDirectApk) {
                    TextButton(
                        onClick = {
                            AppUpdateHelper.openUrlInBrowser(context, release.webPageUrl)
                                .onFailure { onNotify(it.message ?: "Gagal membuka browser.") }
                        },
                        modifier = Modifier.testTag("btn_open_update_browser")
                    ) {
                        Text("Browser")
                    }
                }
                if (!isDownloading) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("btn_dismiss_app_update")
                    ) {
                        Text( "Lewati")
                    }
                }
            }
        }
    )
}

@Composable
fun AppShareAndUpdateCard(
    release: AppReleaseConfig?,
    isChecking: Boolean,
    updateStatusNote: String,
    onCheckUpdate: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val shareUrl = release?.webPageUrl?.takeIf { AppUpdateHelper.isSafeHttpsUrl(it) }
        ?: release?.apkDownloadUrl?.takeIf { AppUpdateHelper.isSafeHttpsUrl(it) }
        ?: ""
    val hasUpdate = release?.isSharedToUsers == true && AppUpdateHelper.isUpdateAvailable(release)
    val qrBitmap = remember(shareUrl) {
        if (shareUrl.isNotBlank()) QrCodeGenerator.generate(shareUrl, sizePx = 420) else null
    }

    ElevatedCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Bagikan & Pembaruan APK", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                val (badgeBg, badgeFg, badgeText) = when {
                    hasUpdate -> Triple(Gold50, Gold700, "Update v${release?.latestVersionName}")
                    shareUrl.isNotBlank() -> Triple(Emerald50, Emerald800, "Terbaru")
                    else -> Triple(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, "Belum Diatur")
                }
                StatusPill(badgeText, badgeBg, badgeFg)
            }

            val cardSizeText = release?.let { AppUpdateHelper.formatApkSize(it.apkSizeBytes, it.apkSizeLabel) }.orEmpty()
            val cardReleaseMeta = if (hasUpdate && release != null) {
                buildList {
                    if (cardSizeText.isNotBlank()) add("Ukuran: $cardSizeText")
                    if (release.publishedDate.isNotBlank()) add("Rilis: ${release.publishedDate}")
                    add(if (release.isForceUpdate) "Pembaruan Wajib (dapat ditunda)" else "Pembaruan Opsional")
                }.joinToString(" • ")
            } else ""
            Text(
                buildList {
                    add("Versi terpasang: v${BuildConfig.VERSION_NAME} (Kode ${BuildConfig.VERSION_CODE})")
                    if (cardReleaseMeta.isNotBlank()) add(cardReleaseMeta)
                    if (updateStatusNote.isNotBlank()) add(updateStatusNote)
                }.joinToString("\n"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (qrBitmap != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = PureWhite,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "QR Code link download APK MY RIMUT",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(168.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(PureWhite)
                                .testTag("img_apk_share_qr")
                        )
                        Text(
                            "Pindai untuk unduh APK gratis tanpa Google Play",
                            style = MaterialTheme.typography.labelSmall,
                            color = Emerald900,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            shareUrl,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Tautan web GitHub Pages & QR Code akan otomatis tampil setelah Super Admin menyimpan URL rilis pada panel di bawah.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (hasUpdate) {
                Button(
                    onClick = onOpenUpdateDialog,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_open_update_dialog")
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Unduh Pembaruan v${release?.latestVersionName}")
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onCheckUpdate,
                    enabled = !isChecking,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("btn_check_app_update")
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(if (isChecking) "Cek..." else "Cek Update", maxLines = 1)
                }
                if (shareUrl.isNotBlank()) {
                    FilledTonalButton(
                        onClick = { AppUpdateHelper.shareDownloadLink(context, release) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("btn_share_apk_link")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Bagikan", maxLines = 1)
                    }
                }
            }

            if (shareUrl.isNotBlank()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cb?.setPrimaryClip(ClipData.newPlainText("Link Download MY RIMUT", shareUrl))
                            onNotify("Tautan download disalin ke clipboard.")
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("btn_copy_apk_link")
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Salin Link", maxLines = 1)
                    }
                    TextButton(
                        onClick = {
                            AppUpdateHelper.openUrlInBrowser(context, shareUrl)
                                .onFailure { onNotify(it.message ?: "Gagal membuka tautan.") }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("btn_open_apk_web")
                    ) {
                        Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Buka Web", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun SuperAdminReleaseManagerCard(
    currentRelease: AppReleaseConfig?,
    onSaveRelease: (AppReleaseConfig) -> Unit,
    onNotify: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var versionName by remember(currentRelease?.latestVersionName) {
        mutableStateOf(currentRelease?.latestVersionName?.ifBlank { BuildConfig.VERSION_NAME } ?: BuildConfig.VERSION_NAME)
    }
    var versionCodeText by remember(currentRelease?.latestVersionCode) {
        mutableStateOf((currentRelease?.latestVersionCode ?: BuildConfig.VERSION_CODE).toString())
    }
    var webPageUrl by remember(currentRelease?.webPageUrl) {
        mutableStateOf(currentRelease?.webPageUrl.orEmpty())
    }
    var apkDownloadUrl by remember(currentRelease?.apkDownloadUrl) {
        mutableStateOf(currentRelease?.apkDownloadUrl.orEmpty())
    }
    var versionJsonUrl by remember(currentRelease?.versionJsonUrl) {
        mutableStateOf(currentRelease?.versionJsonUrl.orEmpty())
    }
    var releaseNotes by remember(currentRelease?.releaseNotes) {
        mutableStateOf(currentRelease?.releaseNotes.orEmpty())
    }
    var isSharedToUsers by remember(currentRelease?.isSharedToUsers) {
        mutableStateOf(currentRelease?.isSharedToUsers ?: false)
    }
    var isForceUpdate by remember(currentRelease?.isForceUpdate) {
        mutableStateOf(currentRelease?.isForceUpdate ?: false)
    }
    val apkSizeDisplay = currentRelease?.let { AppUpdateHelper.formatApkSize(it.apkSizeBytes, it.apkSizeLabel) }.orEmpty()

    ElevatedCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.RocketLaunch, contentDescription = null, tint = Gold700)
                    Column {
                        Text("Panel Rilis APK (Admin & Super Admin)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            if (currentRelease?.isSharedToUsers == true)
                                "Status: Dibagikan — semua akun mendapat pemberitahuan update"
                            else
                                "Status: Disembunyikan — belum ada pemberitahuan ke pengguna",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (currentRelease?.isSharedToUsers == true) Emerald800 else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.testTag("btn_toggle_release_panel")
                ) {
                    Icon(
                        if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "Tutup panel rilis" else "Buka panel rilis"
                    )
                }
            }

            if (expanded) {
                if (currentRelease != null) {
                    val syncParts = buildList {
                        if (apkSizeDisplay.isNotBlank()) add("Ukuran APK: $apkSizeDisplay")
                        if (currentRelease.publishedDate.isNotBlank()) add("Tanggal: ${currentRelease.publishedDate}")
                        add(if (currentRelease.isForceUpdate) "Jenis: Wajib (info)" else "Jenis: Opsional")
                        if (currentRelease.updatedBy.isNotBlank()) add("Sumber: ${currentRelease.updatedBy}")
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Emerald50.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                "Ringkasan Rilis Aktif di Firestore",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Emerald900
                            )
                            Text(
                                syncParts.joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall,
                                color = Emerald800
                            )
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = versionName,
                        onValueChange = { versionName = it },
                        label = { Text("Nama Versi") },
                        placeholder = { Text("1.1.0") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = versionCodeText,
                        onValueChange = { versionCodeText = it.filter { c -> c.isDigit() } },
                        label = { Text("Kode Versi") },
                        placeholder = { Text("2") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = webPageUrl,
                    onValueChange = { webPageUrl = it },
                    label = { Text("URL Halaman Web (GitHub Pages)") },
                    placeholder = { Text("https://username.github.io/my-rimut/") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_release_web_url")
                )
                OutlinedTextField(
                    value = apkDownloadUrl,
                    onValueChange = { apkDownloadUrl = it },
                    label = { Text("URL Download APK Langsung (GitHub Releases)") },
                    placeholder = { Text("https://github.com/user/repo/releases/latest/download/MY-RIMUT.apk") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_release_apk_url")
                )
                OutlinedTextField(
                    value = versionJsonUrl,
                    onValueChange = { versionJsonUrl = it },
                    label = { Text("URL version.json (Opsional, Otomatis Sinkron)") },
                    placeholder = { Text("https://username.github.io/my-rimut/version.json") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_release_json_url")
                )
                OutlinedTextField(
                    value = releaseNotes,
                    onValueChange = { releaseNotes = it },
                    label = { Text("Catatan Pembaruan (Changelog)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSharedToUsers) Emerald50 else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                "Bagikan Update ke Semua Akun",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (isSharedToUsers) Emerald900 else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                if (isSharedToUsers)
                                    "Aktif: pemberitahuan & popup update langsung tampil ke semua akun."
                                else
                                    "Nonaktif: tidak ada popup/notifikasi update ke akun pengguna.",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSharedToUsers) Emerald800 else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isSharedToUsers,
                            onCheckedChange = { isSharedToUsers = it },
                            modifier = Modifier.testTag("switch_share_update_all")
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isForceUpdate) Gold50 else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                "Tandai Pembaruan Wajib (Info)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (isForceUpdate) Gold700 else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                if (isForceUpdate)
                                    "Ditandai Wajib pada label rilis; dialog di aplikasi tetap opsional & bisa ditunda."
                                else
                                    "Ditandai sebagai pembaruan Opsional.",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isForceUpdate) Gold700 else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isForceUpdate,
                            onCheckedChange = { isForceUpdate = it },
                            modifier = Modifier.testTag("switch_force_update_flag")
                        )
                    }
                }
                Button(
                    onClick = {
                        val code = versionCodeText.toIntOrNull() ?: 0
                        val cleanName = versionName.trim()
                        val cleanWeb = webPageUrl.trim()
                        val cleanApk = apkDownloadUrl.trim()
                        val cleanJson = versionJsonUrl.trim().ifBlank {
                            if (cleanWeb.startsWith("https://")) {
                                cleanWeb.trimEnd('/') + "/version.json"
                            } else ""
                        }
                        when {
                            cleanName.isBlank() || code < 1 -> onNotify("Isi nama versi dan kode versi (>= 1) dengan benar.")
                            cleanWeb.isNotBlank() && !AppUpdateHelper.isSafeHttpsUrl(cleanWeb) -> onNotify("URL halaman web harus diawali https://")
                            cleanApk.isNotBlank() && !AppUpdateHelper.isSafeHttpsUrl(cleanApk) -> onNotify("URL APK harus diawali https://")
                            cleanJson.isNotBlank() && !AppUpdateHelper.isSafeHttpsUrl(cleanJson) -> onNotify("URL version.json harus diawali https://")
                            else -> {
                                val sameVersion = currentRelease?.latestVersionCode == code
                                onSaveRelease(
                                    AppReleaseConfig(
                                        latestVersionName = cleanName,
                                        latestVersionCode = code,
                                        webPageUrl = cleanWeb,
                                        apkDownloadUrl = cleanApk,
                                        versionJsonUrl = cleanJson,
                                        releaseNotes = releaseNotes.trim(),
                                        publishedDate = if (sameVersion) {
                                            currentRelease?.publishedDate.orEmpty().ifBlank { Formatters.todayIso() }
                                        } else {
                                            Formatters.todayIso()
                                        },
                                        apkSizeBytes = if (sameVersion) (currentRelease?.apkSizeBytes ?: 0L) else 0L,
                                        apkSizeLabel = if (sameVersion) currentRelease?.apkSizeLabel.orEmpty() else "",
                                        isForceUpdate = isForceUpdate,
                                        isSharedToUsers = isSharedToUsers,
                                        sharedAtLabel = if (isSharedToUsers) Formatters.nowTimestampLabel() else ""
                                    )
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_save_release_config")
                ) {
                    Icon(if (isSharedToUsers) Icons.Outlined.Campaign else Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isSharedToUsers) "Simpan & Bagikan ke Semua Akun" else "Simpan Sebagai Draf (Tanpa Notif)")
                }
            }
        }
    }
}
