package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import android.widget.Toast
import coil.compose.AsyncImage
import com.example.ui.theme.*
import com.example.ui.viewmodel.ReceiptPreviewData
import com.example.ui.viewmodel.ReceiptTableRow
import com.example.util.ExportHelper
import com.example.util.Formatters

@Composable
fun RimutStatCard(
    title: String,
    value: String,
    subtitle: String? = null,
    icon: ImageVector,
    accent: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.13f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                }
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = RoundedCornerShape(50.dp),
        color = containerColor
    ) {
        Text(
            text = text,
            color = contentColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            maxLines = 1
        )
    }
}

@Composable
fun semanticStatusColors(status: String): Pair<Color, Color> = when (status.lowercase()) {
    "aktif", "hadir", "lunas", "disetujui", "diterima", "terverifikasi", "lancar", "selesai", "tersalurkan", "diterbitkan" -> StatusSuccessBg to StatusSuccess
    "izin", "menunggu", "menunggu verifikasi", "sebagian", "berjalan", "proses", "terjadwal", "sedang menghafal", "sudah disetorkan" -> StatusWarningBg to StatusWarning
    "sakit", "sudah kembali", "alumni" -> StatusInfoBg to StatusInfo
    "ditolak", "tanpa keterangan", "belum lunas", "belum_bayar", "terlambat kembali", "perlu pengulangan", "tidak aktif", "berat" -> StatusDangerBg to StatusDanger
    else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun SearchBarField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String = "Cari data..."
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Cari") },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Default.Close, contentDescription = "Hapus pencarian")
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline
        )
    )
}

@Composable
fun EmptyStateCard(
    title: String,
    description: String,
    icon: ImageVector = Icons.Outlined.Inbox
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun BarMetricChart(
    items: List<Pair<String, Float>>,
    colors: List<Color>,
    modifier: Modifier = Modifier
) {
    val maxVal = (items.maxOfOrNull { it.second } ?: 1f).coerceAtLeast(1f)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
        ) {
            val count = items.size.coerceAtLeast(1)
            val gap = 18.dp.toPx()
            val barWidth = ((size.width - gap * (count + 1)) / count).coerceAtLeast(14f)
            items.forEachIndexed { idx, (_, value) ->
                val ratio = (value / maxVal).coerceIn(0.05f, 1f)
                val barHeight = size.height * ratio
                val left = gap + idx * (barWidth + gap)
                val top = size.height - barHeight
                drawRoundRect(
                    color = colors.getOrElse(idx) { Emerald700 },
                    topLeft = Offset(left, top),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(12f, 12f)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            items.forEachIndexed { idx, (label, _) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(colors.getOrElse(idx) { Emerald700 })
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DigitalKuitansiDialog(
    data: ReceiptPreviewData,
    pimpinanOptions: List<String> = emptyList(),
    defaultPimpinan: String = "",
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val initialSigner = remember(data, pimpinanOptions, defaultPimpinan) {
        data.pimpinanSignerName.ifBlank { defaultPimpinan }.ifBlank { pimpinanOptions.firstOrNull().orEmpty() }
    }
    var selectedPimpinan by remember(data, pimpinanOptions, defaultPimpinan) { mutableStateOf(initialSigner) }
    var signerDropdownExpanded by remember { mutableStateOf(false) }

    val safeNumber = remember(data.nomorKuitansi) {
        data.nomorKuitansi.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifBlank { "Transaksi" }
    }
    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            val ok = ExportHelper.writeKuitansiPdf(context, uri, data, selectedPimpinan)
            Toast.makeText(
                context,
                if (ok) "PDF kwitansi berhasil disimpan." else "Gagal menyimpan PDF kwitansi.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val previewRows = remember(data) {
        data.tableRows.ifEmpty {
            listOf(ReceiptTableRow(item = data.title, keterangan = data.tujuan, jumlah = data.nominal))
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.linearGradient(listOf(Emerald900, Emerald700)))
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            "PONDOK PESANTREN RIYADLUL MUTTAQIEN",
                            style = MaterialTheme.typography.labelSmall,
                            color = Gold200
                        )
                        Text(
                            data.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = PureWhite,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "No: ${data.nomorKuitansi}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Emerald100,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Emerald50
                            ) {
                                Text(
                                    text = data.statusLabel.ifBlank { "Terverifikasi" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Emerald900,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReceiptRow(data.pihakLabel.ifBlank { "Telah Diterima Dari" }, data.namaPihak)
                    ReceiptRow("Tanggal", data.tanggal)
                    ReceiptRow("Metode", data.metode)
                    ReceiptRow("Peruntukan", data.tujuan)
                    ReceiptRow("Petugas", data.petugas)

                    // Mini bordered table preview
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Emerald800)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("Uraian", style = MaterialTheme.typography.labelSmall, color = PureWhite, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.58f))
                                Text("Jumlah", style = MaterialTheme.typography.labelSmall, color = PureWhite, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.42f))
                            }
                            previewRows.forEachIndexed { idx, row ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (idx % 2 == 1) Emerald50.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface)
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(0.58f)) {
                                        Text(row.item, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                        if (row.keterangan.isNotBlank()) {
                                            Text(row.keterangan, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Text(
                                        row.jumlah?.let { Formatters.formatRupiah(it) } ?: "-",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(0.42f)
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Emerald50,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Total Nominal", style = MaterialTheme.typography.labelSmall, color = Emerald800)
                            Text(Formatters.formatRupiah(data.nominal), style = MaterialTheme.typography.headlineSmall, color = Emerald900, fontWeight = FontWeight.Bold)
                            Text(Formatters.terbilang(data.nominal), style = MaterialTheme.typography.bodySmall, color = Emerald800)
                        }
                    }

                    // Pimpinan Signer Selector
                    if (pimpinanOptions.size > 1) {
                        ExposedDropdownMenuBox(
                            expanded = signerDropdownExpanded,
                            onExpandedChange = { signerDropdownExpanded = it },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = selectedPimpinan,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Pimpinan Penanda Tangan PDF") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = signerDropdownExpanded) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                    .testTag("kuitansi_pimpinan_selector")
                            )
                            ExposedDropdownMenu(
                                expanded = signerDropdownExpanded,
                                onDismissRequest = { signerDropdownExpanded = false }
                            ) {
                                pimpinanOptions.forEach { name ->
                                    DropdownMenuItem(
                                        text = { Text(name) },
                                        onClick = {
                                            selectedPimpinan = name
                                            signerDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    } else {
                        ReceiptRow(
                            "Pimpinan PDF",
                            selectedPimpinan.ifBlank { "Belum ada Pimpinan terdaftar" }
                        )
                    }

                    if (data.note.isNotBlank()) {
                        Text(data.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { savePdfLauncher.launch("Kwitansi_${safeNumber}.pdf") },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("kuitansi_save_pdf_button")
                        ) {
                            Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Simpan PDF", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Button(
                            onClick = { ExportHelper.shareKuitansiPdf(context, data, selectedPimpinan) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("kuitansi_share_pdf_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Bagikan PDF", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("kuitansi_close_button")
                        ) {
                            Text("Tutup")
                        }
                        OutlinedButton(
                            onClick = {
                                val text = buildString {
                                    appendLine("*${data.title.uppercase()}*")
                                    appendLine("Pondok Pesantren Riyadlul Muttaqien (MY RIMUT)")
                                    appendLine("No: ${data.nomorKuitansi}")
                                    appendLine("Status: ${data.statusLabel.ifBlank { "Terverifikasi" }}")
                                    appendLine("Tanggal: ${data.tanggal}")
                                    appendLine("${data.pihakLabel.ifBlank { "Diterima dari" }}: ${data.namaPihak}")
                                    appendLine("Nominal: ${Formatters.formatRupiah(data.nominal)}")
                                    appendLine("Terbilang: ${Formatters.terbilang(data.nominal)}")
                                    appendLine("Tujuan: ${data.tujuan}")
                                    appendLine("Metode: ${data.metode}")
                                    appendLine("Petugas: ${data.petugas}")
                                    if (selectedPimpinan.isNotBlank()) appendLine("Pimpinan: $selectedPimpinan")
                                    append("Jazakumullah khairan katsiran.")
                                }
                                ExportHelper.shareTextWhatsAppOrChooser(context, text, data.title)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("kuitansi_share_wa_button")
                        ) {
                            Text("Bagikan WA", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiptRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.42f))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.58f))
    }
}

@Composable
fun ProofImageThumbnail(
    uri: String,
    label: String = "Bukti Transfer",
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (uri.isBlank()) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Text("Belum ada foto bukti terlampir", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    } else {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Emerald50,
            border = BorderStroke(1.dp, Emerald100),
            modifier = modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
        ) {
            Row(
                modifier = Modifier.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AsyncImage(
                    model = uri,
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = Emerald900, fontWeight = FontWeight.Bold)
                    Text("Ketuk untuk memperbesar & memeriksa bukti", style = MaterialTheme.typography.labelSmall, color = Emerald700)
                }
                Icon(Icons.Outlined.ZoomIn, contentDescription = "Perbesar bukti", tint = Emerald800)
            }
        }
    }
}

@Composable
fun ProofFullscreenDialog(
    uri: String,
    title: String,
    subtitle: String,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Emerald900)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleSmall, color = PureWhite, fontWeight = FontWeight.Bold)
                        Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Emerald100)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup pratinjau", tint = PureWhite)
                    }
                }
                AsyncImage(
                    model = uri,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 440.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                Box(modifier = Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.CenterEnd) {
                    Button(onClick = onDismiss) { Text("Tutup") }
                }
            }
        }
    }
}

@Composable
fun ConfirmDeleteDialog(
    title: String,
    message: String,
    confirmTag: String = "confirm_delete_dialog",
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = null,
                tint = StatusDanger
            )
        },
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = StatusDanger),
                modifier = Modifier.testTag(confirmTag)
            ) {
                Text("Hapus")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}
