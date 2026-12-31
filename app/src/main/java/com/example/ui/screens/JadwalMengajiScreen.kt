package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.*
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.TeacherOption

private val HARI_OPTIONS = listOf("Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Ahad")
private val SESI_OPTIONS = listOf("Subuh", "Dhuha", "Ashar", "Maghrib", "Isya")

@Composable
fun JadwalMengajiScreen(
    vm: MainViewModel,
    onOpenAbsensiForJadwal: (Int) -> Unit = {}
) {
    val role by vm.currentRole.collectAsStateWithLifecycle()
    val jadwalList by vm.jadwalMengajiList.collectAsStateWithLifecycle()
    val ustazList by vm.ustazList.collectAsStateWithLifecycle()
    val santriList by vm.santriList.collectAsStateWithLifecycle()
    val kitabList by vm.kitabList.collectAsStateWithLifecycle()
    val cloudUsers by vm.cloudUsers.collectAsStateWithLifecycle()
    val localUsers by vm.users.collectAsStateWithLifecycle()
    val canManage = RoleAccess.canManageJadwalMengaji(role)
    val canDelete = RoleAccess.canManageJadwalMengaji(role)

    val teachers = remember(ustazList, santriList, cloudUsers, localUsers) {
        vm.availableTeachers(ustazList, santriList)
    }

    var search by remember { mutableStateOf("") }
    var filterPengajar by remember { mutableStateOf("Semua") }
    var filterHari by remember { mutableStateOf("Semua") }
    var showForm by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<JadwalMengaji?>(null) }
    var deleteTarget by remember { mutableStateOf<JadwalMengaji?>(null) }

    val pengajarFilterOptions = remember(jadwalList) {
        listOf("Semua") + jadwalList.map { it.pengajarNama }.filter { it.isNotBlank() }.distinct().sorted()
    }

    val filtered = remember(jadwalList, search, filterPengajar, filterHari) {
        jadwalList.filter { j ->
            val matchTeacher = filterPengajar == "Semua" || j.pengajarNama.equals(filterPengajar, ignoreCase = true)
            val matchHari = filterHari == "Semua" || j.hariList().any { it.equals(filterHari, ignoreCase = true) }
            val matchSearch = search.isBlank() ||
                j.judulJadwal.contains(search, true) ||
                j.pengajarNama.contains(search, true) ||
                j.kitabNamesCsv.contains(search, true) ||
                j.kelompokKajian.contains(search, true)
            matchTeacher && matchHari && matchSearch
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionHeader(
                    title = "Jadwal Mengaji & Pengajar",
                    subtitle = "1 Ustaz/Pimpinan dapat mengajar ≥1 kitab, ≥1 waktu/sesi, dan kelompok santri sesuai jadwal."
                )
            }
            item {
                Surface(shape = RoundedCornerShape(14.dp), color = Emerald50, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.EventNote, contentDescription = null, tint = Emerald800)
                        Text(
                            "Pimpinan dan Ustaz sama-sama dapat menjadi pengajar (binaan opsional). Absensi harian otomatis terhubung ke jadwal ini.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Emerald900
                        )
                    }
                }
            }
            item {
                SearchBarField(search, { search = it }, "Cari judul jadwal, pengajar, atau kitab...")
            }
            if (pengajarFilterOptions.size > 1) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(pengajarFilterOptions) { p ->
                            FilterChip(
                                selected = filterPengajar == p,
                                onClick = { filterPengajar = p },
                                label = { Text(if (p == "Semua") "Semua Pengajar" else p.split(",").first()) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("Semua") + HARI_OPTIONS) { h ->
                        FilterChip(
                            selected = filterHari == h,
                            onClick = { filterHari = h },
                            label = { Text(h) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }
            if (filtered.isEmpty()) {
                item {
                    EmptyStateCard(
                        "Belum Ada Jadwal Mengaji",
                        if (canManage) "Tekan 'Tambah Jadwal' untuk menyusun pengajar, kitab, waktu, dan santri peserta."
                        else "Jadwal mengaji belum tersedia."
                    )
                }
            } else {
                items(filtered, key = { "jdw_${it.id}_${it.scheduleKey}" }) { j ->
                    val waktuSlots = remember(j.waktuSesiJson) { j.waktuSlots() }
                    val kitabNames = remember(j.kitabNamesCsv) { j.kitabNamesList() }
                    val hariList = remember(j.hariAktifCsv) { j.hariList() }
                    val pesertaCount = remember(j.santriIdsCsv, j.santriNisCsv) {
                        maxOf(j.santriIdsList().size, j.santriNisList().size)
                    }
                    val pesertaPreview = remember(j, santriList) {
                        val nisSet = j.santriNisList().map { it.lowercase() }.toSet()
                        val idSet = j.santriIdsList().toSet()
                        santriList.filter { it.id in idSet || it.nis.lowercase() in nisSet }
                            .take(5)
                            .joinToString(", ") { it.namaLengkap.split(" ").first() }
                    }

                    ElevatedCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(j.judulJadwal, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        j.pengajarNama + if (j.kelompokKajian.isNotBlank()) " • ${j.kelompokKajian}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                val isPimpinan = j.pengajarRole == UserRole.PIMPINAN.code
                                StatusPill(
                                    text = if (isPimpinan) "Pimpinan" else "Ustaz",
                                    containerColor = if (isPimpinan) Gold50 else Emerald50,
                                    contentColor = if (isPimpinan) Gold700 else Emerald800
                                )
                            }

                            // Kitab chips
                            if (kitabNames.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(kitabNames) { k ->
                                        AssistChip(
                                            onClick = {},
                                            label = { Text(k, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            leadingIcon = { Icon(Icons.Outlined.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                            modifier = Modifier.heightIn(min = 40.dp)
                                        )
                                    }
                                }
                            }

                            // Waktu & Hari summary
                            val waktuLabel = waktuSlots.joinToString(" • ") { it.displayLabel() }.ifBlank { "-" }
                            val hariLabel = hariList.joinToString(", ").ifBlank { "Setiap Hari" }
                            InfoLine("Waktu / Sesi", waktuLabel)
                            InfoLine("Hari Aktif", hariLabel)
                            InfoLine(
                                "Santri Peserta",
                                "$pesertaCount santri" + if (pesertaPreview.isNotBlank()) " ($pesertaPreview${if (pesertaCount > 5) ", ..." else ""})" else ""
                            )
                            if (j.catatan.isNotBlank()) {
                                Text(j.catatan, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }

                            if (canManage) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FilledTonalButton(
                                        onClick = { onOpenAbsensiForJadwal(j.id) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("absen_jadwal_${j.id}")
                                    ) {
                                        Icon(Icons.Outlined.FactCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Absen Sekarang", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(
                                        onClick = { editingItem = j },
                                        modifier = Modifier.testTag("edit_jadwal_${j.id}")
                                    ) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "Ubah jadwal ${j.judulJadwal}", tint = Emerald800)
                                    }
                                    if (canDelete) {
                                        IconButton(
                                            onClick = { deleteTarget = j },
                                            modifier = Modifier.testTag("delete_jadwal_${j.id}")
                                        ) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus jadwal ${j.judulJadwal}", tint = StatusDanger)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (canManage) {
            ExtendedFloatingActionButton(
                onClick = { showForm = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Tambah Jadwal") },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .testTag("fab_add_jadwal_mengaji")
            )
        }
    }

    if (showForm || editingItem != null) {
        JadwalMengajiFormDialog(
            initial = editingItem,
            teachers = teachers,
            kitabList = kitabList,
            santriList = santriList.filter { it.status == "Aktif" },
            onDismiss = {
                showForm = false
                editingItem = null
            },
            onSave = { item ->
                vm.saveJadwalMengaji(item)
                showForm = false
                editingItem = null
            }
        )
    }

    deleteTarget?.let { j ->
        ConfirmDeleteDialog(
            title = "Hapus Jadwal Mengaji?",
            message = "Jadwal \"${j.judulJadwal}\" (${j.pengajarNama}) akan dihapus. Riwayat absensi lama tetap tersimpan.",
            confirmTag = "confirm_delete_jadwal",
            onDismiss = { deleteTarget = null },
            onConfirm = {
                vm.deleteJadwalMengaji(j)
                deleteTarget = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JadwalMengajiFormDialog(
    initial: JadwalMengaji?,
    teachers: List<TeacherOption>,
    kitabList: List<Kitab>,
    santriList: List<Santri>,
    onDismiss: () -> Unit,
    onSave: (JadwalMengaji) -> Unit
) {
    val defaultTeacher = remember(initial, teachers) {
        teachers.firstOrNull { initial != null && it.nama.equals(initial.pengajarNama, ignoreCase = true) }
            ?: teachers.firstOrNull()
    }
    var selectedTeacher by remember { mutableStateOf(defaultTeacher) }
    var teacherMenuExpanded by remember { mutableStateOf(false) }

    var judul by remember { mutableStateOf(initial?.judulJadwal.orEmpty()) }
    var kelompok by remember { mutableStateOf(initial?.kelompokKajian.orEmpty()) }
    var catatan by remember { mutableStateOf(initial?.catatan.orEmpty()) }

    val selectedKitabs = remember {
        mutableStateListOf<String>().apply {
            addAll(initial?.kitabNamesList().orEmpty())
        }
    }
    var customKitab by remember { mutableStateOf("") }

    val selectedSlots = remember {
        mutableStateMapOf<String, Pair<String, String>>().apply {
            initial?.waktuSlots()?.forEach { slot ->
                put(slot.sesi, slot.jamMulai to slot.jamSelesai)
            }
            if (isEmpty()) put("Subuh", "05:00" to "06:00")
        }
    }

    val selectedHari = remember {
        mutableStateListOf<String>().apply {
            val existing = initial?.hariList().orEmpty()
            if (existing.isNotEmpty()) addAll(existing) else addAll(listOf("Senin", "Selasa", "Rabu", "Kamis", "Sabtu", "Ahad"))
        }
    }

    val selectedSantriIds = remember {
        mutableStateListOf<Int>().apply {
            val initIds = initial?.santriIdsList().orEmpty().toMutableSet()
            val initNis = initial?.santriNisList().orEmpty().map { it.lowercase() }.toSet()
            santriList.forEach { s ->
                if (s.id in initIds || s.nis.lowercase() in initNis) add(s.id)
            }
        }
    }
    var santriSearch by remember { mutableStateOf("") }

    val allKitabNames = remember(kitabList, selectedKitabs.toList()) {
        (kitabList.map { it.namaKitab.trim() } + selectedKitabs.toList())
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .sorted()
    }

    val kelasGroups = remember(santriList) {
        santriList.map { it.kelas.trim() }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val kelompokGroups = remember(santriList) {
        santriList.map { it.kelompokKajian.trim() }.filter { it.isNotBlank() }.distinct().sorted()
    }

    val filteredSantri = remember(santriList, santriSearch) {
        santriList.filter {
            santriSearch.isBlank() ||
                it.namaLengkap.contains(santriSearch, true) ||
                it.nis.contains(santriSearch, true) ||
                it.kelas.contains(santriSearch, true) ||
                it.kelompokKajian.contains(santriSearch, true)
        }
    }

    val isValid = selectedTeacher != null &&
        judul.isNotBlank() &&
        selectedKitabs.isNotEmpty() &&
        selectedSlots.isNotEmpty() &&
        selectedHari.isNotEmpty() &&
        selectedSantriIds.isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Tambah Jadwal Mengaji" else "Ubah Jadwal Mengaji") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Pengajar Picker (Ustaz + Pimpinan, binaan opsional)
                if (teachers.isEmpty()) {
                    Surface(shape = RoundedCornerShape(10.dp), color = StatusWarningBg) {
                        Text(
                            "Belum ada Ustaz aktif atau Pimpinan terdaftar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusWarning,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else {
                    ExposedDropdownMenuBox(
                        expanded = teacherMenuExpanded,
                        onExpandedChange = { teacherMenuExpanded = it },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = selectedTeacher?.displayLabel().orEmpty(),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Pengajar (Ustaz / Pimpinan)") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = teacherMenuExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .testTag("jadwal_pengajar_dropdown")
                        )
                        ExposedDropdownMenu(
                            expanded = teacherMenuExpanded,
                            onDismissRequest = { teacherMenuExpanded = false }
                        ) {
                            teachers.forEach { t ->
                                DropdownMenuItem(
                                    text = { Text(t.displayLabel()) },
                                    onClick = {
                                        selectedTeacher = t
                                        teacherMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = judul,
                    onValueChange = { judul = it },
                    label = { Text("Judul Jadwal (mis. Kajian Fiqih Pagi)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("jadwal_judul_input")
                )
                OutlinedTextField(
                    value = kelompok,
                    onValueChange = { kelompok = it },
                    label = { Text("Kelompok Kajian / Halaqoh (opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Multi-select Kitab
                Text("Pilih Kitab (bisa ≥1 kitab): ${selectedKitabs.size} dipilih", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                if (allKitabNames.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(allKitabNames) { k ->
                            val isSel = selectedKitabs.any { it.equals(k, ignoreCase = true) }
                            FilterChip(
                                selected = isSel,
                                onClick = {
                                    if (isSel) selectedKitabs.removeAll { it.equals(k, ignoreCase = true) }
                                    else selectedKitabs.add(k)
                                },
                                label = { Text(k, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customKitab,
                        onValueChange = { customKitab = it },
                        label = { Text("Tambah nama kitab manual") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = {
                            val clean = customKitab.trim()
                            if (clean.isNotBlank() && selectedKitabs.none { it.equals(clean, ignoreCase = true) }) {
                                selectedKitabs.add(clean)
                            }
                            customKitab = ""
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("+") }
                }

                // Multi-select Waktu / Sesi
                Text("Waktu / Sesi Mengaji (bisa ≥1 waktu):", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(SESI_OPTIONS) { sesi ->
                        val isSel = selectedSlots.containsKey(sesi)
                        FilterChip(
                            selected = isSel,
                            onClick = {
                                if (isSel) selectedSlots.remove(sesi)
                                else selectedSlots[sesi] = when (sesi) {
                                    "Subuh" -> "05:00" to "06:00"
                                    "Dhuha" -> "08:00" to "09:30"
                                    "Ashar" -> "16:00" to "17:00"
                                    "Maghrib" -> "18:30" to "19:15"
                                    else -> "20:00" to "21:30"
                                }
                            },
                            label = { Text(sesi) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                selectedSlots.keys.toList().forEach { sesi ->
                    val pair = selectedSlots[sesi] ?: ("" to "")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(sesi, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(56.dp))
                        OutlinedTextField(
                            value = pair.first,
                            onValueChange = { selectedSlots[sesi] = it to pair.second },
                            label = { Text("Mulai") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = pair.second,
                            onValueChange = { selectedSlots[sesi] = pair.first to it },
                            label = { Text("Selesai") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Multi-select Hari
                Text("Hari Aktif:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(HARI_OPTIONS) { hari ->
                        val isSel = hari in selectedHari
                        FilterChip(
                            selected = isSel,
                            onClick = {
                                if (isSel) selectedHari.remove(hari) else selectedHari.add(hari)
                            },
                            label = { Text(hari.take(3)) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                // Santri Participants
                Text(
                    "Santri Peserta (${selectedSantriIds.size} dipilih):",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                if (kelasGroups.isNotEmpty() || kelompokGroups.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            AssistChip(
                                onClick = {
                                    selectedSantriIds.clear()
                                    selectedSantriIds.addAll(santriList.map { it.id })
                                },
                                label = { Text("Semua (${santriList.size})") },
                                modifier = Modifier.heightIn(min = 44.dp)
                            )
                        }
                        item {
                            AssistChip(
                                onClick = { selectedSantriIds.clear() },
                                label = { Text("Kosongkan") },
                                modifier = Modifier.heightIn(min = 44.dp)
                            )
                        }
                        items(kelasGroups) { kls ->
                            AssistChip(
                                onClick = {
                                    santriList.filter { it.kelas.equals(kls, true) }.forEach { s ->
                                        if (s.id !in selectedSantriIds) selectedSantriIds.add(s.id)
                                    }
                                },
                                label = { Text("+ Kelas $kls") },
                                modifier = Modifier.heightIn(min = 44.dp)
                            )
                        }
                        items(kelompokGroups) { klp ->
                            AssistChip(
                                onClick = {
                                    santriList.filter { it.kelompokKajian.equals(klp, true) }.forEach { s ->
                                        if (s.id !in selectedSantriIds) selectedSantriIds.add(s.id)
                                    }
                                },
                                label = { Text("+ $klp") },
                                modifier = Modifier.heightIn(min = 44.dp)
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = santriSearch,
                    onValueChange = { santriSearch = it },
                    label = { Text("Cari nama santri...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    filteredSantri.forEach { s ->
                        val checked = s.id in selectedSantriIds
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { c ->
                                    if (c && s.id !in selectedSantriIds) selectedSantriIds.add(s.id)
                                    else if (!c) selectedSantriIds.remove(s.id)
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.namaLengkap, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                Text("${s.kelas} • ${s.kelompokKajian}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = catatan,
                    onValueChange = { catatan = it },
                    label = { Text("Catatan Jadwal (opsional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = {
                    val teacher = selectedTeacher ?: return@Button
                    val matchedIds = selectedKitabs.mapNotNull { kn ->
                        kitabList.firstOrNull { it.namaKitab.equals(kn, true) }?.id
                    }
                    val chosenSantri = santriList.filter { it.id in selectedSantriIds }
                    val slots = selectedSlots.entries.map { (s, p) ->
                        JadwalWaktuSlot(sesi = s, jamMulai = p.first.trim(), jamSelesai = p.second.trim())
                    }
                    val item = (initial ?: JadwalMengaji(
                        pengajarNama = teacher.nama,
                        judulJadwal = judul.trim()
                    )).copy(
                        pengajarId = teacher.id,
                        pengajarNama = teacher.nama,
                        pengajarRole = teacher.roleCode,
                        judulJadwal = judul.trim(),
                        kelompokKajian = kelompok.trim(),
                        kitabIdsCsv = matchedIds.joinToString(","),
                        kitabNamesCsv = selectedKitabs.joinToString(","),
                        waktuSesiJson = JadwalWaktuCodec.encode(slots),
                        hariAktifCsv = selectedHari.joinToString(","),
                        santriIdsCsv = chosenSantri.joinToString(",") { it.id.toString() },
                        santriNisCsv = chosenSantri.joinToString(",") { it.nis },
                        isActive = true,
                        catatan = catatan.trim()
                    )
                    onSave(item)
                },
                modifier = Modifier.testTag("jadwal_save_button")
            ) { Text("Simpan Jadwal") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
