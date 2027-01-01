package com.example.data.cloud

import com.example.data.model.DailyQuote
import com.example.data.model.HafalanKitab
import com.example.data.model.JadwalMengaji
import com.example.data.model.Kegiatan
import com.example.data.model.KirimanUang
import com.example.data.model.Kitab
import com.example.data.model.MateriKajian
import com.example.data.model.Pembinaan
import com.example.data.model.Pengumuman
import com.example.data.model.PenilaianSantri
import com.example.data.model.Perizinan
import com.example.data.model.RekeningPesantren
import com.example.data.model.SantriKitabMap
import com.example.data.model.StudentBill
import com.example.data.model.UserRole
import org.json.JSONObject

object CloudPayloadMapper {

    val PENGUMUMAN_TARGET_OPTIONS: List<String> = listOf(
        "Wali Santri",
        "Ustaz",
        "Alumni",
        "Jama'ah",
        "Pengurus"
    )

    fun parsePengumumanTargets(raw: String): List<String> {
        val clean = raw.trim()
        if (clean.isBlank() ||
            clean.equals("Semua Pengguna", ignoreCase = true) ||
            clean.lowercase() == "semua" ||
            clean.lowercase() == "seluruh pengguna"
        ) return listOf("Semua Pengguna")
        return clean.split(Regex("[,;|]+"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .ifEmpty { listOf("Semua Pengguna") }
    }

    fun formatPengumumanTargets(selected: Set<String>, isAll: Boolean): String {
        if (isAll || selected.isEmpty()) return "Semua Pengguna"
        val ordered = PENGUMUMAN_TARGET_OPTIONS.filter { opt ->
            selected.any { it.equals(opt, ignoreCase = true) }
        }
        if (ordered.size == PENGUMUMAN_TARGET_OPTIONS.size) return "Semua Pengguna"
        return if (ordered.isNotEmpty()) ordered.joinToString(", ")
        else selected.map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(", ").ifBlank { "Semua Pengguna" }
    }

    fun matchesAudience(
        target: String,
        role: UserRole,
        isAlsoAlumni: Boolean = false,
        isAlsoJamaah: Boolean = false,
        santriClasses: Set<String> = emptySet(),
        santriGroups: Set<String> = emptySet()
    ): Boolean {
        val clean = target.trim().lowercase()
        if (clean.isBlank()) return true
        val tokens = clean.split(Regex("[,;|]+")).map { it.trim() }.filter { it.isNotBlank() }
        if (tokens.any { it == "semua" || it == "semua pengguna" || it == "seluruh" || it == "seluruh pengguna" || it == "umum" || it.contains("semua pengguna") || it.contains("seluruh") }) {
            return true
        }
        if (role == UserRole.SUPER_ADMIN || role == UserRole.ADMIN || role == UserRole.PIMPINAN) {
            return true
        }
        return tokens.any { tok ->
            when (role) {
                UserRole.WALI_SANTRI -> {
                    tok.contains("wali") ||
                        tok.contains("orang tua") ||
                        tok == "santri" ||
                        tok == "semua santri" ||
                        (isAlsoAlumni && tok.contains("alumni")) ||
                        (isAlsoJamaah && (tok.contains("jamaah") || tok.contains("jama'ah"))) ||
                        santriClasses.any { it.isNotBlank() && tok.contains(it.lowercase()) } ||
                        santriGroups.any { it.isNotBlank() && tok.contains(it.lowercase()) }
                }
                UserRole.USTAZ -> {
                    tok.contains("ustaz") ||
                        tok.contains("ustadz") ||
                        tok.contains("asatidz") ||
                        tok.contains("pengajar") ||
                        tok.contains("pengurus") ||
                        tok.contains("guru") ||
                        (tok.contains("santri") && !tok.contains("wali"))
                }
                UserRole.ALUMNI -> tok.contains("alumni")
                UserRole.JAMAAH -> tok.contains("jamaah") || tok.contains("jama'ah") || tok.contains("majelis")
                else -> true
            }
        }
    }

    fun pengumumanKey(p: Pengumuman): String =
        sanitizeFirestoreId("ann_${p.tanggal}_${p.judul.take(40)}")

    fun toRecord(p: Pengumuman, ownerUid: String, updatedBy: String): CloudOperationalRecord {
        val json = JSONObject().apply {
            put("judul", p.judul)
            put("isi", p.isi)
            put("tanggal", p.tanggal)
            put("pembuat", p.pembuat)
            put("targetPenerima", p.targetPenerima)
            put("status", p.status)
        }.toString()
        return CloudOperationalRecord(
            docKey = pengumumanKey(p),
            collectionType = CloudCollections.PENGUMUMAN,
            ownerUid = ownerUid,
            title = p.judul.take(150),
            status = p.status.ifBlank { "Diterbitkan" },
            category = p.targetPenerima.ifBlank { "Semua Pengguna" },
            dateIso = p.tanggal,
            targetAudience = p.targetPenerima.ifBlank { "Semua Pengguna" },
            payloadJson = json,
            updatedBy = updatedBy
        )
    }

    fun toPengumuman(rec: CloudOperationalRecord): Pengumuman? {
        val json = safeJson(rec.payloadJson)
        val judul = json.optString("judul").ifBlank { rec.title }.trim()
        if (judul.isBlank()) return null
        val isi = json.optString("isi").ifBlank { json.optString("Isi") }.trim()
        val tanggal = json.optString("tanggal").ifBlank { rec.dateIso }.trim()
        val pembuat = json.optString("pembuat").ifBlank { json.optString("Penerbit") }.ifBlank { rec.updatedBy.ifBlank { "Admin Pesantren" } }
        val target = json.optString("targetPenerima").ifBlank { rec.targetAudience.ifBlank { rec.category.ifBlank { "Semua Pengguna" } } }
        val status = json.optString("status").ifBlank { rec.status.ifBlank { "Diterbitkan" } }
        return Pengumuman(
            judul = judul,
            isi = isi.ifBlank { judul },
            tanggal = tanggal,
            pembuat = pembuat,
            targetPenerima = target,
            status = status
        )
    }

    fun kegiatanKey(k: Kegiatan): String =
        sanitizeFirestoreId("keg_${k.tanggal}_${k.namaKegiatan.take(40)}")

    fun toRecord(k: Kegiatan, ownerUid: String, updatedBy: String): CloudOperationalRecord {
        val json = JSONObject().apply {
            put("namaKegiatan", k.namaKegiatan)
            put("tanggal", k.tanggal)
            put("waktu", k.waktu)
            put("lokasi", k.lokasi)
            put("penanggungJawab", k.penanggungJawab)
            put("deskripsi", k.deskripsi)
            put("peserta", k.peserta)
            put("status", k.status)
        }.toString()
        return CloudOperationalRecord(
            docKey = kegiatanKey(k),
            collectionType = CloudCollections.KEGIATAN,
            ownerUid = ownerUid,
            title = k.namaKegiatan.take(150),
            status = k.status.ifBlank { "Terjadwal" },
            category = k.peserta.ifBlank { "Semua Pengguna" },
            dateIso = k.tanggal,
            targetAudience = k.peserta.ifBlank { "Semua Pengguna" },
            payloadJson = json,
            updatedBy = updatedBy
        )
    }

    fun toKegiatan(rec: CloudOperationalRecord): Kegiatan? {
        val json = safeJson(rec.payloadJson)
        val nama = json.optString("namaKegiatan").ifBlank { rec.title }.trim()
        if (nama.isBlank()) return null
        return Kegiatan(
            namaKegiatan = nama,
            tanggal = json.optString("tanggal").ifBlank { rec.dateIso },
            waktu = json.optString("waktu").ifBlank { "Menyesuaikan" },
            lokasi = json.optString("lokasi").ifBlank { "Komplek Pesantren" },
            penanggungJawab = json.optString("penanggungJawab").ifBlank { rec.updatedBy.ifBlank { "Pengurus" } },
            deskripsi = json.optString("deskripsi").ifBlank { "-" },
            peserta = json.optString("peserta").ifBlank { rec.targetAudience.ifBlank { rec.category.ifBlank { "Semua Pengguna" } } },
            status = json.optString("status").ifBlank { rec.status.ifBlank { "Terjadwal" } }
        )
    }

    fun quoteKey(q: DailyQuote): String =
        sanitizeFirestoreId("qt_${q.tanggal}_${q.judul.take(36)}")

    fun toRecord(q: DailyQuote, ownerUid: String, updatedBy: String): CloudOperationalRecord {
        val syncedImage = q.imageUri.takeIf {
            it.startsWith("http://") ||
                it.startsWith("https://") ||
                it.startsWith("data:image/")
        }.orEmpty()
        val json = JSONObject().apply {
            put("judul", q.judul)
            put("kutipan", q.kutipan)
            put("sumber", q.sumber)
            put("referensi", q.referensi)
            put("penjelasan", q.penjelasan)
            put("tanggal", q.tanggal)
            put("imageUri", syncedImage)
            put("templateId", q.templateId.ifBlank { "EMERALD" })
        }.toString()
        return CloudOperationalRecord(
            docKey = quoteKey(q),
            collectionType = CloudCollections.QUOTES,
            ownerUid = ownerUid,
            title = q.judul.take(150),
            status = "Terbit",
            category = "Quotes",
            dateIso = q.tanggal,
            targetAudience = "Semua Pengguna",
            payloadJson = json,
            updatedBy = updatedBy
        )
    }

    fun toQuote(rec: CloudOperationalRecord): DailyQuote? {
        val json = safeJson(rec.payloadJson)
        val kutipan = json.optString("kutipan").trim()
        val judul = json.optString("judul").ifBlank { rec.title }.trim()
        if (kutipan.isBlank() && judul.isBlank()) return null
        return DailyQuote(
            judul = judul.ifBlank { "Hikmah Harian" },
            kutipan = kutipan.ifBlank { judul },
            sumber = json.optString("sumber").ifBlank { "Ulama Salaf" },
            referensi = json.optString("referensi"),
            penjelasan = json.optString("penjelasan"),
            tanggal = json.optString("tanggal").ifBlank { rec.dateIso },
            imageUri = json.optString("imageUri"),
            templateId = json.optString("templateId").ifBlank { "EMERALD" }
        )
    }

    fun articleKey(a: com.example.data.model.IslamicArticle): String =
        sanitizeFirestoreId("art_${a.tanggalPublikasi}_${a.judul.take(40)}")

    fun toRecord(
        a: com.example.data.model.IslamicArticle,
        ownerUid: String,
        updatedBy: String
    ): CloudOperationalRecord {
        val json = JSONObject().apply {
            put("judul", a.judul)
            put("kategori", a.kategori)
            put("isi", a.isi)
            put("penulis", a.penulis)
            put("referensi", a.referensi)
            put("tanggalPublikasi", a.tanggalPublikasi)
            put("estimasiMenit", a.estimasiMenit)
            put("isWeekly", a.isWeekly)
            put("status", a.status)
        }.toString()
        return CloudOperationalRecord(
            docKey = articleKey(a),
            collectionType = CloudCollections.ARTICLES,
            ownerUid = ownerUid,
            title = a.judul.take(150),
            status = a.status.ifBlank { "Diterbitkan" },
            category = a.kategori.ifBlank { "Akhlak" },
            dateIso = a.tanggalPublikasi,
            targetAudience = "Semua Pengguna",
            payloadJson = json,
            updatedBy = updatedBy
        )
    }

    fun toArticle(rec: CloudOperationalRecord): com.example.data.model.IslamicArticle? {
        val json = safeJson(rec.payloadJson)
        val judul = json.optString("judul").ifBlank { rec.title }.trim()
        val isi = json.optString("isi").trim()
        if (judul.isBlank() || isi.isBlank()) return null
        return com.example.data.model.IslamicArticle(
            judul = judul,
            kategori = json.optString("kategori").ifBlank { rec.category.ifBlank { "Akhlak" } },
            isi = isi,
            penulis = json.optString("penulis").ifBlank { rec.updatedBy.ifBlank { "Pengurus" } },
            referensi = json.optString("referensi"),
            tanggalPublikasi = json.optString("tanggalPublikasi").ifBlank { rec.dateIso },
            estimasiMenit = json.optInt("estimasiMenit", 3).coerceAtLeast(1),
            isWeekly = json.optBoolean("isWeekly", false),
            status = json.optString("status").ifBlank { rec.status.ifBlank { "Diterbitkan" } }
        )
    }

    fun kitabKey(k: Kitab): String =
        sanitizeFirestoreId("ktb_${k.namaKitab.take(40)}_${k.bidang.take(20)}")

    fun toRecord(k: Kitab, ownerUid: String, updatedBy: String): CloudOperationalRecord {
        val json = JSONObject().apply {
            put("namaKitab", k.namaKitab)
            put("pengarang", k.pengarang)
            put("bidang", k.bidang)
            put("tingkatan", k.tingkatan)
            put("ustazPengampu", k.ustazPengampu)
            put("kelompokKajian", k.kelompokKajian)
            put("jadwal", k.jadwal)
            put("jenisPembelajaran", k.jenisPembelajaran)
            put("isActive", k.isActive)
            put("sourceUrl", k.sourceUrl)
            put("judulArab", k.judulArab)
            put("mazhab", k.mazhab)
        }.toString()
        return CloudOperationalRecord(
            docKey = kitabKey(k),
            collectionType = CloudCollections.KITAB,
            ownerUid = ownerUid,
            title = k.namaKitab.take(150),
            status = if (k.isActive) "Aktif" else "Nonaktif",
            category = k.bidang,
            dateIso = "",
            targetAudience = k.kelompokKajian.ifBlank { "Semua Pengguna" },
            payloadJson = json,
            updatedBy = updatedBy
        )
    }

    fun toKitab(rec: CloudOperationalRecord): Kitab? {
        val json = safeJson(rec.payloadJson)
        val nama = json.optString("namaKitab").ifBlank { rec.title }.trim()
        if (nama.isBlank()) return null
        return Kitab(
            namaKitab = nama,
            pengarang = json.optString("pengarang"),
            bidang = json.optString("bidang").ifBlank { rec.category.ifBlank { "Fiqih" } },
            tingkatan = json.optString("tingkatan").ifBlank { "Wustha" },
            ustazPengampu = json.optString("ustazPengampu").ifBlank { rec.updatedBy },
            kelompokKajian = json.optString("kelompokKajian"),
            jadwal = json.optString("jadwal"),
            jenisPembelajaran = json.optString("jenisPembelajaran").ifBlank { "Dikaji & Dihafal" },
            isActive = json.optBoolean("isActive", true),
            sourceUrl = json.optString("sourceUrl"),
            judulArab = json.optString("judulArab"),
            mazhab = json.optString("mazhab").ifBlank { "SYAFIYYAH" }
        )
    }

    fun materiKey(m: MateriKajian): String =
        sanitizeFirestoreId("mat_${m.tanggal}_${m.kitabNama.take(24)}_${m.judulMateri.take(28)}")

    fun toRecord(m: MateriKajian, ownerUid: String, updatedBy: String): CloudOperationalRecord {
        val json = JSONObject().apply {
            put("kitabNama", m.kitabNama)
            put("bab", m.bab)
            put("judulMateri", m.judulMateri)
            put("halaman", m.halaman)
            put("baitBagian", m.baitBagian)
            put("tanggal", m.tanggal)
            put("ustazNama", m.ustazNama)
            put("ringkasan", m.ringkasan)
            put("progresPersen", m.progresPersen)
        }.toString()
        return CloudOperationalRecord(
            docKey = materiKey(m),
            collectionType = CloudCollections.MATERI,
            ownerUid = ownerUid,
            title = "${m.kitabNama}: ${m.judulMateri}".take(150),
            status = "${m.progresPersen}%",
            category = m.kitabNama,
            dateIso = m.tanggal,
            targetAudience = "Semua Pengguna",
            payloadJson = json,
            updatedBy = updatedBy
        )
    }

    fun toMateri(rec: CloudOperationalRecord, resolvedKitabId: Int = 0): MateriKajian? {
        val json = safeJson(rec.payloadJson)
        val judul = json.optString("judulMateri").trim()
        val kitabNama = json.optString("kitabNama").ifBlank { rec.category }.trim()
        if (judul.isBlank() || kitabNama.isBlank()) return null
        return MateriKajian(
            kitabId = resolvedKitabId,
            kitabNama = kitabNama,
            bab = json.optString("bab"),
            judulMateri = judul,
            halaman = json.optString("halaman"),
            baitBagian = json.optString("baitBagian"),
            tanggal = json.optString("tanggal").ifBlank { rec.dateIso },
            ustazNama = json.optString("ustazNama").ifBlank { rec.updatedBy },
            ringkasan = json.optString("ringkasan"),
            progresPersen = json.optInt("progresPersen", 0).coerceIn(0, 100)
        )
    }

    fun rekeningKey(r: RekeningPesantren): String =
        sanitizeFirestoreId("rek_${r.namaBank.take(16)}_${r.nomorRekening.filter { it.isDigit() }.ifBlank { r.nomorRekening }}")

    fun toRecord(r: RekeningPesantren, ownerUid: String, updatedBy: String): CloudOperationalRecord {
        val resolvedType = com.example.data.model.RekeningChannels.resolveTipeAkun(r.namaBank, r.tipeAkun)
        val json = JSONObject().apply {
            put("namaBank", r.namaBank)
            put("nomorRekening", r.nomorRekening)
            put("atasNama", r.atasNama)
            put("peruntukan", r.peruntukan)
            put("saldoTercatat", r.saldoTercatat)
            put("catatan", r.catatan)
            put("isActive", r.isActive)
            put("tipeAkun", resolvedType)
        }.toString()
        return CloudOperationalRecord(
            docKey = rekeningKey(r),
            collectionType = CloudCollections.REKENING,
            ownerUid = ownerUid,
            title = "${r.namaBank} • ${r.nomorRekening}".take(150),
            status = if (r.isActive) "Aktif" else "Nonaktif",
            category = r.peruntukan.ifBlank { "Semua" },
            nominal = r.saldoTercatat.coerceAtLeast(0L),
            targetAudience = "Semua Pengguna",
            payloadJson = json,
            updatedBy = updatedBy
        )
    }

    fun toRekening(rec: CloudOperationalRecord): RekeningPesantren? {
        val json = safeJson(rec.payloadJson)
        val bank = json.optString("namaBank").trim()
        val nomor = json.optString("nomorRekening").trim()
        if (bank.isBlank() || nomor.isBlank()) return null
        val resolvedType = com.example.data.model.RekeningChannels.resolveTipeAkun(bank, json.optString("tipeAkun"))
        return RekeningPesantren(
            namaBank = bank,
            nomorRekening = nomor,
            atasNama = json.optString("atasNama"),
            peruntukan = json.optString("peruntukan").ifBlank { rec.category.ifBlank { "Semua" } },
            saldoTercatat = json.optLong("saldoTercatat", rec.nominal),
            catatan = json.optString("catatan"),
            isActive = json.optBoolean("isActive", rec.status != "Nonaktif"),
            tipeAkun = resolvedType
        )
    }

    fun billKey(b: StudentBill): String =
        sanitizeFirestoreId("bill_${b.nis}_${b.bulanPeriode}_${b.judulTagihan.take(40)}")

    fun toRecord(
        b: StudentBill,
        ownerUid: String,
        recipientUids: List<String>,
        updatedBy: String
    ): CloudOperationalRecord {
        val remoteBukti = b.buktiBayarUri.takeIf { it.startsWith("http://") || it.startsWith("https://") }.orEmpty()
        val json = JSONObject().apply {
            put("santriNama", b.santriNama)
            put("nis", b.nis)
            put("judulTagihan", b.judulTagihan)
            put("jenis", b.jenis)
            put("bulanPeriode", b.bulanPeriode)
            put("nominal", b.nominal)
            put("komponenBulanan", b.komponenBulanan)
            put("komponenUangMakan", b.komponenUangMakan)
            put("komponenUangJajan", b.komponenUangJajan)
            put("terbayar", b.terbayar)
            put("status", b.status)
            put("jatuhTempo", b.jatuhTempo)
            put("buktiBayarUri", remoteBukti)
            put("statusVerifikasi", b.statusVerifikasi)
            put("tanggalKirimBukti", b.tanggalKirimBukti)
            put("catatanPembayaran", b.catatanPembayaran)
            put("verifikasiOleh", b.verifikasiOleh)
            put("lastKirimanNomor", b.lastKirimanNomor)
        }.toString()
        return CloudOperationalRecord(
            docKey = billKey(b),
            collectionType = CloudCollections.BILLS,
            ownerUid = recipientUids.firstOrNull() ?: ownerUid,
            santriNis = b.nis,
            title = "${b.judulTagihan} - ${b.santriNama}".take(150),
            status = b.status,
            category = b.jenis,
            nominal = b.nominal.coerceAtLeast(0L),
            dateIso = b.jatuhTempo,
            targetAudience = "Wali Santri",
            recipientUids = recipientUids.distinct().take(40),
            payloadJson = json,
            updatedBy = updatedBy
        )
    }

    fun toBill(rec: CloudOperationalRecord, resolvedSantriId: Int): StudentBill? {
        val json = safeJson(rec.payloadJson)
        val nis = json.optString("nis").ifBlank { rec.santriNis }.trim()
        val judul = json.optString("judulTagihan").ifBlank { rec.title }.trim()
        if (nis.isBlank() || judul.isBlank()) return null
        return StudentBill(
            santriId = resolvedSantriId,
            santriNama = json.optString("santriNama"),
            nis = nis,
            judulTagihan = judul,
            jenis = json.optString("jenis").ifBlank { rec.category.ifBlank { "Bulanan" } },
            bulanPeriode = json.optString("bulanPeriode"),
            nominal = json.optLong("nominal", rec.nominal),
            komponenBulanan = json.optLong("komponenBulanan", 0L),
            komponenUangMakan = json.optLong("komponenUangMakan", 0L),
            komponenUangJajan = json.optLong("komponenUangJajan", 0L),
            terbayar = json.optLong("terbayar", 0L),
            status = json.optString("status").ifBlank { rec.status.ifBlank { "Belum Lunas" } },
            jatuhTempo = json.optString("jatuhTempo").ifBlank { rec.dateIso },
            buktiBayarUri = json.optString("buktiBayarUri"),
            statusVerifikasi = json.optString("statusVerifikasi").ifBlank { "BELUM_BAYAR" },
            tanggalKirimBukti = json.optString("tanggalKirimBukti"),
            catatanPembayaran = json.optString("catatanPembayaran"),
            verifikasiOleh = json.optString("verifikasiOleh"),
            lastKirimanNomor = json.optString("lastKirimanNomor")
        )
    }

    fun penilaianKey(item: PenilaianSantri): String =
        sanitizeFirestoreId("nil_${item.periode}_${item.nis}")

    fun toRecord(
        item: PenilaianSantri,
        ownerUid: String,
        recipientUids: List<String>,
        updatedBy: String
    ): CloudOperationalRecord {
        val json = JSONObject().apply {
            put("santriNama", item.santriNama)
            put("nis", item.nis)
            put("kelas", item.kelas)
            put("kelompokKajian", item.kelompokKajian)
            put("ustazNama", item.ustazNama)
            put("periode", item.periode)
            put("tanggal", item.tanggal)
            put("nilaiAdab", item.nilaiAdab)
            put("nilaiIbadah", item.nilaiIbadah)
            put("nilaiAkademik", item.nilaiAkademik)
            put("nilaiHafalan", item.nilaiHafalan)
            put("nilaiKebersihan", item.nilaiKebersihan)
            put("rataRata", item.rataRata)
            put("predikat", item.predikat)
            put("kitabDikaji", item.kitabDikaji)
            put("kitabDihafal", item.kitabDihafal)
            put("capaianHafalanKitab", item.capaianHafalanKitab)
            put("catatanUstaz", item.catatanUstaz)
            put("tindakLanjut", item.tindakLanjut)
            put("fanIlmu", item.fanIlmu)
            put("semester", item.semester)
            put("tahunAjaran", item.tahunAjaran)
        }.toString()
        return CloudOperationalRecord(
            docKey = penilaianKey(item),
            collectionType = CloudCollections.PENILAIAN,
            ownerUid = recipientUids.firstOrNull() ?: ownerUid,
            santriNis = item.nis,
            title = "Penilaian ${item.santriNama} (${item.periode})".take(150),
            status = item.predikat,
            category = item.periode,
            nominal = item.rataRata.toLong().coerceAtLeast(0L),
            dateIso = item.tanggal,
            targetAudience = "Wali Santri",
            recipientUids = recipientUids.distinct().take(40),
            payloadJson = json,
            updatedBy = updatedBy
        )
    }

    fun toPenilaian(rec: CloudOperationalRecord, resolvedSantriId: Int): PenilaianSantri? {
        val json = safeJson(rec.payloadJson)
        val nis = json.optString("nis").ifBlank { rec.santriNis }.trim()
        val periode = json.optString("periode").ifBlank { rec.category }.trim()
        if (nis.isBlank() || periode.isBlank()) return null
        return PenilaianSantri(
            santriId = resolvedSantriId,
            santriNama = json.optString("santriNama"),
            nis = nis,
            kelas = json.optString("kelas"),
            kelompokKajian = json.optString("kelompokKajian"),
            ustazId = 0,
            ustazNama = json.optString("ustazNama").ifBlank { rec.updatedBy },
            periode = periode,
            tanggal = json.optString("tanggal").ifBlank { rec.dateIso },
            nilaiAdab = json.optInt("nilaiAdab", 0),
            nilaiIbadah = json.optInt("nilaiIbadah", 0),
            nilaiAkademik = json.optInt("nilaiAkademik", 0),
            nilaiHafalan = json.optInt("nilaiHafalan", 0),
            nilaiKebersihan = json.optInt("nilaiKebersihan", 0),
            rataRata = json.optInt("rataRata", rec.nominal.toInt()),
            predikat = json.optString("predikat").ifBlank { rec.status },
            kitabDikaji = json.optString("kitabDikaji"),
            kitabDihafal = json.optString("kitabDihafal"),
            capaianHafalanKitab = json.optString("capaianHafalanKitab"),
            catatanUstaz = json.optString("catatanUstaz"),
            tindakLanjut = json.optString("tindakLanjut"),
            fanIlmu = json.optString("fanIlmu"),
            semester = json.optString("semester"),
            tahunAjaran = json.optString("tahunAjaran")
        )
    }

    fun hafalanKey(item: HafalanKitab): String =
        sanitizeFirestoreId("haf_${item.tanggalSetoran}_${item.nis}_${item.kitabNama.take(20)}_${item.babBagian.take(18)}")

    fun toRecord(
        item: HafalanKitab,
        ownerUid: String,
        recipientUids: List<String>,
        updatedBy: String
    ): CloudOperationalRecord {
        val json = JSONObject().apply {
            put("santriNama", item.santriNama)
            put("nis", item.nis)
            put("kitabNama", item.kitabNama)
            put("babBagian", item.babBagian)
            put("targetHafalan", item.targetHafalan)
            put("hasilHafalan", item.hasilHafalan)
            put("tanggalSetoran", item.tanggalSetoran)
            put("ustazPemeriksa", item.ustazPemeriksa)
            put("nilai", item.nilai)
            put("kesalahan", item.kesalahan)
            put("koreksi", item.koreksi)
            put("catatan", item.catatan)
            put("status", item.status)
            put("kelancaran", item.kelancaran)
            put("ketepatanBacaan", item.ketepatanBacaan)
            put("ketepatanMatan", item.ketepatanMatan)
            put("pemahaman", item.pemahaman)
            put("kemampuanMenjelaskan", item.kemampuanMenjelaskan)
            put("predikat", item.predikat)
        }.toString()
        return CloudOperationalRecord(
            docKey = hafalanKey(item),
            collectionType = CloudCollections.HAFALAN,
            ownerUid = recipientUids.firstOrNull() ?: ownerUid,
            santriNis = item.nis,
            title = "${item.kitabNama} - ${item.santriNama}".take(150),
            status = item.status,
            category = item.predikat,
            nominal = item.nilai.toLong().coerceAtLeast(0L),
            dateIso = item.tanggalSetoran,
            targetAudience = "Wali Santri",
            recipientUids = recipientUids.distinct().take(40),
            payloadJson = json,
            updatedBy = updatedBy
        )
    }

    fun toHafalan(
        rec: CloudOperationalRecord,
        resolvedSantriId: Int,
        resolvedKitabId: Int
    ): HafalanKitab? {
        val json = safeJson(rec.payloadJson)
        val nis = json.optString("nis").ifBlank { rec.santriNis }.trim()
        val kitabNama = json.optString("kitabNama").trim()
        if (nis.isBlank() || kitabNama.isBlank()) return null
        return HafalanKitab(
            santriId = resolvedSantriId,
            santriNama = json.optString("santriNama"),
            nis = nis,
            kitabId = resolvedKitabId,
            kitabNama = kitabNama,
            babBagian = json.optString("babBagian"),
            targetHafalan = json.optString("targetHafalan"),
            hasilHafalan = json.optString("hasilHafalan"),
            tanggalSetoran = json.optString("tanggalSetoran").ifBlank { rec.dateIso },
            ustazPemeriksa = json.optString("ustazPemeriksa").ifBlank { rec.updatedBy },
            nilai = json.optInt("nilai", rec.nominal.toInt()),
            kesalahan = json.optString("kesalahan"),
            koreksi = json.optString("koreksi"),
            catatan = json.optString("catatan"),
            status = json.optString("status").ifBlank { rec.status },
            kelancaran = json.optInt("kelancaran", 80),
            ketepatanBacaan = json.optInt("ketepatanBacaan", 80),
            ketepatanMatan = json.optInt("ketepatanMatan", 80),
            pemahaman = json.optInt("pemahaman", 80),
            kemampuanMenjelaskan = json.optInt("kemampuanMenjelaskan", 80),
            predikat = json.optString("predikat").ifBlank { rec.category }
        )
    }

    fun perizinanKey(item: Perizinan): String =
        sanitizeFirestoreId("iz_${item.tanggalPengajuan}_${item.nis}_${item.tanggalKeluar}_${item.alasan.take(24)}")

    fun toRecord(
        item: Perizinan,
        ownerUid: String,
        recipientUids: List<String>,
        updatedBy: String
    ): CloudOperationalRecord {
        val json = JSONObject().apply {
            put("santriNama", item.santriNama)
            put("nis", item.nis)
            put("tanggalPengajuan", item.tanggalPengajuan)
            put("tanggalKeluar", item.tanggalKeluar)
            put("jamKeluar", item.jamKeluar)
            put("tanggalKembali", item.tanggalKembali)
            put("jamKembali", item.jamKembali)
            put("alasan", item.alasan)
            put("penanggungJawab", item.penanggungJawab)
            put("petugasPemberi", item.petugasPemberi)
            put("status", item.status)
        }.toString()
        val cleanRecipients = (recipientUids + ownerUid).filter { it.isNotBlank() }.distinct().take(40)
        return CloudOperationalRecord(
            docKey = perizinanKey(item),
            collectionType = CloudCollections.PERIZINAN,
            ownerUid = ownerUid,
            santriNis = item.nis,
            title = "Izin ${item.santriNama}".take(150),
            status = item.status.ifBlank { "Menunggu" },
            category = "Perizinan",
            dateIso = item.tanggalKeluar.ifBlank { item.tanggalPengajuan },
            targetAudience = "Wali Santri",
            recipientUids = cleanRecipients,
            payloadJson = json,
            updatedBy = updatedBy
        )
    }

    fun toPerizinan(rec: CloudOperationalRecord, resolvedSantriId: Int): Perizinan? {
        val json = safeJson(rec.payloadJson)
        val nis = json.optString("nis").ifBlank { rec.santriNis }.trim()
        val alasan = json.optString("alasan").ifBlank { json.optString("Alasan") }.trim()
        if (nis.isBlank() && alasan.isBlank()) return null
        return Perizinan(
            santriId = resolvedSantriId,
            santriNama = json.optString("santriNama").ifBlank { rec.title.removePrefix("Izin ").trim() },
            nis = nis,
            tanggalPengajuan = json.optString("tanggalPengajuan").ifBlank { rec.dateIso },
            tanggalKeluar = json.optString("tanggalKeluar").ifBlank { rec.dateIso },
            jamKeluar = json.optString("jamKeluar").ifBlank { "08:00" },
            tanggalKembali = json.optString("tanggalKembali").ifBlank { rec.dateIso },
            jamKembali = json.optString("jamKembali").ifBlank { "17:00" },
            alasan = alasan.ifBlank { rec.title },
            penanggungJawab = json.optString("penanggungJawab").ifBlank { "Wali Santri" },
            petugasPemberi = json.optString("petugasPemberi").ifBlank { rec.updatedBy },
            status = json.optString("status").ifBlank { rec.status.ifBlank { "Menunggu" } }
        )
    }

    fun pembinaanKey(item: Pembinaan, santriNis: String): String =
        sanitizeFirestoreId("pmb_${item.tanggal}_${santriNis.ifBlank { item.santriNama.take(16) }}_${item.jenisPelanggaran.take(24)}")

    fun toRecord(
        item: Pembinaan,
        santriNis: String,
        ownerUid: String,
        recipientUids: List<String>,
        updatedBy: String
    ): CloudOperationalRecord {
        val json = JSONObject().apply {
            put("santriNama", item.santriNama)
            put("nis", santriNis)
            put("jenisPelanggaran", item.jenisPelanggaran)
            put("tingkat", item.tingkat)
            put("tanggal", item.tanggal)
            put("kronologi", item.kronologi)
            put("tindakan", item.tindakan)
            put("petugas", item.petugas)
            put("tindakLanjut", item.tindakLanjut)
            put("statusPenyelesaian", item.statusPenyelesaian)
        }.toString()
        val cleanRecipients = recipientUids.filter { it.isNotBlank() }.distinct().take(40)
        return CloudOperationalRecord(
            docKey = pembinaanKey(item, santriNis),
            collectionType = CloudCollections.PEMBINAAN,
            ownerUid = cleanRecipients.firstOrNull() ?: ownerUid,
            santriNis = santriNis,
            title = "${item.jenisPelanggaran} - ${item.santriNama}".take(150),
            status = item.statusPenyelesaian.ifBlank { "Proses" },
            category = item.tingkat.ifBlank { "Ringan" },
            dateIso = item.tanggal,
            targetAudience = "Wali Santri",
            recipientUids = cleanRecipients,
            payloadJson = json,
            updatedBy = updatedBy
        )
    }

    fun toPembinaan(rec: CloudOperationalRecord, resolvedSantriId: Int): Pembinaan? {
        val json = safeJson(rec.payloadJson)
        val jenis = json.optString("jenisPelanggaran").ifBlank { rec.title.substringBefore(" - ") }.trim()
        val nama = json.optString("santriNama").trim()
        if (jenis.isBlank() || nama.isBlank()) return null
        return Pembinaan(
            santriId = resolvedSantriId,
            santriNama = nama,
            jenisPelanggaran = jenis,
            tingkat = json.optString("tingkat").ifBlank { rec.category.ifBlank { "Ringan" } },
            tanggal = json.optString("tanggal").ifBlank { rec.dateIso },
            kronologi = json.optString("kronologi"),
            tindakan = json.optString("tindakan"),
            petugas = json.optString("petugas").ifBlank { rec.updatedBy },
            tindakLanjut = json.optString("tindakLanjut"),
            statusPenyelesaian = json.optString("statusPenyelesaian").ifBlank { rec.status.ifBlank { "Proses" } }
        )
    }

    fun kirimanKey(k: KirimanUang): String = sanitizeFirestoreId(k.nomorKiriman)

    fun toKirimanSummaryRecord(
        k: KirimanUang,
        ownerUid: String,
        ownerEmail: String,
        updatedBy: String
    ): CloudOperationalRecord {
        val remoteBukti = k.buktiUri.takeIf { it.startsWith("http://") || it.startsWith("https://") }.orEmpty()
        val json = JSONObject().apply {
            put("nomorKiriman", k.nomorKiriman)
            put("santriNama", k.santriNama)
            put("nis", k.nis)
            put("waliNama", k.waliNama)
            put("keperluan", k.keperluan)
            put("jenisKiriman", k.jenisKiriman)
            put("nominal", k.nominal)
            put("nominalBulanan", k.nominalBulanan)
            put("nominalUangMakan", k.nominalUangMakan)
            put("tanggal", k.tanggal)
            put("metode", k.metode)
            put("rekeningTujuan", k.rekeningTujuan)
            put("sudahMasukRekening", k.sudahMasukRekening)
            put("tanggalKonfirmasi", k.tanggalKonfirmasi)
            put("catatan", k.catatan)
            put("buktiUri", remoteBukti)
            put("status", k.status)
            put("verifikasiOleh", k.verifikasiOleh)
            put("catatanAdmin", k.catatanAdmin)
            put("batchGroupId", k.batchGroupId)
            put("batchTotalNominal", k.batchTotalNominal)
            put("linkedBillId", k.linkedBillId)
            put("linkedBillKey", k.linkedBillKey)
            put("linkedBillTitle", k.linkedBillTitle)
        }.toString()
        return CloudOperationalRecord(
            docKey = kirimanKey(k),
            collectionType = CloudCollections.KIRIMAN_UANG,
            ownerUid = ownerUid,
            ownerEmail = ownerEmail,
            santriNis = k.nis,
            title = "${k.keperluan}: ${k.santriNama.ifBlank { k.waliNama }}".take(150),
            status = k.status,
            category = k.keperluan,
            nominal = k.nominal.coerceAtLeast(0L),
            dateIso = k.tanggal,
            targetAudience = "Pengurus",
            payloadJson = json,
            updatedBy = updatedBy
        )
    }

    fun toKiriman(rec: CloudOperationalRecord, resolvedSantriId: Int): KirimanUang? {
        val json = safeJson(rec.payloadJson)
        val nomor = json.optString("nomorKiriman").ifBlank { rec.docKey }.trim()
        val nominal = json.optLong("nominal", rec.nominal)
        if (nomor.isBlank() || nominal <= 0L) return null
        return KirimanUang(
            nomorKiriman = nomor,
            santriId = resolvedSantriId,
            santriNama = json.optString("santriNama").ifBlank { rec.title },
            nis = json.optString("nis").ifBlank { rec.santriNis },
            waliUserId = 0,
            waliNama = json.optString("waliNama").ifBlank { rec.updatedBy },
            keperluan = json.optString("keperluan").ifBlank { "Kirim Uang Anak" },
            jenisKiriman = json.optString("jenisKiriman").ifBlank { rec.category },
            nominal = nominal,
            nominalBulanan = json.optLong("nominalBulanan", 0L),
            nominalUangMakan = json.optLong("nominalUangMakan", 0L),
            tanggal = json.optString("tanggal").ifBlank { rec.dateIso },
            metode = json.optString("metode").ifBlank { "Transfer Bank" },
            rekeningId = 0,
            rekeningTujuan = json.optString("rekeningTujuan"),
            sudahMasukRekening = json.optBoolean("sudahMasukRekening", false),
            tanggalKonfirmasi = json.optString("tanggalKonfirmasi"),
            catatan = json.optString("catatan"),
            buktiUri = json.optString("buktiUri"),
            status = json.optString("status").ifBlank { rec.status.ifBlank { "Menunggu" } },
            verifikasiOleh = json.optString("verifikasiOleh"),
            catatanAdmin = json.optString("catatanAdmin"),
            batchGroupId = json.optString("batchGroupId"),
            batchTotalNominal = json.optLong("batchTotalNominal", 0L),
            linkedBillId = json.optInt("linkedBillId", 0),
            linkedBillKey = json.optString("linkedBillKey"),
            linkedBillTitle = json.optString("linkedBillTitle")
        )
    }

    fun jadwalKey(j: JadwalMengaji): String {
        val base = j.scheduleKey.ifBlank { "jdw_${j.pengajarNama.take(20)}_${j.judulJadwal.take(30)}" }
        return sanitizeFirestoreId(base)
    }

    fun toRecord(j: JadwalMengaji, ownerUid: String, updatedBy: String): CloudOperationalRecord {
        val key = jadwalKey(j)
        val json = JSONObject().apply {
            put("scheduleKey", key)
            put("pengajarId", j.pengajarId)
            put("pengajarNama", j.pengajarNama)
            put("pengajarRole", j.pengajarRole.ifBlank { "USTAZ" })
            put("judulJadwal", j.judulJadwal)
            put("kelompokKajian", j.kelompokKajian)
            put("kitabIdsCsv", j.kitabIdsCsv)
            put("kitabNamesCsv", j.kitabNamesCsv)
            put("waktuSesiJson", j.waktuSesiJson.ifBlank { "[]" })
            put("hariAktifCsv", j.hariAktifCsv)
            put("santriIdsCsv", j.santriIdsCsv)
            put("santriNisCsv", j.santriNisCsv)
            put("isActive", j.isActive)
            put("catatan", j.catatan)
            put("updatedAtIso", j.updatedAtIso)
        }.toString()
        return CloudOperationalRecord(
            docKey = key,
            collectionType = CloudCollections.JADWAL_MENGAJI,
            ownerUid = ownerUid,
            title = j.judulJadwal.take(150),
            status = if (j.isActive) "Aktif" else "Nonaktif",
            category = j.pengajarRole.ifBlank { "USTAZ" },
            dateIso = j.updatedAtIso.take(10),
            targetAudience = j.kelompokKajian.ifBlank { "Semua Pengguna" },
            payloadJson = json,
            updatedBy = updatedBy
        )
    }

    fun toJadwalMengaji(rec: CloudOperationalRecord): JadwalMengaji? {
        val json = safeJson(rec.payloadJson)
        val judul = json.optString("judulJadwal").ifBlank { rec.title }.trim()
        val pengajarNama = json.optString("pengajarNama").ifBlank { rec.updatedBy }.trim()
        if (judul.isBlank() || pengajarNama.isBlank()) return null
        return JadwalMengaji(
            scheduleKey = json.optString("scheduleKey").ifBlank { rec.docKey },
            pengajarId = json.optString("pengajarId"),
            pengajarNama = pengajarNama,
            pengajarRole = json.optString("pengajarRole").ifBlank { rec.category.ifBlank { "USTAZ" } },
            judulJadwal = judul,
            kelompokKajian = json.optString("kelompokKajian"),
            kitabIdsCsv = json.optString("kitabIdsCsv"),
            kitabNamesCsv = json.optString("kitabNamesCsv"),
            waktuSesiJson = json.optString("waktuSesiJson").ifBlank { "[]" },
            hariAktifCsv = json.optString("hariAktifCsv"),
            santriIdsCsv = json.optString("santriIdsCsv"),
            santriNisCsv = json.optString("santriNisCsv"),
            isActive = json.optBoolean("isActive", rec.status != "Nonaktif"),
            catatan = json.optString("catatan"),
            updatedAtIso = json.optString("updatedAtIso").ifBlank { rec.dateIso }
        )
    }

    fun santriKitabMapKey(m: SantriKitabMap): String =
        sanitizeFirestoreId("skm_${m.santriNis}_${m.kitabNama.take(24)}_${m.pengajarNama.take(20)}")

    fun toRecord(m: SantriKitabMap, ownerUid: String, updatedBy: String): CloudOperationalRecord {
        val key = santriKitabMapKey(m)
        val json = JSONObject().apply {
            put("santriNama", m.santriNama)
            put("santriNis", m.santriNis)
            put("kitabId", m.kitabId)
            put("kitabNama", m.kitabNama)
            put("fanIlmu", m.fanIlmu)
            put("pengajarId", m.pengajarId)
            put("pengajarNama", m.pengajarNama)
            put("pengajarRole", m.pengajarRole.ifBlank { "USTAZ" })
            put("jadwalId", m.jadwalId)
            put("isOverride", m.isOverride)
            put("updatedAtIso", m.updatedAtIso)
        }.toString()
        return CloudOperationalRecord(
            docKey = key,
            collectionType = CloudCollections.SANTRI_KITAB_MAP,
            ownerUid = ownerUid,
            santriNis = m.santriNis,
            title = "${m.santriNama} • ${m.kitabNama}".take(150),
            status = if (m.isOverride) "Override" else "Jadwal",
            category = m.fanIlmu.ifBlank { "Kitab" },
            dateIso = m.updatedAtIso.take(10),
            targetAudience = m.pengajarNama.take(80),
            payloadJson = json,
            updatedBy = updatedBy
        )
    }

    fun toSantriKitabMap(
        rec: CloudOperationalRecord,
        resolvedSantriId: Int,
        resolvedKitabId: Int
    ): SantriKitabMap? {
        val json = safeJson(rec.payloadJson)
        val nis = json.optString("santriNis").ifBlank { rec.santriNis }.trim()
        val kitabNama = json.optString("kitabNama").trim()
        val pengajarNama = json.optString("pengajarNama").trim()
        if (nis.isBlank() || kitabNama.isBlank() || pengajarNama.isBlank()) return null
        return SantriKitabMap(
            santriId = resolvedSantriId,
            santriNama = json.optString("santriNama"),
            santriNis = nis,
            kitabId = resolvedKitabId,
            kitabNama = kitabNama,
            fanIlmu = json.optString("fanIlmu"),
            pengajarId = json.optString("pengajarId"),
            pengajarNama = pengajarNama,
            pengajarRole = json.optString("pengajarRole").ifBlank { "USTAZ" },
            jadwalId = json.optInt("jadwalId", 0),
            isOverride = json.optBoolean("isOverride", true),
            updatedAtIso = json.optString("updatedAtIso").ifBlank { rec.dateIso }
        )
    }

    private fun safeJson(raw: String): JSONObject {
        return runCatching { JSONObject(raw.ifBlank { "{}" }) }.getOrElse { JSONObject() }
    }
}
