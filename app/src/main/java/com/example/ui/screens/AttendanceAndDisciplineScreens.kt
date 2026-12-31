package com.example.ui.screens

import com.example.ui.components.WaliChildSwitcherBar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.Absensi
import com.example.data.model.Pembinaan
import com.example.data.model.Perizinan
import com.example.data.model.RoleAccess
import com.example.data.model.UserRole
import com.example.ui.components.*
import com.example.ui.theme.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.receiver.PerizinanReminderReceiver
import com.example.ui.viewmodel.MainViewModel
import com.example.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AbsensiScreen(
    vm: MainViewModel,
    initialJadwalId: Int = 0,
    onConsumeInitialJadwal: () -> Unit = {}
) {
    val role by vm.currentRole.collectAsStateWithLifecycle()
    val santriList by vm.santriList.collectAsStateWithLifecycle()
    val ustazList by vm.ustazList.collectAsStateWithLifecycle()
    val absensiList by vm.absensiList.collectAsStateWithLifecycle()
    val jadwalList by vm.jadwalMengajiList.collectAsStateWithLifecycle()
    val kitabList by vm.kitabList.collectAsStateWithLifecycle()
    val canManage = RoleAccess.canManageAbsensi(role)

    val selectedChildId by vm.selectedChildId.collectAsStateWithLifecycle()
    val scopedSantri = remember(santriList, ustazList, role, selectedChildId, jadwalList) {
        if (role == UserRole.WALI_SANTRI) {
            val activeIds = vm.scopedSantriIdsForWali(santriList)
            santriList.filter { it.id in activeIds }
        } else vm.santriForCurrentRole(santriList, ustazList)
    }
    val scopedSantriIds = remember(scopedSantri) { scopedSantri.map { it.id }.toSet() }
    val visibleAbsen = remember(absensiList, role, scopedSantriIds) {
        if (role == UserRole.WALI_SANTRI || role == UserRole.USTAZ) {
            absensiList.filter { it.santriId in scopedSantriIds }
        } else absensiList
    }
    val activeJadwal = remember(jadwalList) { jadwalList.filter { it.isActive } }

    var showAdd by remember { mutableStateOf(false) }
    var preselectedJadwalId by remember { mutableStateOf(0) }
    var deleteAbsensiTarget by remember { mutableStateOf<Absensi?>(null) }
    val canDelete = RoleAccess.canDeleteData(role)

    LaunchedEffect(initialJadwalId) {
        if (initialJadwalId > 0) {
            preselectedJadwalId = initialJadwalId
            showAdd = true
            onConsumeInitialJadwal()
        }
    }

    val hadir = visibleAbsen.count { it.status == "Hadir" }
    val izin = visibleAbsen.count { it.status == "Izin" }
    val sakit = visibleAbsen.count { it.status == "Sakit" }
    val alpha = visibleAbsen.count { it.status == "Tanpa Keterangan" }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (role == UserRole.WALI_SANTRI) {
                item(key = "absensi_child_switcher") { WaliChildSwitcherBar(vm, santriList) }
            }
            item {
                ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Rekap Kehadiran Santri", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        BarMetricChart(
                            items = listOf(
                                "Hadir ($hadir)" to hadir.toFloat(),
                                "Izin ($izin)" to izin.toFloat(),
                                "Sakit ($sakit)" to sakit.toFloat(),
                                "Alpha ($alpha)" to alpha.toFloat()
                            ),
                            colors = listOf(StatusSuccess, StatusWarning, StatusInfo, StatusDanger)
                        )
                    }
                }
            }
            item {
                SectionHeader(
                    "Riwayat Absensi Harian",
                    "Sesuai jadwal mengaji (anti ganda per santri, tanggal, sesi, kitab & jadwal)"
                )
            }
            if (visibleAbsen.isEmpty()) {
                item { EmptyStateCard("Belum Ada Absensi", "Catatan kehadiran akan tampil di sini.") }
            } else {
                items(visibleAbsen, key = { it.id }) { a ->
                    ElevatedCard(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(a.santriNama, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "${Formatters.formatShortDateId(a.tanggal)} • Sesi ${a.sesi} • ${a.kelas}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (a.kitabNama.isNotBlank() || a.pengajarNama.isNotBlank()) {
                                    val detail = buildString {
                                        if (a.kitabNama.isNotBlank()) append("Kitab: ${a.kitabNama}")
                                        if (a.pengajarNama.isNotBlank()) {
                                            if (isNotEmpty()) append(" • ")
                                            append(a.pengajarNama)
                                        }
                                    }
                                    Text(detail, style = MaterialTheme.typography.labelSmall, color = Emerald800, fontWeight = FontWeight.Medium)
                                }
                                if (a.keterangan.isNotBlank()) {
                                    Text(a.keterangan, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            val (bg, fg) = semanticStatusColors(a.status)
                            StatusPill(a.status, bg, fg)
                            if (canDelete) {
                                IconButton(
                                    onClick = { deleteAbsensiTarget = a },
                                    modifier = Modifier.testTag("delete_absensi_${a.id}")
                                ) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus absensi ${a.santriNama}", tint = StatusDanger, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        if (canManage && (scopedSantri.isNotEmpty() || activeJadwal.isNotEmpty())) {
            ExtendedFloatingActionButton(
                onClick = {
                    preselectedJadwalId = activeJadwal.firstOrNull()?.id ?: 0
                    showAdd = true
                },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Catat Absensi") },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .testTag("fab_add_absensi")
            )
        }
    }

    if (showAdd) {
        var useJadwalMode by remember { mutableStateOf(activeJadwal.isNotEmpty()) }
        var tanggal by remember { mutableStateOf(Formatters.todayIso()) }

        // Jadwal mode state
        val initialJadwal = activeJadwal.firstOrNull { it.id == preselectedJadwalId } ?: activeJadwal.firstOrNull()
        var selectedJadwal by remember { mutableStateOf(initialJadwal) }
        var jadwalExpanded by remember { mutableStateOf(false) }

        val jadwalSlots = remember(selectedJadwal) {
            selectedJadwal?.waktuSlots()?.map { it.sesi }?.takeIf { it.isNotEmpty() }
                ?: listOf("Subuh", "Dhuha", "Ashar", "Maghrib", "Isya")
        }
        val jadwalKitabs = remember(selectedJadwal) {
            selectedJadwal?.kitabNamesList().orEmpty()
        }
        var selectedSesi by remember(selectedJadwal) { mutableStateOf(jadwalSlots.firstOrNull() ?: "Subuh") }
        var selectedKitab by remember(selectedJadwal) { mutableStateOf(jadwalKitabs.firstOrNull().orEmpty()) }

        val jadwalParticipants = remember(selectedJadwal, santriList) {
            val j = selectedJadwal ?: return@remember emptyList()
            val idSet = j.santriIdsList().toSet()
            val nisSet = j.santriNisList().map { it.lowercase() }.toSet()
            santriList.filter { it.id in idSet || it.nis.lowercase() in nisSet }
        }
        val statusBySantriId = remember(selectedJadwal, jadwalParticipants) {
            mutableStateMapOf<Int, String>().apply {
                jadwalParticipants.forEach { put(it.id, "Hadir") }
            }
        }
        val noteBySantriId = remember(selectedJadwal, jadwalParticipants) {
            mutableStateMapOf<Int, String>()
        }

        // Manual mode state
        var selectedIdx by remember { mutableStateOf(0) }
        var manualSesi by remember { mutableStateOf("Subuh") }
        var manualStatus by remember { mutableStateOf("Hadir") }
        var manualKet by remember { mutableStateOf("") }
        var manualKitab by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Catat Absensi Santri") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 500.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (activeJadwal.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = useJadwalMode,
                                onClick = { useJadwalMode = true },
                                label = { Text("Sesuai Jadwal") },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                            FilterChip(
                                selected = !useJadwalMode,
                                onClick = { useJadwalMode = false },
                                label = { Text("Manual") },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = tanggal,
                        onValueChange = { tanggal = it },
                        label = { Text("Tanggal (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (useJadwalMode && selectedJadwal != null) {
                        ExposedDropdownMenuBox(
                            expanded = jadwalExpanded,
                            onExpandedChange = { jadwalExpanded = it },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = "${selectedJadwal!!.judulJadwal} — ${selectedJadwal!!.pengajarNama}",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Pilih Jadwal Mengaji") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = jadwalExpanded) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                    .testTag("absensi_jadwal_dropdown")
                            )
                            ExposedDropdownMenu(
                                expanded = jadwalExpanded,
                                onDismissRequest = { jadwalExpanded = false }
                            ) {
                                activeJadwal.forEach { j ->
                                    DropdownMenuItem(
                                        text = { Text("${j.judulJadwal} (${j.pengajarNama})") },
                                        onClick = {
                                            selectedJadwal = j
                                            jadwalExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Text("Sesi / Waktu:", style = MaterialTheme.typography.labelMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(jadwalSlots) { s ->
                                FilterChip(
                                    selected = selectedSesi == s,
                                    onClick = { selectedSesi = s },
                                    label = { Text(s) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }

                        if (jadwalKitabs.isNotEmpty()) {
                            Text("Kitab yang Dikaji:", style = MaterialTheme.typography.labelMedium)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(jadwalKitabs) { k ->
                                    FilterChip(
                                        selected = selectedKitab == k,
                                        onClick = { selectedKitab = k },
                                        label = { Text(k) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Peserta (${jadwalParticipants.size} santri):",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(
                                onClick = {
                                    jadwalParticipants.forEach { statusBySantriId[it.id] = "Hadir" }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("Semua Hadir") }
                        }

                        if (jadwalParticipants.isEmpty()) {
                            Text(
                                "Belum ada santri terhubung ke jadwal ini. Tambahkan di menu Jadwal Mengaji.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusWarning
                            )
                        } else {
                            jadwalParticipants.forEach { santri ->
                                val st = statusBySantriId[santri.id] ?: "Hadir"
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${santri.namaLengkap} (${santri.kelas})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            items(listOf("Hadir", "Izin", "Sakit", "Tanpa Keterangan")) { opt ->
                                                FilterChip(
                                                    selected = st == opt,
                                                    onClick = { statusBySantriId[santri.id] = opt },
                                                    label = { Text(if (opt == "Tanpa Keterangan") "Alpha" else opt) },
                                                    modifier = Modifier.heightIn(min = 40.dp)
                                                )
                                            }
                                        }
                                        if (st != "Hadir") {
                                            OutlinedTextField(
                                                value = noteBySantriId[santri.id].orEmpty(),
                                                onValueChange = { noteBySantriId[santri.id] = it },
                                                label = { Text("Catatan (opsional)") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else if (scopedSantri.isNotEmpty()) {
                        Text("Pilih Santri:", style = MaterialTheme.typography.labelMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(scopedSantri.indices.toList()) { i ->
                                FilterChip(
                                    selected = selectedIdx == i,
                                    onClick = { selectedIdx = i },
                                    label = { Text(scopedSantri[i].namaLengkap.split(" ").first()) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                        Text("Sesi Kajian / Jamaah:", style = MaterialTheme.typography.labelMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf("Subuh", "Dhuha", "Ashar", "Maghrib", "Isya")) { s ->
                                FilterChip(
                                    selected = manualSesi == s,
                                    onClick = { manualSesi = s },
                                    label = { Text(s) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                        if (kitabList.isNotEmpty()) {
                            Text("Kitab (opsional):", style = MaterialTheme.typography.labelMedium)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    FilterChip(
                                        selected = manualKitab.isBlank(),
                                        onClick = { manualKitab = "" },
                                        label = { Text("Umum") },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                                items(kitabList.map { it.namaKitab }.distinct()) { k ->
                                    FilterChip(
                                        selected = manualKitab == k,
                                        onClick = { manualKitab = k },
                                        label = { Text(k) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }
                        }
                        Text("Status Kehadiran:", style = MaterialTheme.typography.labelMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf("Hadir", "Izin", "Sakit", "Tanpa Keterangan")) { st ->
                                FilterChip(
                                    selected = manualStatus == st,
                                    onClick = { manualStatus = st },
                                    label = { Text(st) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                        OutlinedTextField(manualKet, { manualKet = it }, label = { Text("Keterangan (opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = if (useJadwalMode) selectedJadwal != null && jadwalParticipants.isNotEmpty() else scopedSantri.isNotEmpty(),
                    onClick = {
                        if (useJadwalMode && selectedJadwal != null) {
                            val j = selectedJadwal!!
                            val kId = kitabList.firstOrNull { it.namaKitab.equals(selectedKitab, true) }?.id ?: 0
                            val entries = jadwalParticipants.map { s ->
                                Triple(s, statusBySantriId[s.id] ?: "Hadir", noteBySantriId[s.id].orEmpty())
                            }
                            vm.recordAbsensiBatch(j, tanggal, selectedSesi, kId, selectedKitab, entries)
                        } else if (scopedSantri.isNotEmpty()) {
                            val kId = kitabList.firstOrNull { it.namaKitab.equals(manualKitab, true) }?.id ?: 0
                            vm.recordAbsensi(
                                scopedSantri[selectedIdx.coerceIn(0, scopedSantri.lastIndex)],
                                tanggal,
                                manualSesi,
                                manualStatus,
                                manualKet,
                                kitabId = kId,
                                kitabNama = manualKitab
                            )
                        }
                        showAdd = false
                    },
                    modifier = Modifier.testTag("absensi_save_button")
                ) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Batal") } }
        )
    }

    deleteAbsensiTarget?.let { a ->
        ConfirmDeleteDialog(
            title = "Hapus Catatan Absensi?",
            message = "Absensi ${a.santriNama} pada ${Formatters.formatShortDateId(a.tanggal)} (sesi ${a.sesi}) akan dihapus permanen.",
            confirmTag = "confirm_delete_absensi",
            onDismiss = { deleteAbsensiTarget = null },
            onConfirm = {
                vm.deleteAbsensi(a)
                deleteAbsensiTarget = null
            }
        )
    }
}

@Composable
fun PerizinanScreen(vm: MainViewModel) {
    val role by vm.currentRole.collectAsStateWithLifecycle()
    val config by vm.appConfig.collectAsStateWithLifecycle()
    val santriList by vm.santriList.collectAsStateWithLifecycle()
    val perizinanList by vm.perizinanList.collectAsStateWithLifecycle()
    val canApprove = RoleAccess.canApprovePerizinan(role)
    val selectedChildId by vm.selectedChildId.collectAsStateWithLifecycle()
    val linkedIds = vm.linkedSantriIdsForCurrent()
    val activeWaliIds = remember(santriList, linkedIds, selectedChildId) { vm.scopedSantriIdsForWali(santriList) }
    val canRequest = !RoleAccess.isReadOnlyMonitor(role) && (role != UserRole.WALI_SANTRI || config.waliCanRequestIzin)

    val baseItems = if (role == UserRole.WALI_SANTRI) perizinanList.filter { it.santriId in activeWaliIds } else perizinanList
    var selectedDateIso by remember { mutableStateOf<String?>(null) }
    val visibleItems = remember(baseItems, selectedDateIso) {
        val filterDate = selectedDateIso
        if (filterDate == null) baseItems
        else baseItems.filter { PerizinanReminderReceiver.isDateWithinRange(filterDate, it.tanggalKeluar, it.tanggalKembali) }
    }
    val requestCandidates = if (role == UserRole.WALI_SANTRI) santriList.filter { it.id in linkedIds } else santriList
    var showAdd by remember { mutableStateOf(false) }
    var deleteIzinTarget by remember { mutableStateOf<Perizinan?>(null) }
    val canDelete = RoleAccess.canDeleteData(role)

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (role == UserRole.WALI_SANTRI) {
                item(key = "perizinan_child_switcher") { WaliChildSwitcherBar(vm, santriList) }
            }
            item(key = "perizinan_calendar") {
                PerizinanMonthlyCalendarCard(
                    permits = baseItems,
                    selectedDateIso = selectedDateIso,
                    onSelectDate = { selectedDateIso = it }
                )
            }
            item {
                SectionHeader(
                    title = selectedDateIso?.let { "Perizinan Tanggal ${Formatters.formatShortDateId(it)}" } ?: "Daftar Perizinan Santri",
                    subtitle = if (canApprove) "Disetujui otomatis menjadwalkan pengingat batas kembali (H-1 jam & tepat waktu)" else "Riwayat pengajuan izin keluar pesantren (mendukung multi-hari)"
                )
            }
            if (visibleItems.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = if (selectedDateIso != null) "Tidak Ada Izin di Tanggal Ini" else "Belum Ada Perizinan",
                        description = if (selectedDateIso != null) "Ketuk 'Tampilkan Semua' pada kalender untuk melihat seluruh riwayat izin." else "Pengajuan izin santri akan tampil di sini."
                    )
                }
            } else {
                items(visibleItems, key = { it.id }) { p ->
                    val durationDays = PerizinanReminderReceiver.durationDaysInclusive(p.tanggalKeluar, p.tanggalKembali)
                    ElevatedCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(p.santriNama, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                val (bg, fg) = semanticStatusColors(p.status)
                                StatusPill(p.status, bg, fg)
                            }
                            Text("Alasan: ${p.alasan}", style = MaterialTheme.typography.bodySmall)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Keluar: ${Formatters.formatShortDateId(p.tanggalKeluar)} ${p.jamKeluar}\nKembali: ${Formatters.formatShortDateId(p.tanggalKembali)} ${p.jamKembali}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(shape = RoundedCornerShape(8.dp), color = Emerald50) {
                                    Text(
                                        text = "$durationDays hari",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Emerald900,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Text("Penanggung Jawab: ${p.penanggungJawab}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            if (p.status == "Disetujui") {
                                Surface(shape = RoundedCornerShape(8.dp), color = StatusInfoBg, modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        "Pengingat otomatis aktif: 1 jam sebelum & tepat saat batas kembali.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StatusInfo,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            if (canApprove || canDelete) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (canApprove) {
                                        if (p.status == "Menunggu") {
                                            FilledTonalButton(onClick = { vm.updatePerizinanStatus(p, "Disetujui") }) { Text("Setujui") }
                                            OutlinedButton(onClick = { vm.updatePerizinanStatus(p, "Ditolak") }) { Text("Tolak", color = StatusDanger) }
                                        } else if (p.status == "Disetujui") {
                                            FilledTonalButton(onClick = { vm.updatePerizinanStatus(p, "Sudah Kembali") }) { Text("Tandai Kembali") }
                                        }
                                    }
                                    if (canDelete) {
                                        TextButton(
                                            onClick = { deleteIzinTarget = p },
                                            modifier = Modifier.testTag("delete_izin_${p.id}")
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
        if (canRequest && requestCandidates.isNotEmpty()) {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Ajukan Izin") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("fab_ajukan_izin")
            )
        }
    }

    if (showAdd && requestCandidates.isNotEmpty()) {
        val today = remember { Formatters.todayIso() }
        var selectedIdx by remember { mutableStateOf(0) }
        var alasan by remember { mutableStateOf("") }
        var pj by remember { mutableStateOf("") }
        var tglKeluar by remember { mutableStateOf(selectedDateIso ?: today) }
        var tglKembali by remember { mutableStateOf(selectedDateIso ?: today) }
        var jamKeluar by remember { mutableStateOf("08:00") }
        var jamKembali by remember { mutableStateOf("16:00") }
        val durationDays = remember(tglKeluar, tglKembali) {
            PerizinanReminderReceiver.durationDaysInclusive(tglKeluar, tglKembali)
        }
        val dateValid = tglKembali >= tglKeluar

        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Ajukan Perizinan Santri") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Pilih Santri:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(requestCandidates.indices.toList()) { i ->
                            FilterChip(selected = selectedIdx == i, onClick = { selectedIdx = i }, label = { Text(requestCandidates[i].namaLengkap.split(" ").first()) })
                        }
                    }
                    Text("Rentang Tanggal Izin:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IsoDatePickerField(
                            label = "Tanggal Keluar",
                            dateIso = tglKeluar,
                            onDateSelected = { picked ->
                                tglKeluar = picked
                                if (tglKembali < picked) tglKembali = picked
                            },
                            modifier = Modifier.weight(1f),
                            testTag = "izin_date_start"
                        )
                        IsoDatePickerField(
                            label = "Tanggal Kembali",
                            dateIso = tglKembali,
                            minDateIso = tglKeluar,
                            onDateSelected = { picked ->
                                tglKembali = if (picked < tglKeluar) tglKeluar else picked
                            },
                            modifier = Modifier.weight(1f),
                            testTag = "izin_date_end"
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (dateValid) Emerald50 else StatusDangerBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (dateValid) "Durasi izin: $durationDays hari" else "Tanggal kembali tidak boleh lebih awal dari tanggal keluar.",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (dateValid) Emerald900 else StatusDanger,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(jamKeluar, { jamKeluar = it }, label = { Text("Jam Keluar") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(jamKembali, { jamKembali = it }, label = { Text("Jam Kembali") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(alasan, { alasan = it }, label = { Text("Alasan Izin") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(pj, { pj = it }, label = { Text("Penanggung Jawab / Penjemput") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    enabled = alasan.isNotBlank() && pj.isNotBlank() && dateValid,
                    onClick = {
                        vm.addPerizinan(
                            requestCandidates[selectedIdx],
                            tglKeluar,
                            jamKeluar.trim().ifBlank { "08:00" },
                            tglKembali,
                            jamKembali.trim().ifBlank { "16:00" },
                            alasan.trim(),
                            pj.trim()
                        )
                        showAdd = false
                    },
                    modifier = Modifier.testTag("submit_ajukan_izin")
                ) { Text("Kirim Pengajuan") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Batal") } }
        )
    }

    deleteIzinTarget?.let { p ->
        ConfirmDeleteDialog(
            title = "Hapus Data Perizinan?",
            message = "Riwayat izin ${p.santriNama} (${p.tanggalKeluar}) akan dihapus permanen.",
            confirmTag = "confirm_delete_izin",
            onDismiss = { deleteIzinTarget = null },
            onConfirm = {
                vm.deletePerizinan(p)
                deleteIzinTarget = null
            }
        )
    }
}

@Composable
fun PembinaanScreen(vm: MainViewModel) {
    val role by vm.currentRole.collectAsStateWithLifecycle()
    if (!RoleAccess.canViewPembinaan(role)) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            EmptyStateCard(
                "Akses Terbatas",
                "Catatan kedisiplinan dan pembinaan santri hanya dapat dilihat oleh Pimpinan, Admin, Ustaz, dan Wali Santri terkait.",
                Icons.Outlined.Lock
            )
        }
        return
    }

    val isWali = role == UserRole.WALI_SANTRI
    val santriList by vm.santriList.collectAsStateWithLifecycle()
    val ustazList by vm.ustazList.collectAsStateWithLifecycle()
    val items by vm.pembinaanList.collectAsStateWithLifecycle()
    val selectedChildId by vm.selectedChildId.collectAsStateWithLifecycle()
    val linkedIds = vm.linkedSantriIdsForCurrent()
    val activeWaliIds = remember(santriList, linkedIds, selectedChildId) { vm.scopedSantriIdsForWali(santriList) }
    val activeWaliNames = remember(santriList, activeWaliIds) {
        santriList.filter { it.id in activeWaliIds }.map { it.namaLengkap.trim().lowercase() }.toSet()
    }
    val canManage = RoleAccess.canManagePembinaan(role)
    val scopedSantri = remember(santriList, ustazList, role) { vm.santriForCurrentRole(santriList, ustazList) }
    val scopedIds = remember(scopedSantri) { scopedSantri.map { it.id }.toSet() }
    val visibleItems = remember(items, role, scopedIds, activeWaliIds, activeWaliNames) {
        when (role) {
            UserRole.USTAZ -> items.filter { it.santriId in scopedIds }
            UserRole.WALI_SANTRI -> items.filter {
                it.santriId in activeWaliIds || it.santriNama.trim().lowercase() in activeWaliNames
            }
            else -> items
        }
    }
    var showAdd by remember { mutableStateOf(false) }
    var deletePembinaanTarget by remember { mutableStateOf<Pembinaan?>(null) }
    val canDelete = RoleAccess.canDeleteData(role)

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isWali) {
                item(key = "pembinaan_child_switcher") { WaliChildSwitcherBar(vm, santriList) }
            }
            item {
                val subtitle = when (role) {
                    UserRole.WALI_SANTRI -> "Pengumuman dan catatan pembinaan putra/putri Anda (hanya lihat, tersinkron real-time)"
                    UserRole.USTAZ -> "Catatan perkembangan & pembinaan kelompok kelas Anda"
                    else -> "Tersinkron otomatis ke akun Orang Tua / Wali Santri terkait"
                }
                SectionHeader("Kedisiplinan & Pembinaan", subtitle)
            }
            if (visibleItems.isEmpty()) {
                item {
                    EmptyStateCard(
                        "Belum Ada Catatan",
                        if (isWali) "Alhamdulillah, belum ada catatan pembinaan untuk ananda saat ini."
                        else "Semua santri dalam keadaan tertib."
                    )
                }
            } else {
                items(visibleItems, key = { "pmb_${it.id}" }) { p ->
                    ElevatedCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(p.santriNama, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                val (bg, fg) = semanticStatusColors(p.statusPenyelesaian)
                                StatusPill(p.statusPenyelesaian, bg, fg)
                            }
                            Text("${p.jenisPelanggaran} • Tingkat ${p.tingkat}", style = MaterialTheme.typography.labelMedium, color = StatusWarning)
                            Text(p.kronologi, style = MaterialTheme.typography.bodySmall)
                            Text("Pembinaan: ${p.tindakan}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            if (canManage || canDelete) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (canManage && p.statusPenyelesaian != "Selesai") {
                                        TextButton(onClick = { vm.completePembinaan(p, "Telah dibina dan dievaluasi oleh ustaz.") }) {
                                            Text("Tandai Selesai")
                                        }
                                    }
                                    if (canDelete) {
                                        TextButton(
                                            onClick = { deletePembinaanTarget = p },
                                            modifier = Modifier.testTag("delete_pembinaan_${p.id}")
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
        if (canManage && scopedSantri.isNotEmpty()) {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Catat Pembinaan") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
            )
        }
    }

    if (showAdd && scopedSantri.isNotEmpty()) {
        var idx by remember { mutableStateOf(0) }
        var jenis by remember { mutableStateOf("") }
        var tingkat by remember { mutableStateOf("Ringan") }
        var kronologi by remember { mutableStateOf("") }
        var tindakan by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Catat Pembinaan Santri") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(scopedSantri.indices.toList()) { i ->
                            FilterChip(selected = idx == i, onClick = { idx = i }, label = { Text(scopedSantri[i].namaLengkap.split(" ").first()) })
                        }
                    }
                    OutlinedTextField(jenis, { jenis = it }, label = { Text("Jenis Catatan / Pelanggaran") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Ringan", "Sedang", "Berat").forEach { t ->
                            FilterChip(selected = tingkat == t, onClick = { tingkat = t }, label = { Text(t) })
                        }
                    }
                    OutlinedTextField(kronologi, { kronologi = it }, label = { Text("Kronologi / Perkembangan") })
                    OutlinedTextField(tindakan, { tindakan = it }, label = { Text("Tindakan Pembinaan") })
                }
            },
            confirmButton = {
                Button(enabled = jenis.isNotBlank() && tindakan.isNotBlank(), onClick = {
                    vm.addPembinaan(scopedSantri[idx], jenis, tingkat, kronologi, tindakan)
                    showAdd = false
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Batal") } }
        )
    }

    deletePembinaanTarget?.let { p ->
        ConfirmDeleteDialog(
            title = "Hapus Catatan Pembinaan?",
            message = "Catatan pembinaan ${p.santriNama} (${p.jenisPelanggaran}) akan dihapus permanen.",
            confirmTag = "confirm_delete_pembinaan",
            onDismiss = { deletePembinaanTarget = null },
            onConfirm = {
                vm.deletePembinaan(p)
                deletePembinaanTarget = null
            }
        )
    }
}
