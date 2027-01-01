package com.example.ui.screens

import com.example.ui.components.WaliChildSwitcherBar
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.model.*
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.ReceiptPreviewData
import com.example.ui.viewmodel.ReceiptTableRow
import com.example.util.Formatters
import com.example.util.ProofStorageHelper

@Composable
fun KeuanganScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val role by vm.currentRole.collectAsStateWithLifecycle()
    val allTx by vm.transactions.collectAsStateWithLifecycle()
    val bills by vm.bills.collectAsStateWithLifecycle()
    val santriList by vm.santriList.collectAsStateWithLifecycle()
    val journals by vm.journals.collectAsStateWithLifecycle()
    val kirimanList by vm.kirimanUangList.collectAsStateWithLifecycle()
    val rekeningList by vm.rekeningList.collectAsStateWithLifecycle()
    val activeRekening = remember(rekeningList) { rekeningList.filter { it.isActive } }
    val selectedChildId by vm.selectedChildId.collectAsStateWithLifecycle()
    val linkedIds = vm.linkedSantriIdsForCurrent()
    val activeWaliIds = remember(santriList, linkedIds, selectedChildId) { vm.scopedSantriIdsForWali(santriList) }

    val canManage = RoleAccess.canManageKeuangan(role)
    val isWali = role == UserRole.WALI_SANTRI
    val isMonitor = RoleAccess.isReadOnlyMonitor(role)

    val opsTxs = allTx.filter { it.fundType == FundType.OPERASIONAL.code }
    val activeOps = opsTxs.filter { !it.isVoided }
    val totalMasuk = activeOps.filter { it.tipe == "MASUK" }.sumOf { it.nominal }
    val totalKeluar = activeOps.filter { it.tipe == "KELUAR" }.sumOf { it.nominal }
    val saldoKas = totalMasuk - totalKeluar

    val visibleBills = if (isWali) bills.filter { it.santriId in activeWaliIds } else bills
    val totalTunggakan = visibleBills.sumOf { (it.nominal - it.terbayar).coerceAtLeast(0L) }

    var tab by remember { mutableStateOf(if (isWali) 2 else 0) }
    var filterSantriJenis by remember { mutableStateOf("Semua") }
    var showAddTx by remember { mutableStateOf(false) }
    var showBulkBill by remember { mutableStateOf(false) }
    var showSingleBill by remember { mutableStateOf(false) }
    var payTarget by remember { mutableStateOf<StudentBill?>(null) }
    var uploadProofTarget by remember { mutableStateOf<StudentBill?>(null) }
    var rejectProofTarget by remember { mutableStateOf<StudentBill?>(null) }
    var proofPreviewBill by remember { mutableStateOf<StudentBill?>(null) }
    var voidTarget by remember { mutableStateOf<FinanceTransaction?>(null) }
    var deleteBillTarget by remember { mutableStateOf<StudentBill?>(null) }
    var deleteTxTarget by remember { mutableStateOf<FinanceTransaction?>(null) }
    var deleteJournalTarget by remember { mutableStateOf<JournalEntry?>(null) }
    var deleteKirimanTarget by remember { mutableStateOf<KirimanUang?>(null) }
    val canDelete = RoleAccess.canDeleteData(role)

    val santriTransfers = remember(kirimanList, isWali, activeWaliIds) {
        kirimanList.filter {
            SantriFinanceHelper.isKeuanganSantri(it.keperluan) &&
                (!isWali || it.santriId in activeWaliIds)
        }
    }
    val totalSantriBulanan = remember(santriTransfers) {
        santriTransfers.filter {
            it.status == "Diterima" &&
                SantriFinanceHelper.classifyJenis(it.jenisKiriman) == SantriFinanceHelper.KATEGORI_BULANAN
        }.sumOf { it.nominal }
    }
    val totalSantriJajan = remember(santriTransfers) {
        santriTransfers.filter {
            it.status == "Diterima" &&
                SantriFinanceHelper.classifyJenis(it.jenisKiriman) == SantriFinanceHelper.KATEGORI_JAJAN
        }.sumOf { it.nominal }
    }
    val groupedSantriTransfers = remember(santriTransfers, filterSantriJenis) {
        santriTransfers
            .filter {
                filterSantriJenis == "Semua" ||
                    SantriFinanceHelper.classifyJenis(it.jenisKiriman) == filterSantriJenis
            }
            .groupBy {
                if (it.santriId > 0) "id_${it.santriId}"
                else "${it.santriNama.trim().lowercase()}_${it.nis.trim().lowercase()}"
            }
            .values
            .sortedBy { it.first().santriNama.lowercase() }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isWali) {
                item(key = "keuangan_child_switcher") { WaliChildSwitcherBar(vm, santriList) }
            }
            if (isMonitor) {
                item {
                    Surface(shape = RoundedCornerShape(12.dp), color = StatusInfoBg, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Mode Kontrol Pimpinan: memantau Keuangan Santri, Kas Operasional, rincian tagihan, dan bukti pembayaran (hanya lihat).",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusInfo,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
            if (!isWali) {
                item {
                    Surface(shape = RoundedCornerShape(12.dp), color = Emerald50, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Pembukuan Terpisah: Keuangan Santri (Uang Bulanan & Jajan per santri), Kas Operasional, Zakat, Shodaqoh, dan Pembangunan dicatat terpisah.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Emerald900,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RimutStatCard("Saldo Kas Ops", Formatters.formatRupiahCompact(saldoKas), "Terpisah dr Zakat/Santri", Icons.Outlined.AccountBalanceWallet, Emerald700, Modifier.weight(1f))
                        RimutStatCard("Tunggakan", Formatters.formatRupiahCompact(totalTunggakan), "${visibleBills.count { it.status != "Lunas" }} tagihan", Icons.Outlined.ReceiptLong, StatusDanger, Modifier.weight(1f))
                    }
                }
                item {
                    PrimaryTabRow(selectedTabIndex = tab) {
                        Tab(tab == 0, { tab = 0 }, text = { Text("Santri", maxLines = 1) }, modifier = Modifier.testTag("tab_keuangan_santri"))
                        Tab(tab == 1, { tab = 1 }, text = { Text("Kas Ops", maxLines = 1) }, modifier = Modifier.testTag("tab_buku_kas"))
                        Tab(tab == 2, { tab = 2 }, text = { Text("Tagihan", maxLines = 1) }, modifier = Modifier.testTag("tab_tagihan_bulanan"))
                        Tab(tab == 3, { tab = 3 }, text = { Text("Akuntansi", maxLines = 1) }, modifier = Modifier.testTag("tab_akuntansi"))
                    }
                }
            } else {
                item {
                    SectionHeader(
                        "Tagihan Bulanan Anak",
                        "Rincian Bulanan (Syahriah), Uang Makan, Uang Jajan & unggah bukti pembayaran"
                    )
                }
            }

            when (tab) {
                0 -> {
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            RimutStatCard("Uang Bulanan", Formatters.formatRupiahCompact(totalSantriBulanan), "Diterima per santri", Icons.Outlined.Payments, Emerald800, Modifier.weight(1f))
                            RimutStatCard("Uang Jajan", Formatters.formatRupiahCompact(totalSantriJajan), "Diterima per santri", Icons.Outlined.ChildCare, Gold700, Modifier.weight(1f))
                        }
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf("Semua", SantriFinanceHelper.KATEGORI_BULANAN, SantriFinanceHelper.KATEGORI_JAJAN), key = { "fks_$it" }) { f ->
                                FilterChip(
                                    selected = filterSantriJenis == f,
                                    onClick = { filterSantriJenis = f },
                                    label = { Text(f) }
                                )
                            }
                        }
                    }
                    item {
                        SectionHeader(
                            "Rekap Keuangan Per Santri (${groupedSantriTransfers.size})",
                            "Tidak digabung antar santri; dibedakan Uang Bulanan vs Uang Jajan"
                        )
                    }
                    if (groupedSantriTransfers.isEmpty()) {
                        item {
                            EmptyStateCard(
                                "Belum Ada Keuangan Santri",
                                "Kiriman Uang Bulanan atau Uang Jajan dari Wali Santri akan langsung tercatat per nama santri di sini.",
                                Icons.Outlined.Person
                            )
                        }
                    } else {
                        items(groupedSantriTransfers, key = { list -> "ks_${list.first().santriId}_${list.first().santriNama}" }) { entries ->
                            val first = entries.first()
                            SantriKeuanganDetailCard(
                                santriNama = first.santriNama.ifBlank { "Santri" },
                                nis = first.nis,
                                entries = entries,
                                canDelete = canDelete,
                                onDeleteEntry = { deleteKirimanTarget = it }
                            )
                        }
                    }
                }
                1 -> {
                    item {
                        ElevatedCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Ringkasan Kas Operasional (Masuk vs Keluar)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                BarMetricChart(
                                    items = listOf("Masuk" to totalMasuk.toFloat(), "Keluar" to totalKeluar.toFloat(), "Saldo" to saldoKas.coerceAtLeast(0L).toFloat()),
                                    colors = listOf(StatusSuccess, StatusDanger, Emerald700)
                                )
                            }
                        }
                    }
                    items(opsTxs, key = { "tx_${it.id}" }) { tx ->
                        ElevatedCard(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(tx.kategori, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        (if (tx.tipe == "MASUK") "+ " else "- ") + Formatters.formatRupiah(tx.nominal),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (tx.isVoided) InkMuted else if (tx.tipe == "MASUK") StatusSuccess else StatusDanger,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(tx.keterangan, style = MaterialTheme.typography.bodySmall)
                                Text("${tx.nomorTransaksi} • ${Formatters.formatShortDateId(tx.tanggal)} • ${tx.metodePembayaran}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (tx.isVoided) {
                                    StatusPill("DIBATALKAN: ${tx.auditNote}", StatusDangerBg, StatusDanger)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = {
                                            val isMasuk = tx.tipe == "MASUK"
                                            vm.showReceipt(
                                                ReceiptPreviewData(
                                                    title = if (isMasuk) "Kwitansi Kas Masuk Operasional" else "Kwitansi Kas Keluar Operasional",
                                                    nomorKuitansi = tx.nomorTransaksi,
                                                    namaPihak = tx.petugas.ifBlank { "Kas Operasional Pesantren" },
                                                    tanggal = Formatters.formatDateId(tx.tanggal),
                                                    nominal = tx.nominal,
                                                    tujuan = "${tx.kategori} — ${tx.keterangan}",
                                                    metode = tx.metodePembayaran,
                                                    petugas = tx.petugas.ifBlank { "Admin Terpadu" },
                                                    note = if (tx.isVoided) "Dibatalkan: ${tx.auditNote}" else tx.auditNote,
                                                    tableRows = listOf(
                                                        ReceiptTableRow(
                                                            item = tx.kategori,
                                                            keterangan = tx.keterangan,
                                                            jumlah = tx.nominal
                                                        )
                                                    ),
                                                    statusLabel = if (tx.isVoided) "Dibatalkan" else "Terverifikasi",
                                                    pihakLabel = if (isMasuk) "Dicatat / Diterima" else "Dibayarkan Oleh"
                                                )
                                            )
                                        },
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("receipt_tx_${tx.id}")
                                    ) {
                                        Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Kwitansi PDF", style = MaterialTheme.typography.labelSmall)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (canManage && !tx.isVoided) {
                                            TextButton(onClick = { voidTarget = tx }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                                Text("Koreksi", color = StatusWarning, style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                        if (canDelete) {
                                            TextButton(
                                                onClick = { deleteTxTarget = tx },
                                                modifier = Modifier.testTag("delete_tx_${tx.id}")
                                            ) {
                                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus transaksi", tint = StatusDanger, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Hapus", color = StatusDanger, style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                2 -> {
                    if (canManage) {
                        item {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { showBulkBill = true },
                                    modifier = Modifier.weight(1f).testTag("btn_bulk_bill")
                                ) {
                                    Icon(Icons.Outlined.LibraryAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Tagihan Massal", maxLines = 1)
                                }
                                Button(
                                    onClick = { showSingleBill = true },
                                    modifier = Modifier.weight(1f).testTag("btn_single_bill")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Per Santri", maxLines = 1)
                                }
                            }
                        }
                    }
                    if (visibleBills.isNotEmpty()) {
                        item(key = "bills_combined_summary") {
                            val totalTagihanAll = visibleBills.sumOf { it.nominal.coerceAtLeast(0L) }
                            val totalTerbayarAll = visibleBills.sumOf { it.terbayar.coerceAtLeast(0L) }
                            val totalSisaAll = visibleBills.sumOf { (it.nominal - it.terbayar).coerceAtLeast(0L) }
                            val unpaidCount = visibleBills.count { it.status != "Lunas" && (it.nominal - it.terbayar) > 0L }
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = Emerald900,
                                modifier = Modifier.fillMaxWidth().testTag("card_total_tagihan_summary")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                "TOTAL SEMUA TAGIHAN",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Gold200,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                Formatters.formatRupiah(totalSisaAll),
                                                style = MaterialTheme.typography.headlineSmall,
                                                color = PureWhite,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                if (unpaidCount > 0) "Total sisa belum lunas ($unpaidCount tagihan terpisah)"
                                                else "Alhamdulillah, semua tagihan telah lunas",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Emerald100
                                            )
                                        }
                                        Surface(shape = RoundedCornerShape(10.dp), color = PureWhite.copy(alpha = 0.14f)) {
                                            Text(
                                                "${visibleBills.size} Tagihan",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = PureWhite,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = PureWhite.copy(alpha = 0.18f))
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Column {
                                            Text("Total Tagihan", style = MaterialTheme.typography.labelSmall, color = Emerald100)
                                            Text(Formatters.formatRupiah(totalTagihanAll), style = MaterialTheme.typography.labelMedium, color = PureWhite, fontWeight = FontWeight.SemiBold)
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("Sudah Terbayar", style = MaterialTheme.typography.labelSmall, color = Emerald100)
                                            Text(Formatters.formatRupiah(totalTerbayarAll), style = MaterialTheme.typography.labelMedium, color = Gold200, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    Text(
                                        "Setiap tagihan tetap ditampilkan terpisah di bawah agar mudah dibayar satu per satu.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Emerald100.copy(alpha = 0.9f)
                                    )
                                }
                            }
                        }
                    }
                    if (visibleBills.isEmpty()) {
                        item { EmptyStateCard("Belum Ada Tagihan", "Tagihan bulanan santri akan muncul di sini.") }
                    } else {
                        items(visibleBills, key = { "bill_${it.id}" }) { b ->
                            val sisa = (b.nominal - b.terbayar).coerceAtLeast(0L)
                            val hasBreakdown = b.komponenBulanan > 0L || b.komponenUangMakan > 0L || b.komponenUangJajan > 0L
                            ElevatedCard(
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().testTag("bill_card_${b.id}"),
                                onClick = { if (isWali && sisa > 0L) uploadProofTarget = b }
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(b.santriNama, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            Text("${b.judulTagihan} • ${b.nis}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        val (bg, fg) = semanticStatusColors(b.status)
                                        StatusPill(b.status, bg, fg)
                                    }

                                    // Itemized Monthly Breakdown (Bulanan + Uang Makan + Uang Jajan)
                                    if (hasBreakdown) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                if (b.komponenBulanan > 0L) BreakdownRow("Uang Bulanan (Syahriah)", b.komponenBulanan)
                                                if (b.komponenUangMakan > 0L) BreakdownRow("Uang Makan", b.komponenUangMakan)
                                                if (b.komponenUangJajan > 0L) BreakdownRow("Uang Jajan", b.komponenUangJajan)
                                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 2.dp))
                                                BreakdownRow("Jumlah Total Tagihan", b.nominal, bold = true)
                                            }
                                        }
                                    }

                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Terbayar: ${Formatters.formatRupiah(b.terbayar)}", style = MaterialTheme.typography.labelMedium, color = StatusSuccess)
                                        Text("Sisa: ${Formatters.formatRupiah(sisa)}", style = MaterialTheme.typography.labelMedium, color = if (sisa == 0L) StatusSuccess else StatusDanger, fontWeight = FontWeight.Bold)
                                    }

                                    // Verification badge & proof thumbnail
                                    if (b.statusVerifikasi == "MENUNGGU") {
                                        StatusPill(
                                            if (b.lastKirimanNomor.isNotBlank()) "Menunggu Verifikasi (${b.lastKirimanNomor})"
                                            else "Menunggu Verifikasi Pembayaran",
                                            StatusWarningBg,
                                            StatusWarning
                                        )
                                    } else if (b.statusVerifikasi == "DITOLAK") {
                                        StatusPill("Ditolak: ${b.catatanPembayaran.ifBlank { "Periksa ulang" }}", StatusDangerBg, StatusDanger)
                                    } else if (b.lastKirimanNomor.isNotBlank() && b.status == "Lunas") {
                                        StatusPill("Ref Kiriman: ${b.lastKirimanNomor}", Emerald50, Emerald800)
                                    }

                                    if (b.buktiBayarUri.isNotBlank()) {
                                        ProofImageThumbnail(
                                            uri = b.buktiBayarUri,
                                            label = "Bukti Pembayaran (${b.bulanPeriode})",
                                            onClick = { proofPreviewBill = b }
                                        )
                                    }

                                    // Action buttons
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (isWali && sisa > 0L) {
                                            Button(
                                                onClick = { uploadProofTarget = b },
                                                modifier = Modifier.testTag("upload_bill_proof_${b.id}")
                                            ) {
                                                Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    when (b.statusVerifikasi) {
                                                        "DITOLAK" -> "Bayar Ulang Tagihan"
                                                        "MENUNGGU" -> "Bayar / Kirim Lagi"
                                                        else -> "Bayar Tagihan"
                                                    }
                                                )
                                            }
                                        }
                                        if (canManage && sisa > 0L) {
                                            Button(onClick = { payTarget = b }) {
                                                Text(if (b.statusVerifikasi == "MENUNGGU") "Verifikasi & Lunas" else "Bayar / Cicil")
                                            }
                                            if (b.statusVerifikasi == "MENUNGGU") {
                                                OutlinedButton(onClick = { rejectProofTarget = b }) {
                                                    Text("Tolak", color = StatusDanger)
                                                }
                                            }
                                        }
                                    }
                                    if (b.terbayar > 0L || canDelete) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (b.terbayar > 0L) {
                                                TextButton(
                                                    onClick = {
                                                        val rows = buildList {
                                                            if (b.komponenBulanan > 0L) add(ReceiptTableRow("Uang Bulanan / SPP", b.bulanPeriode, b.komponenBulanan))
                                                            if (b.komponenUangMakan > 0L) add(ReceiptTableRow("Uang Makan", b.bulanPeriode, b.komponenUangMakan))
                                                            if (b.komponenUangJajan > 0L) add(ReceiptTableRow("Uang Jajan", b.bulanPeriode, b.komponenUangJajan))
                                                            if (isEmpty()) add(ReceiptTableRow(b.judulTagihan, b.bulanPeriode, b.terbayar))
                                                        }
                                                        vm.showReceipt(
                                                            ReceiptPreviewData(
                                                                title = "Kuitansi Pembayaran Tagihan",
                                                                nomorKuitansi = "BILL-${b.id}",
                                                                namaPihak = "${b.santriNama} (${b.nis})",
                                                                tanggal = Formatters.formatDateId(b.jatuhTempo),
                                                                nominal = b.terbayar,
                                                                tujuan = b.judulTagihan,
                                                                metode = "Transfer/Tunai",
                                                                petugas = b.verifikasiOleh.ifBlank { "Admin Terpadu" },
                                                                tableRows = rows,
                                                                statusLabel = b.status,
                                                                pihakLabel = "Diterima Dari"
                                                            )
                                                        )
                                                    },
                                                    contentPadding = PaddingValues(0.dp)
                                                ) { Text("Lihat & Bagikan Kuitansi") }
                                            } else {
                                                Spacer(Modifier.width(1.dp))
                                            }
                                            if (canDelete) {
                                                TextButton(
                                                    onClick = { deleteBillTarget = b },
                                                    modifier = Modifier.testTag("delete_bill_${b.id}")
                                                ) {
                                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = StatusDanger, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Hapus", color = StatusDanger)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                3 -> {
                    val opsJournals = journals.filter { it.fundType == FundType.OPERASIONAL.code }
                    val sumDebit = opsJournals.sumOf { it.nominal }
                    item {
                        ElevatedCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Neraca Saldo Jurnal Kas Operasional", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Total Debit: ${Formatters.formatRupiah(sumDebit)}", style = MaterialTheme.typography.labelMedium, color = Emerald700)
                                    Text("Total Kredit: ${Formatters.formatRupiah(sumDebit)}", style = MaterialTheme.typography.labelMedium, color = Emerald700)
                                }
                                StatusPill("Status: SEIMBANG (Debit = Kredit)", StatusSuccessBg, StatusSuccess)
                            }
                        }
                    }
                    items(opsJournals, key = { "jrn_${it.id}" }) { j ->
                        OutlinedCard(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(j.nomorJurnal, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    Text(Formatters.formatShortDateId(j.tanggal), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(j.keterangan, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                Text("D: ${j.akunDebit}  •  ${Formatters.formatRupiah(j.nominal)}", style = MaterialTheme.typography.labelSmall, color = StatusSuccess)
                                Text("K: ${j.akunKredit}  •  ${Formatters.formatRupiah(j.nominal)}", style = MaterialTheme.typography.labelSmall, color = StatusDanger)
                                if (canDelete) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        TextButton(
                                            onClick = { deleteJournalTarget = j },
                                            modifier = Modifier.testTag("delete_journal_${j.id}")
                                        ) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus jurnal", tint = StatusDanger, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Hapus", color = StatusDanger, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (canManage && tab == 1) {
            ExtendedFloatingActionButton(
                onClick = { showAddTx = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Catat Kas") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("fab_catat_kas")
            )
        }
    }

    if (showAddTx) {
        var tipe by remember { mutableStateOf("MASUK") }
        var kategori by remember { mutableStateOf("SPP") }
        var ket by remember { mutableStateOf("") }
        var nominalStr by remember { mutableStateOf("") }
        var metode by remember { mutableStateOf("Transfer") }
        val masukCats = listOf("SPP", "Bulanan", "Pendaftaran", "Pendidikan", "Infak", "Usaha Pesantren", "Lainnya")
        val keluarCats = listOf("Konsumsi", "Dapur", "Listrik", "Air", "Honorarium", "Pendidikan", "Pemeliharaan", "Operasional")
        AlertDialog(
            onDismissRequest = { showAddTx = false },
            title = { Text("Catat Kas Operasional") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(tipe == "MASUK", { tipe = "MASUK"; kategori = masukCats.first() }, label = { Text("Pemasukan") })
                        FilterChip(tipe == "KELUAR", { tipe = "KELUAR"; kategori = keluarCats.first() }, label = { Text("Pengeluaran") })
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(if (tipe == "MASUK") masukCats else keluarCats) { c ->
                            FilterChip(kategori == c, { kategori = c }, label = { Text(c) })
                        }
                    }
                    OutlinedTextField(nominalStr, { nominalStr = it.filter { ch -> ch.isDigit() } }, label = { Text("Nominal (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    OutlinedTextField(ket, { ket = it }, label = { Text("Keterangan") })
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Tunai", "Transfer").forEach { m -> FilterChip(metode == m, { metode = m }, label = { Text(m) }) }
                    }
                }
            },
            confirmButton = {
                val nom = nominalStr.toLongOrNull() ?: 0L
                Button(enabled = nom > 0L && ket.isNotBlank(), onClick = {
                    vm.addOperationalTx(tipe, kategori, ket, nom, metode)
                    showAddTx = false
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showAddTx = false }) { Text("Batal") } }
        )
    }

    if (showBulkBill) {
        val defaultPeriod = Formatters.currentMonthPeriod()
        val billPresets = listOf("Syahriah", "Uang Makan", "Seragam", "Buku / Kitab", "Kegiatan")
        var periode by remember { mutableStateOf(defaultPeriod) }
        var judulTagihan by remember { mutableStateOf("Syahriah $defaultPeriod") }
        var selectedPreset by remember { mutableStateOf("Syahriah") }
        var bulananStr by remember { mutableStateOf("250000") }
        var makanStr by remember { mutableStateOf("0") }
        var jajanStr by remember { mutableStateOf("0") }
        val bulanan = bulananStr.toLongOrNull() ?: 0L
        val makan = makanStr.toLongOrNull() ?: 0L
        val jajan = jajanStr.toLongOrNull() ?: 0L
        val total = bulanan + makan + jajan
        AlertDialog(
            onDismissRequest = { showBulkBill = false },
            title = { Text("Buat Tagihan Terpisah Massal") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Kategori Cepat:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(billPresets, key = { "bp_$it" }) { preset ->
                            FilterChip(
                                selected = selectedPreset == preset,
                                onClick = {
                                    selectedPreset = preset
                                    judulTagihan = "$preset $periode"
                                },
                                label = { Text(preset) }
                            )
                        }
                    }
                    OutlinedTextField(
                        judulTagihan,
                        { judulTagihan = it },
                        label = { Text("Judul / Nama Tagihan") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("bulk_bill_title_input")
                    )
                    OutlinedTextField(periode, { periode = it }, label = { Text("Periode Bulan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(bulananStr, { bulananStr = it.filter { c -> c.isDigit() } }, label = { Text("Nominal Utama / Syahriah (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(makanStr, { makanStr = it.filter { c -> c.isDigit() } }, label = { Text("Uang Makan (Opsional, Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(jajanStr, { jajanStr = it.filter { c -> c.isDigit() } }, label = { Text("Uang Jajan / Tambahan (Opsional, Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Surface(shape = RoundedCornerShape(10.dp), color = Emerald50, modifier = Modifier.fillMaxWidth()) {
                        Text("Total per Santri: ${Formatters.formatRupiah(total)}", style = MaterialTheme.typography.titleSmall, color = Emerald900, fontWeight = FontWeight.Bold, modifier = Modifier.padding(10.dp))
                    }
                    Text(
                        "Catatan: Jika membuat 2+ tagihan pada bulan yang sama, masing-masing akan tampil terpisah bagi Wali Santri.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(enabled = total > 0L && periode.isNotBlank() && judulTagihan.isNotBlank(), onClick = {
                    vm.generateBulkBills(judulTagihan.trim(), selectedPreset, periode.trim(), total, bulanan, makan, jajan)
                    showBulkBill = false
                }) { Text("Terbitkan Massal") }
            },
            dismissButton = { TextButton(onClick = { showBulkBill = false }) { Text("Batal") } }
        )
    }

    if (showSingleBill) {
        val activeSantri = santriList.filter { it.status == "Aktif" }
        if (activeSantri.isNotEmpty()) {
            val defaultPeriod = Formatters.currentMonthPeriod()
            val billPresets = listOf("Syahriah", "Uang Makan", "Seragam", "Buku / Kitab", "Kegiatan")
            var sIdx by remember { mutableStateOf(0) }
            var periode by remember { mutableStateOf(defaultPeriod) }
            var selectedPreset by remember { mutableStateOf("Syahriah") }
            var judulTagihan by remember { mutableStateOf("Syahriah $defaultPeriod") }
            var bulananStr by remember { mutableStateOf("250000") }
            var makanStr by remember { mutableStateOf("0") }
            var jajanStr by remember { mutableStateOf("0") }
            val bulanan = bulananStr.toLongOrNull() ?: 0L
            val makan = makanStr.toLongOrNull() ?: 0L
            val jajan = jajanStr.toLongOrNull() ?: 0L
            val total = bulanan + makan + jajan
            AlertDialog(
                onDismissRequest = { showSingleBill = false },
                title = { Text("Buat Tagihan Terpisah Santri") },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Pilih Santri:", style = MaterialTheme.typography.labelMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(activeSantri.indices.toList()) { i ->
                                FilterChip(sIdx == i, { sIdx = i }, label = { Text(activeSantri[i].namaLengkap.split(" ").first()) })
                            }
                        }
                        Text("Kategori Cepat:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(billPresets, key = { "sp_$it" }) { preset ->
                                FilterChip(
                                    selected = selectedPreset == preset,
                                    onClick = {
                                        selectedPreset = preset
                                        judulTagihan = "$preset $periode"
                                    },
                                    label = { Text(preset) }
                                )
                            }
                        }
                        OutlinedTextField(
                            judulTagihan,
                            { judulTagihan = it },
                            label = { Text("Judul / Nama Tagihan") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("single_bill_title_input")
                        )
                        OutlinedTextField(periode, { periode = it }, label = { Text("Periode Bulan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(bulananStr, { bulananStr = it.filter { c -> c.isDigit() } }, label = { Text("Nominal Utama / Syahriah (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(makanStr, { makanStr = it.filter { c -> c.isDigit() } }, label = { Text("Uang Makan (Opsional, Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(jajanStr, { jajanStr = it.filter { c -> c.isDigit() } }, label = { Text("Uang Jajan / Tambahan (Opsional, Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                        Surface(shape = RoundedCornerShape(10.dp), color = Emerald50, modifier = Modifier.fillMaxWidth()) {
                            Text("Jumlah Tagihan Ini: ${Formatters.formatRupiah(total)}", style = MaterialTheme.typography.titleSmall, color = Emerald900, fontWeight = FontWeight.Bold, modifier = Modifier.padding(10.dp))
                        }
                        Text(
                            "Catatan: Tagihan baru tidak digabung dengan tagihan lama; nominal total terakumulasi otomatis di kartu ringkasan.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    Button(enabled = total > 0L && periode.isNotBlank() && judulTagihan.isNotBlank(), onClick = {
                        vm.createSingleBill(activeSantri[sIdx], judulTagihan.trim(), periode.trim(), bulanan, makan, jajan, jenis = selectedPreset)
                        showSingleBill = false
                    }) { Text("Simpan Tagihan") }
                },
                dismissButton = { TextButton(onClick = { showSingleBill = false }) { Text("Batal") } }
            )
        }
    }

    uploadProofTarget?.let { bill ->
        val sisa = (bill.nominal - bill.terbayar).coerceAtLeast(0L)
        var nominalStr by remember(bill.id) { mutableStateOf(sisa.toString()) }
        val matchingRek = remember(activeRekening) {
            activeRekening.filter {
                RekeningChannels.matchesPurpose(it.peruntukan, "Kirim Uang Anak", SantriFinanceHelper.KATEGORI_BULANAN)
            }.ifEmpty { activeRekening }
        }
        var selectedRekId by remember(bill.id, matchingRek) { mutableStateOf(matchingRek.firstOrNull()?.id ?: 0) }
        val selectedRek = matchingRek.firstOrNull { it.id == selectedRekId }
        var metodeManual by remember(bill.id) { mutableStateOf("Transfer BSI") }
        var proofUri by remember(bill.id) { mutableStateOf("") }
        var catatan by remember(bill.id) { mutableStateOf("") }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                ProofStorageHelper.copyProofImage(context, uri)
                    .onSuccess { proofUri = it }
                    .onFailure { vm.showMessage("Gagal memuat foto bukti.") }
            }
        }
        val payNominal = nominalStr.toLongOrNull() ?: 0L
        val validNominal = payNominal in 1..sisa
        AlertDialog(
            onDismissRequest = { uploadProofTarget = null },
            title = { Text("Bayar Tagihan Santri") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${bill.santriNama} • ${bill.judulTagihan}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Surface(shape = RoundedCornerShape(10.dp), color = Emerald50, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Sisa tagihan: ${Formatters.formatRupiah(sisa)}", style = MaterialTheme.typography.titleSmall, color = StatusDanger, fontWeight = FontWeight.Bold)
                            if (bill.komponenBulanan > 0L || bill.komponenUangMakan > 0L || bill.komponenUangJajan > 0L) {
                                Text(
                                    "Rincian: Bulanan ${Formatters.formatRupiah(bill.komponenBulanan)} • Makan ${Formatters.formatRupiah(bill.komponenUangMakan)} • Jajan ${Formatters.formatRupiah(bill.komponenUangJajan)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Emerald900
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = nominalStr,
                            onValueChange = { nominalStr = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Nominal Bayar (Rp)") },
                            supportingText = {
                                Text(
                                    if (!validNominal && nominalStr.isNotBlank()) "Harus Rp 1 - ${Formatters.formatRupiah(sisa)}"
                                    else "Bisa diubah untuk cicilan / sebagian",
                                    color = if (!validNominal && nominalStr.isNotBlank()) StatusDanger else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            isError = !validNominal && nominalStr.isNotBlank(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("input_nominal_bayar_tagihan")
                        )
                        FilledTonalButton(onClick = { nominalStr = sisa.toString() }) {
                            Text("Penuh", maxLines = 1)
                        }
                    }

                    if (matchingRek.isNotEmpty()) {
                        Text("Rekening / E-Wallet Tujuan:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(matchingRek, key = { "bill_rek_${it.id}" }) { rek ->
                                FilterChip(
                                    selected = selectedRek?.id == rek.id,
                                    onClick = { selectedRekId = rek.id },
                                    label = { Text(rek.namaBank) }
                                )
                            }
                        }
                        selectedRek?.let { rek ->
                            Surface(shape = RoundedCornerShape(10.dp), color = StatusInfoBg, modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(rek.namaBank, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = StatusInfo)
                                        Text(rek.nomorRekening, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Emerald900)
                                        Text("a.n. ${rek.atasNama}", style = MaterialTheme.typography.labelSmall, color = Emerald900)
                                    }
                                    IconButton(
                                        onClick = {
                                            val cb = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                            cb?.setPrimaryClip(android.content.ClipData.newPlainText("No. Rek ${rek.namaBank}", rek.nomorRekening))
                                            vm.showMessage("Nomor rekening ${rek.namaBank} disalin.")
                                        },
                                        modifier = Modifier.testTag("copy_rek_bill_dialog")
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Salin nomor rekening", tint = StatusInfo, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    } else {
                        Text("Metode Transfer:", style = MaterialTheme.typography.labelMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf("Transfer BSI", "Transfer BRI", "Transfer BCA", "Transfer Mandiri", "DANA", "GoPay", "Tunai"), key = { "bmtd_$it" }) { m ->
                                FilterChip(selected = metodeManual == m, onClick = { metodeManual = m }, label = { Text(m) })
                            }
                        }
                    }

                    OutlinedTextField(catatan, { catatan = it }, label = { Text("Catatan Transfer (Opsional / Atas Nama)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(
                        onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.fillMaxWidth().testTag("pick_proof_bill")
                    ) {
                        Icon(Icons.Outlined.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (proofUri.isBlank()) "Lampirkan Foto Bukti Pembayaran" else "Ganti Foto Bukti ✓")
                    }
                    if (proofUri.isNotBlank()) {
                        AsyncImage(
                            model = proofUri,
                            contentDescription = "Pratinjau bukti pembayaran",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(12.dp))
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = validNominal && proofUri.isNotBlank(),
                    onClick = {
                        val finalMetode = selectedRek?.let { RekeningChannels.paymentMethodLabel(it.namaBank, it.tipeAkun) } ?: metodeManual
                        vm.submitBillPaymentKiriman(bill, payNominal, selectedRek, finalMetode, catatan, proofUri)
                        uploadProofTarget = null
                    },
                    modifier = Modifier.testTag("submit_bayar_tagihan")
                ) { Text("Kirim Pembayaran") }
            },
            dismissButton = { TextButton(onClick = { uploadProofTarget = null }) { Text("Batal") } }
        )
    }

    rejectProofTarget?.let { bill ->
        var alasan by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { rejectProofTarget = null },
            title = { Text("Tolak Bukti Pembayaran") },
            text = { OutlinedTextField(alasan, { alasan = it }, label = { Text("Alasan penolakan") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(enabled = alasan.isNotBlank(), onClick = {
                    vm.rejectBillProof(bill, alasan)
                    rejectProofTarget = null
                }) { Text("Tolak") }
            },
            dismissButton = { TextButton(onClick = { rejectProofTarget = null }) { Text("Batal") } }
        )
    }

    proofPreviewBill?.let { b ->
        ProofFullscreenDialog(
            uri = b.buktiBayarUri,
            title = "Bukti Bayar — ${b.judulTagihan}",
            subtitle = "${b.santriNama} • Total ${Formatters.formatRupiah(b.nominal)}",
            onDismiss = { proofPreviewBill = null }
        )
    }

    payTarget?.let { bill ->
        val sisa = (bill.nominal - bill.terbayar).coerceAtLeast(0L)
        var bayarStr by remember { mutableStateOf(sisa.toString()) }
        var metode by remember { mutableStateOf("Transfer") }
        AlertDialog(
            onDismissRequest = { payTarget = null },
            title = { Text("Verifikasi / Bayar Tagihan") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(bill.santriNama, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Sisa tagihan: ${Formatters.formatRupiah(sisa)}", style = MaterialTheme.typography.bodySmall, color = StatusDanger)
                    OutlinedTextField(bayarStr, { bayarStr = it.filter { ch -> ch.isDigit() } }, label = { Text("Nominal Diterima (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Tunai", "Transfer").forEach { m -> FilterChip(metode == m, { metode = m }, label = { Text(m) }) }
                    }
                }
            },
            confirmButton = {
                val nom = bayarStr.toLongOrNull() ?: 0L
                Button(enabled = nom in 1..sisa, onClick = {
                    vm.payBill(bill, nom, metode)
                    payTarget = null
                }) { Text("Proses & Kuitansi") }
            },
            dismissButton = { TextButton(onClick = { payTarget = null }) { Text("Batal") } }
        )
    }

    deleteBillTarget?.let { b ->
        ConfirmDeleteDialog(
            title = "Hapus Tagihan Santri?",
            message = "Tagihan \"${b.judulTagihan}\" untuk ${b.santriNama} (${Formatters.formatRupiah(b.nominal)}) akan dihapus permanen.",
            confirmTag = "confirm_delete_bill",
            onDismiss = { deleteBillTarget = null },
            onConfirm = {
                vm.deleteBill(b)
                deleteBillTarget = null
            }
        )
    }

    voidTarget?.let { tx ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { voidTarget = null },
            title = { Text("Batalkan Transaksi (Audit)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Koreksi transaksi dengan menyimpan jejak audit pembatalan.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(reason, { reason = it }, label = { Text("Alasan Pembatalan / Koreksi") })
                }
            },
            confirmButton = {
                Button(enabled = reason.isNotBlank(), onClick = {
                    vm.voidTransaction(tx, reason)
                    voidTarget = null
                }) { Text("Batalkan") }
            },
            dismissButton = { TextButton(onClick = { voidTarget = null }) { Text("Tutup") } }
        )
    }

    deleteTxTarget?.let { tx ->
        ConfirmDeleteDialog(
            title = "Hapus Transaksi Kas?",
            message = "Transaksi ${tx.nomorTransaksi} (${tx.kategori} • ${Formatters.formatRupiah(tx.nominal)}) akan dihapus permanen dan dicatat di log audit.",
            confirmTag = "confirm_delete_tx",
            onDismiss = { deleteTxTarget = null },
            onConfirm = {
                vm.deleteTransaction(tx)
                deleteTxTarget = null
            }
        )
    }

    deleteJournalTarget?.let { j ->
        ConfirmDeleteDialog(
            title = "Hapus Jurnal Akuntansi?",
            message = "Jurnal ${j.nomorJurnal} (${Formatters.formatRupiah(j.nominal)}) akan dihapus permanen dan dicatat di log audit.",
            confirmTag = "confirm_delete_journal",
            onDismiss = { deleteJournalTarget = null },
            onConfirm = {
                vm.deleteJournalEntry(j)
                deleteJournalTarget = null
            }
        )
    }

    deleteKirimanTarget?.let { k ->
        ConfirmDeleteDialog(
            title = "Hapus Kiriman Santri?",
            message = "Kiriman ${k.nomorKiriman} untuk ${k.santriNama} (${Formatters.formatRupiah(k.nominal)}) akan dihapus permanen.",
            confirmTag = "confirm_delete_kiriman_finance",
            onDismiss = { deleteKirimanTarget = null },
            onConfirm = {
                vm.deleteKirimanUang(k)
                deleteKirimanTarget = null
            }
        )
    }
}

@Composable
private fun BreakdownRow(label: String, amount: Long, bold: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(Formatters.formatRupiah(amount), style = MaterialTheme.typography.labelSmall, fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold, color = if (bold) Emerald900 else MaterialTheme.colorScheme.onSurface)
    }
}
