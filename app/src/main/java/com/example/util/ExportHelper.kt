package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.raport.RaportSemesterSummary
import com.example.ui.viewmodel.ReceiptPreviewData
import com.example.ui.viewmodel.ReceiptTableRow
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

object ExportHelper {

    fun shareTextWhatsAppOrChooser(context: Context, text: String, subject: String = "MY RIMUT - Riyadlul Muttaqien") {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(sendIntent, "Bagikan melalui")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(chooser)
        } catch (_: Exception) {
            Toast.makeText(context, "Tidak ada aplikasi berbagi yang tersedia", Toast.LENGTH_SHORT).show()
        }
    }

    fun writeCsv(context: Context, uri: Uri, headers: List<String>, rows: List<List<String>>): Boolean {
        return try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                val sb = StringBuilder()
                sb.append(headers.joinToString(",") { escapeCsv(it) }).append("\n")
                rows.forEach { row ->
                    sb.append(row.joinToString(",") { escapeCsv(it) }).append("\n")
                }
                out.write(sb.toString().toByteArray(Charsets.UTF_8))
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun escapeCsv(value: String): String {
        val clean = value.replace("\"", "\"\"")
        return if (clean.contains(",") || clean.contains("\n") || clean.contains("\"")) "\"$clean\"" else clean
    }

    /**
     * Generates an official A4 PDF report with Pondok Pesantren Riyadlul Muttaqien header
     * and Bendahara / Pimpinan signature blocks.
     */
    fun writeReportPdf(
        context: Context,
        uri: Uri,
        reportTitle: String,
        periodLabel: String,
        officerName: String,
        rows: List<Pair<String, String>>,
        pimpinanName: String = ""
    ): Boolean {
        return try {
            val document = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = document.startPage(pageInfo)
            val canvas: Canvas = page.canvas

            val headerBg = Paint().apply { color = Color.parseColor("#0B4F3A") }
            val goldLine = Paint().apply { color = Color.parseColor("#D4AF37"); strokeWidth = 3f }
            val whiteTitle = Paint().apply { color = Color.WHITE; textSize = 18f; isFakeBoldText = true; isAntiAlias = true }
            val whiteSub = Paint().apply { color = Color.parseColor("#E6F4EE"); textSize = 11f; isAntiAlias = true }
            val darkTitle = Paint().apply { color = Color.parseColor("#16211C"); textSize = 15f; isFakeBoldText = true; isAntiAlias = true }
            val mutedPaint = Paint().apply { color = Color.parseColor("#53635B"); textSize = 10f; isAntiAlias = true }
            val bodyPaint = Paint().apply { color = Color.parseColor("#16211C"); textSize = 10.5f; isAntiAlias = true }
            val boldBody = Paint().apply { color = Color.parseColor("#16211C"); textSize = 10.5f; isFakeBoldText = true; isAntiAlias = true }
            val linePaint = Paint().apply { color = Color.parseColor("#DDD8CB"); strokeWidth = 1f }

            // Header Kop Lembaga
            canvas.drawRect(0f, 0f, 595f, 92f, headerBg)
            canvas.drawLine(0f, 92f, 595f, 92f, goldLine)
            canvas.drawText("PONDOK PESANTREN RIYADLUL MUTTAQIEN", 36f, 40f, whiteTitle)
            canvas.drawText("MY RIMUT — Manajemen Informasi Riyadlul Muttaqien (id.riyadlulmuttaqien.myrimut)", 36f, 60f, whiteSub)
            canvas.drawText("Dokumen Resmi • Format Laporan Indonesia", 36f, 77f, whiteSub)

            var y = 126f
            canvas.drawText(reportTitle, 36f, y, darkTitle)
            y += 18f
            canvas.drawText("Periode: $periodLabel   |   Dicetak: ${Formatters.nowTimestampLabel()}   |   Petugas: $officerName", 36f, y, mutedPaint)
            y += 14f
            canvas.drawLine(36f, y, 559f, y, linePaint)
            y += 22f

            rows.take(26).forEach { (label, value) ->
                canvas.drawText(label.take(46), 36f, y, boldBody)
                canvas.drawText(value.take(54), 260f, y, bodyPaint)
                y += 18f
                canvas.drawLine(36f, y - 6f, 559f, y - 6f, linePaint)
            }

            // Signature area
            val sigY = (y + 52f).coerceAtLeast(660f)
            val signerDisplay = pimpinanName.trim().ifBlank { "................................" }
            canvas.drawText("Bendahara / Petugas,", 60f, sigY, mutedPaint)
            canvas.drawText("Mengetahui, Pimpinan Pesantren,", 360f, sigY, mutedPaint)
            canvas.drawText("( $officerName )", 60f, sigY + 62f, boldBody)
            canvas.drawText("( $signerDisplay )", 360f, sigY + 62f, boldBody)

            document.finishPage(page)
            context.contentResolver.openOutputStream(uri)?.use { out: OutputStream ->
                document.writeTo(out)
            }
            document.close()
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Generates an official multi-section A4 Student Report Card PDF (Rapor Perkembangan Santri)
     * ready for Wali Santri to save or share.
     */
    fun writeStudentReportCardPdf(
        context: Context,
        uri: Uri,
        studentName: String,
        nis: String,
        kelas: String,
        kelompokKajian: String,
        ustazName: String,
        waliName: String,
        periodeLabel: String,
        absensiSummary: String,
        penilaianRows: List<Triple<String, String, String>>,
        hafalanRows: List<Pair<String, String>>,
        pembinaanNotes: List<String>,
        keuanganRows: List<Pair<String, String>>,
        ttl: String = "",
        pimpinanName: String = ""
    ): Boolean {
        return try {
            val document = PdfDocument()
            val headerBg = Paint().apply { color = Color.parseColor("#0B4F3A") }
            val goldLine = Paint().apply { color = Color.parseColor("#D4AF37"); strokeWidth = 3f }
            val sectionBg = Paint().apply { color = Color.parseColor("#E6F4EE") }
            val whiteTitle = Paint().apply { color = Color.WHITE; textSize = 16f; isFakeBoldText = true; isAntiAlias = true }
            val whiteSub = Paint().apply { color = Color.parseColor("#E6F4EE"); textSize = 10f; isAntiAlias = true }
            val sectionTitle = Paint().apply { color = Color.parseColor("#0B4F3A"); textSize = 11.5f; isFakeBoldText = true; isAntiAlias = true }
            val bodyPaint = Paint().apply { color = Color.parseColor("#16211C"); textSize = 9.8f; isAntiAlias = true }
            val boldBody = Paint().apply { color = Color.parseColor("#16211C"); textSize = 9.8f; isFakeBoldText = true; isAntiAlias = true }
            val mutedPaint = Paint().apply { color = Color.parseColor("#53635B"); textSize = 9f; isAntiAlias = true }
            val linePaint = Paint().apply { color = Color.parseColor("#DDD8CB"); strokeWidth = 0.8f }

            var pageNum = 1
            var page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
            var canvas = page.canvas
            var y = 0f

            fun drawHeader() {
                canvas.drawRect(0f, 0f, 595f, 84f, headerBg)
                canvas.drawLine(0f, 84f, 595f, 84f, goldLine)
                canvas.drawText("PONDOK PESANTREN RIYADLUL MUTTAQIEN", 36f, 34f, whiteTitle)
                canvas.drawText("RAPOR PERKEMBANGAN SANTRI • MY RIMUT", 36f, 52f, whiteSub)
                canvas.drawText("Periode: $periodeLabel   |   Dicetak: ${Formatters.nowTimestampLabel()}", 36f, 69f, whiteSub)
                y = 106f
            }

            fun ensureSpace(needed: Float) {
                if (y + needed > 790f) {
                    document.finishPage(page)
                    pageNum++
                    page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
                    canvas = page.canvas
                    drawHeader()
                }
            }

            fun drawSection(title: String) {
                ensureSpace(32f)
                canvas.drawRect(36f, y, 559f, y + 20f, sectionBg)
                canvas.drawText(title, 44f, y + 14f, sectionTitle)
                y += 30f
            }

            drawHeader()

            drawSection("A. IDENTITAS SANTRI")
            val idRows = buildList {
                add("Nama Lengkap" to studentName)
                add("NIS / Kelas" to "$nis  •  Kelas $kelas")
                if (ttl.isNotBlank()) add("Tempat, Tgl Lahir" to ttl)
                add("Kelompok Kajian" to kelompokKajian.ifBlank { "-" })
                add("Ustaz Pembimbing" to ustazName.ifBlank { "-" })
                add("Wali Santri" to waliName.ifBlank { "-" })
                add("Rekap Kehadiran" to absensiSummary)
            }
            idRows.forEach { (k, v) ->
                ensureSpace(16f)
                canvas.drawText(k, 40f, y, boldBody)
                canvas.drawText(": ${v.take(64)}", 170f, y, bodyPaint)
                y += 15f
            }
            y += 6f

            drawSection("B. PENILAIAN USTAZ & PERKEMBANGAN")
            if (penilaianRows.isEmpty()) {
                canvas.drawText("Belum ada catatan penilaian pada periode ini.", 40f, y, mutedPaint)
                y += 18f
            } else {
                penilaianRows.forEach { (judul, skor, catatan) ->
                    ensureSpace(22f)
                    canvas.drawText(judul.take(36), 40f, y, boldBody)
                    canvas.drawText(skor.take(28), 255f, y, sectionTitle)
                    canvas.drawText(catatan.take(38), 390f, y, mutedPaint)
                    y += 16f
                    canvas.drawLine(36f, y - 5f, 559f, y - 5f, linePaint)
                }
            }
            y += 6f

            drawSection("C. SETORAN & HAFALAN KITAB KUNING")
            if (hafalanRows.isEmpty()) {
                canvas.drawText("Belum ada setoran kitab yang tercatat.", 40f, y, mutedPaint)
                y += 18f
            } else {
                hafalanRows.take(20).forEach { (kitab, detail) ->
                    ensureSpace(16f)
                    canvas.drawText(kitab.take(40), 40f, y, boldBody)
                    canvas.drawText(detail.take(54), 255f, y, bodyPaint)
                    y += 15f
                    canvas.drawLine(36f, y - 5f, 559f, y - 5f, linePaint)
                }
            }
            y += 6f

            if (pembinaanNotes.isNotEmpty()) {
                drawSection("D. CATATAN PEMBINAAN & AKHLAK")
                pembinaanNotes.take(10).forEach { note ->
                    ensureSpace(16f)
                    canvas.drawText("• ${note.take(86)}", 42f, y, bodyPaint)
                    y += 15f
                }
                y += 6f
            }

            drawSection(if (pembinaanNotes.isNotEmpty()) "E. RINGKASAN KEUANGAN SANTRI" else "D. RINGKASAN KEUANGAN SANTRI")
            keuanganRows.forEach { (label, value) ->
                ensureSpace(16f)
                canvas.drawText(label.take(46), 40f, y, boldBody)
                canvas.drawText(value.take(44), 310f, y, bodyPaint)
                y += 15f
                canvas.drawLine(36f, y - 5f, 559f, y - 5f, linePaint)
            }

            ensureSpace(95f)
            val sigY = (y + 28f).coerceAtLeast(685f).coerceAtMost(730f)
            val signerDisplay = pimpinanName.trim().ifBlank { "................................" }
            canvas.drawText("Ustaz Pembimbing,", 60f, sigY, mutedPaint)
            canvas.drawText("Mengetahui, Pimpinan Pesantren,", 360f, sigY, mutedPaint)
            canvas.drawText("( ${ustazName.ifBlank { "........................." }} )", 60f, sigY + 52f, boldBody)
            canvas.drawText("( $signerDisplay )", 360f, sigY + 52f, boldBody)

            document.finishPage(page)
            context.contentResolver.openOutputStream(uri)?.use { out: OutputStream ->
                document.writeTo(out)
            }
            document.close()
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Generates a paginated A4 PDF directory report for the 6-group Exploration Data screen.
     */
    fun writeDirectoryPdf(
        context: Context,
        uri: Uri,
        reportTitle: String,
        subtitle: String,
        officerName: String,
        rows: List<Pair<String, String>>
    ): Boolean {
        return try {
            val document = PdfDocument()
            val headerBg = Paint().apply { color = Color.parseColor("#0B4F3A") }
            val goldLine = Paint().apply { color = Color.parseColor("#D4AF37"); strokeWidth = 3f }
            val whiteTitle = Paint().apply { color = Color.WHITE; textSize = 15f; isFakeBoldText = true; isAntiAlias = true }
            val whiteSub = Paint().apply { color = Color.parseColor("#E6F4EE"); textSize = 9.5f; isAntiAlias = true }
            val boldBody = Paint().apply { color = Color.parseColor("#16211C"); textSize = 9.5f; isFakeBoldText = true; isAntiAlias = true }
            val bodyPaint = Paint().apply { color = Color.parseColor("#16211C"); textSize = 9.2f; isAntiAlias = true }
            val mutedPaint = Paint().apply { color = Color.parseColor("#53635B"); textSize = 8.8f; isAntiAlias = true }
            val linePaint = Paint().apply { color = Color.parseColor("#DDD8CB"); strokeWidth = 0.8f }

            val chunked = if (rows.isEmpty()) listOf(emptyList()) else rows.chunked(32)
            chunked.forEachIndexed { idx, chunk ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, idx + 1).create())
                val canvas = page.canvas
                canvas.drawRect(0f, 0f, 595f, 76f, headerBg)
                canvas.drawLine(0f, 76f, 595f, 76f, goldLine)
                canvas.drawText(reportTitle, 34f, 32f, whiteTitle)
                canvas.drawText("$subtitle • Hal. ${idx + 1}/${chunked.size}", 34f, 50f, whiteSub)
                canvas.drawText("Dicetak oleh: $officerName • ${Formatters.nowTimestampLabel()}", 34f, 65f, whiteSub)

                var y = 104f
                if (chunk.isEmpty()) {
                    canvas.drawText("Belum ada data pada kelompok ini.", 34f, y, mutedPaint)
                } else {
                    chunk.forEach { (primary, secondary) ->
                        canvas.drawText(primary.take(40), 34f, y, boldBody)
                        canvas.drawText(secondary.take(62), 235f, y, bodyPaint)
                        y += 20f
                        canvas.drawLine(34f, y - 6f, 561f, y - 6f, linePaint)
                    }
                }
                document.finishPage(page)
            }
            context.contentResolver.openOutputStream(uri)?.use { out: OutputStream ->
                document.writeTo(out)
            }
            document.close()
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Writes an official A4 Raport Semester PDF complete with student TTL, bordered 12 Fan Ilmu
     * grades table, character scores, attendance summary, pembinaan notes, and signatures.
     */
    fun writeRaportSemesterPdf(
        context: Context,
        uri: Uri,
        summary: RaportSemesterSummary,
        absensiSummary: String,
        pembinaanNotes: List<String> = emptyList(),
        onlyStudied: Boolean = false,
        pimpinanName: String = ""
    ): Boolean {
        return try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                renderRaportSemesterPdf(out, summary, absensiSummary, pembinaanNotes, onlyStudied, pimpinanName)
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Renders the Raport Semester PDF to cache/reports and opens the Android share sheet
     * (WhatsApp, Email, Drive, etc.) using FileProvider.
     */
    fun shareRaportSemesterPdf(
        context: Context,
        summary: RaportSemesterSummary,
        absensiSummary: String,
        pembinaanNotes: List<String> = emptyList(),
        onlyStudied: Boolean = false,
        pimpinanName: String = ""
    ): Boolean {
        return try {
            val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
            val safeName = summary.santri.namaLengkap
                .replace(Regex("[^A-Za-z0-9]+"), "_")
                .trim('_')
                .ifBlank { "Santri" }
            val safeTa = summary.tahunAjaran.replace("/", "-")
            val pdfFile = File(reportsDir, "Raport_${safeName}_${summary.semester}_${safeTa}.pdf")
            FileOutputStream(pdfFile).use { out ->
                val ok = renderRaportSemesterPdf(out, summary, absensiSummary, pembinaanNotes, onlyStudied, pimpinanName)
                if (!ok) return false
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                pdfFile
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Raport Semester ${summary.semester} - ${summary.santri.namaLengkap}")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Berikut terlampir PDF Raport Semester ${summary.semester} (${summary.tahunAjaran}) atas nama ${summary.santri.namaLengkap} (${summary.santri.nis}) dari Pondok Pesantren Riyadlul Muttaqien."
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Kirim PDF Raport Semester").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            Toast.makeText(context, "Gagal membagikan PDF raport.", Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun wrapTextLines(text: String, paint: Paint, maxWidth: Float, maxLines: Int = 4): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return listOf("-")
        val words = clean.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines.add(current)
                current = word
                if (lines.size >= maxLines - 1) break
            }
        }
        if (current.isNotEmpty() && lines.size < maxLines) lines.add(current)
        return lines.ifEmpty { listOf("-") }
    }

    private fun renderRaportSemesterPdf(
        outputStream: OutputStream,
        summary: RaportSemesterSummary,
        absensiSummary: String,
        pembinaanNotes: List<String>,
        onlyStudied: Boolean,
        pimpinanName: String = ""
    ): Boolean {
        return try {
            val document = PdfDocument()
            val pageW = 595f
            val left = 32f
            val right = 563f
            val tableW = right - left

            val headerBg = Paint().apply { color = Color.parseColor("#0B4F3A") }
            val goldLine = Paint().apply { color = Color.parseColor("#D4AF37"); strokeWidth = 3f }
            val sectionBg = Paint().apply { color = Color.parseColor("#E6F4EE") }
            val tableHeaderBg = Paint().apply { color = Color.parseColor("#0E6248") }
            val zebraBg = Paint().apply { color = Color.parseColor("#F4F8F5") }
            val summaryBg = Paint().apply { color = Color.parseColor("#FFF8E1") }
            val borderPaint = Paint().apply {
                color = Color.parseColor("#C7D1CB")
                style = Paint.Style.STROKE
                strokeWidth = 0.7f
            }
            val whiteTitle = Paint().apply { color = Color.WHITE; textSize = 15f; isFakeBoldText = true; isAntiAlias = true }
            val whiteSub = Paint().apply { color = Color.parseColor("#E6F4EE"); textSize = 9.2f; isAntiAlias = true }
            val whiteHeader = Paint().apply { color = Color.WHITE; textSize = 8.6f; isFakeBoldText = true; isAntiAlias = true }
            val sectionTitle = Paint().apply { color = Color.parseColor("#0B4F3A"); textSize = 10.5f; isFakeBoldText = true; isAntiAlias = true }
            val bodyPaint = Paint().apply { color = Color.parseColor("#16211C"); textSize = 8.6f; isAntiAlias = true }
            val boldBody = Paint().apply { color = Color.parseColor("#16211C"); textSize = 8.6f; isFakeBoldText = true; isAntiAlias = true }
            val mutedPaint = Paint().apply { color = Color.parseColor("#53635B"); textSize = 8.2f; isAntiAlias = true }

            var pageNum = 1
            var page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
            var canvas = page.canvas
            var y = 0f

            fun drawKop() {
                canvas.drawRect(0f, 0f, pageW, 84f, headerBg)
                canvas.drawLine(0f, 84f, pageW, 84f, goldLine)
                canvas.drawText("PONDOK PESANTREN RIYADLUL MUTTAQIEN", left, 32f, whiteTitle)
                canvas.drawText("RAPORT SEMESTER SANTRI (12 FAN ILMU) • MY RIMUT", left, 49f, whiteSub)
                canvas.drawText(
                    "Tahun Ajaran ${summary.tahunAjaran}  •  Semester ${summary.semester}  |  Dicetak: ${Formatters.nowTimestampLabel()}",
                    left,
                    66f,
                    whiteSub
                )
                y = 100f
            }

            fun ensureSpace(needed: Float) {
                if (y + needed > 792f) {
                    document.finishPage(page)
                    pageNum++
                    page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
                    canvas = page.canvas
                    drawKop()
                }
            }

            fun drawSection(title: String) {
                ensureSpace(28f)
                canvas.drawRect(left, y, right, y + 18f, sectionBg)
                canvas.drawText(title, left + 8f, y + 12.5f, sectionTitle)
                y += 24f
            }

            drawKop()

            val santri = summary.santri
            val ttlFormatted = buildString {
                if (santri.tempatLahir.isNotBlank()) append(santri.tempatLahir)
                if (santri.tanggalLahir.isNotBlank()) {
                    if (isNotEmpty()) append(", ")
                    append(Formatters.formatDateId(santri.tanggalLahir))
                }
            }.ifBlank { "Belum diisi" }

            drawSection("A. IDENTITAS SANTRI")
            val leftCol = listOf(
                "Nama Lengkap" to santri.namaLengkap,
                "NIS" to santri.nis,
                "Tempat, Tgl Lahir" to ttlFormatted,
                "Jenis Kelamin" to if (santri.jenisKelamin == "L") "Laki-laki (Putra)" else "Perempuan (Putri)"
            )
            val rightCol = listOf(
                "Kelas / Tingkatan" to santri.kelas,
                "Kelompok Kajian" to santri.kelompokKajian.ifBlank { "-" },
                "Ustaz Pembimbing" to santri.ustazPengampuNama.ifBlank { "-" },
                "Semester / TA" to "${summary.semester} • ${summary.tahunAjaran}"
            )
            for (i in leftCol.indices) {
                ensureSpace(15f)
                canvas.drawText(leftCol[i].first, left + 4f, y, boldBody)
                canvas.drawText(": ${leftCol[i].second.take(28)}", left + 92f, y, bodyPaint)
                canvas.drawText(rightCol[i].first, left + 275f, y, boldBody)
                canvas.drawText(": ${rightCol[i].second.take(28)}", left + 365f, y, bodyPaint)
                y += 14f
            }
            y += 6f

            // Section B: Full bordered grades table
            val rows = if (onlyStudied) {
                summary.fanRows.filter { it.assessmentCount > 0 || it.isStudied }
            } else {
                summary.fanRows
            }
            drawSection("B. TABEL NILAI RAPORT SEMESTER (12 FAN ILMU)")

            // Column boundaries summing to 531f (32..563)
            val colX = floatArrayOf(left, left + 28f, left + 168f, left + 322f, left + 366f, left + 448f, right)
            val colHeaders = listOf("No", "Fan Ilmu", "Kitab Rujukan", "Nilai", "Predikat", "Catatan / Keterangan")
            val headerH = 22f
            ensureSpace(headerH + 22f)
            canvas.drawRect(left, y, right, y + headerH, tableHeaderBg)
            for (c in colHeaders.indices) {
                canvas.drawText(colHeaders[c], colX[c] + 5f, y + 14.5f, whiteHeader)
            }
            for (c in colX) {
                canvas.drawLine(c, y, c, y + headerH, borderPaint)
            }
            canvas.drawRect(left, y, right, y + headerH, borderPaint)
            y += headerH

            var sumScores = 0
            var countScores = 0
            if (rows.isEmpty()) {
                val rowH = 22f
                canvas.drawRect(left, y, right, y + rowH, borderPaint)
                canvas.drawText("Belum ada nilai pada semester ini.", left + 8f, y + 14f, mutedPaint)
                y += rowH
            } else {
                rows.forEachIndexed { idx, row ->
                    val kitabText = row.kitabNames.joinToString(", ").ifBlank { "-" }
                    val kitabLines = wrapTextLines(kitabText, bodyPaint, (colX[3] - colX[2]) - 10f, maxLines = 3)
                    val fanLines = wrapTextLines(row.fanIlmu, boldBody, (colX[2] - colX[1]) - 10f, maxLines = 2)
                    val maxLineCount = maxOf(kitabLines.size, fanLines.size, 1)
                    val rowH = 10f + (maxLineCount * 11f)
                    ensureSpace(rowH + 6f)
                    if (idx % 2 == 1) {
                        canvas.drawRect(left, y, right, y + rowH, zebraBg)
                    }
                    val nilaiText = row.averageScore?.toString() ?: "-"
                    if (row.averageScore != null) {
                        sumScores += row.averageScore
                        countScores++
                    }
                    val noteText = when {
                        row.assessmentCount > 0 -> "${row.assessmentCount} penilaian"
                        row.isStudied -> "Sedang dikaji"
                        else -> "Belum dinilai"
                    }
                    canvas.drawText("${idx + 1}", colX[0] + 8f, y + 13.5f, bodyPaint)
                    fanLines.forEachIndexed { li, line ->
                        canvas.drawText(line, colX[1] + 5f, y + 13.5f + (li * 10.5f), boldBody)
                    }
                    // Kitab Rujukan column strictly displays kitab names ONLY (no Ustaz names per user request)
                    kitabLines.forEachIndexed { li, line ->
                        canvas.drawText(line, colX[2] + 5f, y + 13.5f + (li * 10.5f), bodyPaint)
                    }
                    canvas.drawText(nilaiText, colX[3] + 12f, y + 13.5f, boldBody)
                    canvas.drawText(row.predikat.take(16), colX[4] + 5f, y + 13.5f, bodyPaint)
                    canvas.drawText(noteText.take(18), colX[5] + 5f, y + 13.5f, mutedPaint)
                    for (c in colX) {
                        canvas.drawLine(c, y, c, y + rowH, borderPaint)
                    }
                    canvas.drawRect(left, y, right, y + rowH, borderPaint)
                    y += rowH
                }
            }

            // Summary footer row
            val sumRowH = 23f
            ensureSpace(sumRowH + 8f)
            canvas.drawRect(left, y, right, y + sumRowH, summaryBg)
            canvas.drawRect(left, y, right, y + sumRowH, borderPaint)
            val avgDisplay = summary.semesterAverage?.toString() ?: (if (countScores > 0) (sumScores / countScores).toString() else "-")
            canvas.drawText("JUMLAH / RATA-RATA AKHIR", colX[1] + 5f, y + 14.5f, boldBody)
            canvas.drawText("Total: ${if (countScores > 0) sumScores else "-"}  (${summary.assessedFanCount}/12 Fan)", colX[2] + 5f, y + 14.5f, bodyPaint)
            canvas.drawText(avgDisplay, colX[3] + 12f, y + 14.5f, sectionTitle)
            canvas.drawText(summary.semesterPredikat.take(16), colX[4] + 5f, y + 14.5f, boldBody)
            canvas.drawText("${summary.totalAssessments} data nilai", colX[5] + 5f, y + 14.5f, mutedPaint)
            for (c in colX) {
                canvas.drawLine(c, y, c, y + sumRowH, borderPaint)
            }
            y += sumRowH + 10f

            // Section C: Character aspects
            if (summary.avgAdab != null) {
                drawSection("C. PEMBINAAN KARAKTER (5 ASPEK)")
                val aspects = listOf(
                    "Adab & Akhlak" to summary.avgAdab,
                    "Ibadah & Disiplin" to summary.avgIbadah,
                    "Keilmuan & Kitab" to summary.avgAkademik,
                    "Hafalan Kitab/Qur'an" to summary.avgHafalan,
                    "Kebersihan & Mandiri" to summary.avgKebersihan
                )
                val boxW = tableW / aspects.size
                ensureSpace(34f)
                aspects.forEachIndexed { idx, (label, score) ->
                    val bx = left + idx * boxW
                    canvas.drawRect(bx, y, bx + boxW, y + 30f, zebraBg)
                    canvas.drawRect(bx, y, bx + boxW, y + 30f, borderPaint)
                    canvas.drawText(label.take(17), bx + 5f, y + 11f, mutedPaint)
                    canvas.drawText(score?.toString() ?: "-", bx + 5f, y + 24f, sectionTitle)
                }
                y += 40f
            }

            // Section D: Attendance & Pembinaan
            drawSection("D. KEHADIRAN & CATATAN PEMBINAAN")
            ensureSpace(20f)
            canvas.drawText("Rekap Absensi: ${absensiSummary.ifBlank { "Belum ada catatan absensi." }}", left + 4f, y, boldBody)
            y += 14f
            if (pembinaanNotes.isEmpty()) {
                canvas.drawText("Catatan Pembinaan: Tidak ada catatan pelanggaran (tertib).", left + 4f, y, bodyPaint)
                y += 14f
            } else {
                pembinaanNotes.take(6).forEach { note ->
                    ensureSpace(14f)
                    canvas.drawText("• ${note.take(96)}", left + 6f, y, bodyPaint)
                    y += 13f
                }
            }
            if (summary.hafalanSummary.isNotEmpty()) {
                y += 4f
                ensureSpace(18f)
                canvas.drawText("Setoran Hafalan Kitab (${summary.hafalanSummary.size} setoran):", left + 4f, y, boldBody)
                y += 13f
                summary.hafalanSummary.take(5).forEach { h ->
                    ensureSpace(13f)
                    canvas.drawText("• ${h.kitabNama} (${h.babBagian}) - Nilai ${h.nilai} [${h.status}]".take(96), left + 6f, y, bodyPaint)
                    y += 12.5f
                }
            }
            if (summary.latestCatatan.isNotBlank() || summary.latestTindakLanjut.isNotBlank()) {
                y += 4f
                ensureSpace(24f)
                if (summary.latestCatatan.isNotBlank()) {
                    canvas.drawText("Catatan Wali Kelas: ${summary.latestCatatan.take(92)}", left + 4f, y, bodyPaint)
                    y += 13f
                }
                if (summary.latestTindakLanjut.isNotBlank()) {
                    canvas.drawText("Tindak Lanjut: ${summary.latestTindakLanjut.take(92)}", left + 4f, y, mutedPaint)
                    y += 13f
                }
            }

            // Signature block
            ensureSpace(88f)
            val sigY = (y + 22f).coerceAtLeast(705f).coerceAtMost(745f)
            val signerDisplay = pimpinanName.trim().ifBlank { "................................" }
            canvas.drawText("Wali Kelas / Ustaz Pembimbing,", left + 16f, sigY, mutedPaint)
            canvas.drawText("Mengetahui, Pimpinan Pesantren,", right - 185f, sigY, mutedPaint)
            canvas.drawText("( ${santri.ustazPengampuNama.ifBlank { ".........................." }} )", left + 16f, sigY + 48f, boldBody)
            canvas.drawText("( $signerDisplay )", right - 185f, sigY + 48f, boldBody)

            document.finishPage(page)
            document.writeTo(outputStream)
            document.close()
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Writes an official A4 PDF Kwitansi / Bukti Transaksi with bordered itemized table,
     * terbilang, status badge, Petugas signature, and registered Pimpinan signature.
     */
    fun writeKuitansiPdf(
        context: Context,
        uri: Uri,
        data: ReceiptPreviewData,
        pimpinanName: String = ""
    ): Boolean {
        return try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                renderKuitansiPdf(out, data, pimpinanName)
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Renders an official PDF Kwitansi to cache/reports and opens the Android share sheet
     * using FileProvider.
     */
    fun shareKuitansiPdf(
        context: Context,
        data: ReceiptPreviewData,
        pimpinanName: String = ""
    ): Boolean {
        return try {
            val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
            val safeNo = data.nomorKuitansi.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').ifBlank { "Kwitansi" }
            val pdfFile = File(reportsDir, "Kwitansi_$safeNo.pdf")
            FileOutputStream(pdfFile).use { out ->
                val ok = renderKuitansiPdf(out, data, pimpinanName)
                if (!ok) return false
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                pdfFile
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "${data.title} - ${data.nomorKuitansi}")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Berikut terlampir PDF ${data.title} (${data.nomorKuitansi}) sebesar ${Formatters.formatRupiah(data.nominal)} dari Pondok Pesantren Riyadlul Muttaqien."
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Bagikan PDF Kwitansi").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            Toast.makeText(context, "Gagal membagikan PDF kwitansi.", Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun renderKuitansiPdf(
        outputStream: OutputStream,
        data: ReceiptPreviewData,
        pimpinanName: String
    ): Boolean {
        return try {
            val document = PdfDocument()
            val pageW = 595f
            val left = 36f
            val right = 559f
            val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
            val canvas = page.canvas

            val headerBg = Paint().apply { color = Color.parseColor("#0B4F3A") }
            val goldLine = Paint().apply { color = Color.parseColor("#D4AF37"); strokeWidth = 3f }
            val sectionBg = Paint().apply { color = Color.parseColor("#E6F4EE") }
            val tableHeaderBg = Paint().apply { color = Color.parseColor("#0E6248") }
            val zebraBg = Paint().apply { color = Color.parseColor("#F4F8F5") }
            val summaryBg = Paint().apply { color = Color.parseColor("#FFF8E1") }
            val statusBg = Paint().apply { color = Color.parseColor("#D7F0E5") }
            val borderPaint = Paint().apply {
                color = Color.parseColor("#C7D1CB")
                style = Paint.Style.STROKE
                strokeWidth = 0.8f
            }
            val outerBorder = Paint().apply {
                color = Color.parseColor("#0B4F3A")
                style = Paint.Style.STROKE
                strokeWidth = 1.2f
            }

            val whiteTitle = Paint().apply { color = Color.WHITE; textSize = 15.5f; isFakeBoldText = true; isAntiAlias = true }
            val whiteSub = Paint().apply { color = Color.parseColor("#E6F4EE"); textSize = 9.5f; isAntiAlias = true }
            val whiteHeader = Paint().apply { color = Color.WHITE; textSize = 9.2f; isFakeBoldText = true; isAntiAlias = true }
            val titleDark = Paint().apply { color = Color.parseColor("#0B4F3A"); textSize = 14f; isFakeBoldText = true; isAntiAlias = true }
            val bodyPaint = Paint().apply { color = Color.parseColor("#16211C"); textSize = 9.4f; isAntiAlias = true }
            val boldBody = Paint().apply { color = Color.parseColor("#16211C"); textSize = 9.4f; isFakeBoldText = true; isAntiAlias = true }
            val mutedPaint = Paint().apply { color = Color.parseColor("#53635B"); textSize = 8.6f; isAntiAlias = true }
            val greenBold = Paint().apply { color = Color.parseColor("#0B4F3A"); textSize = 10f; isFakeBoldText = true; isAntiAlias = true }

            // Header Kop Lembaga
            canvas.drawRect(0f, 0f, pageW, 88f, headerBg)
            canvas.drawLine(0f, 88f, pageW, 88f, goldLine)
            canvas.drawText("PONDOK PESANTREN RIYADLUL MUTTAQIEN", left, 34f, whiteTitle)
            canvas.drawText("BUKTI TRANSAKSI / KWITANSI RESMI • MY RIMUT", left, 52f, whiteSub)
            canvas.drawText("Dicetak: ${Formatters.nowTimestampLabel()}   |   No. Dokumen: ${data.nomorKuitansi}", left, 70f, whiteSub)

            var y = 114f
            canvas.drawText(data.title.uppercase(), left, y, titleDark)
            val statusText = data.statusLabel.ifBlank { "Terverifikasi" }
            val statusW = boldBody.measureText(statusText) + 20f
            canvas.drawRoundRect(right - statusW, y - 14f, right, y + 6f, 6f, 6f, statusBg)
            canvas.drawText(statusText, right - statusW + 10f, y - 1f, greenBold)

            y += 16f
            canvas.drawLine(left, y, right, y, goldLine)
            y += 16f

            // Metadata box
            val metaBoxTop = y
            val metaRows = listOf(
                "Nomor Kwitansi" to data.nomorKuitansi,
                "Tanggal Transaksi" to data.tanggal,
                data.pihakLabel.ifBlank { "Diterima Dari" } to data.namaPihak,
                "Tujuan / Peruntukan" to data.tujuan,
                "Metode Pembayaran" to data.metode,
                "Petugas Pencatat" to data.petugas
            )
            val metaH = metaRows.size * 17f + 16f
            canvas.drawRect(left, metaBoxTop, right, metaBoxTop + metaH, zebraBg)
            canvas.drawRect(left, metaBoxTop, right, metaBoxTop + metaH, borderPaint)
            var my = metaBoxTop + 17f
            metaRows.forEach { (k, v) ->
                canvas.drawText(k, left + 12f, my, boldBody)
                val valLines = wrapTextLines(": $v", bodyPaint, (right - left) - 165f, maxLines = 1)
                canvas.drawText(valLines.first(), left + 150f, my, bodyPaint)
                my += 17f
            }
            y = metaBoxTop + metaH + 18f

            // Section Title for Table
            canvas.drawRect(left, y, right, y + 20f, sectionBg)
            canvas.drawText("RINCIAN TRANSAKSI", left + 10f, y + 14f, greenBold)
            y += 26f

            // Bordered Itemized Table
            val colX = floatArrayOf(left, left + 34f, left + 224f, left + 408f, right)
            val headers = listOf("No", "Uraian / Item", "Keterangan", "Jumlah (Rp)")
            val hH = 24f
            canvas.drawRect(left, y, right, y + hH, tableHeaderBg)
            headers.forEachIndexed { i, h ->
                canvas.drawText(h, colX[i] + 7f, y + 15.5f, whiteHeader)
            }
            colX.forEach { cx -> canvas.drawLine(cx, y, cx, y + hH, borderPaint) }
            canvas.drawRect(left, y, right, y + hH, borderPaint)
            y += hH

            val items = data.tableRows.ifEmpty {
                listOf(ReceiptTableRow(item = data.title, keterangan = data.tujuan, jumlah = data.nominal))
            }
            items.forEachIndexed { idx, row ->
                val itemLines = wrapTextLines(row.item, boldBody, (colX[2] - colX[1]) - 14f, maxLines = 3)
                val ketLines = wrapTextLines(row.keterangan.ifBlank { "-" }, bodyPaint, (colX[3] - colX[2]) - 14f, maxLines = 3)
                val lineCount = maxOf(itemLines.size, ketLines.size, 1)
                val rowH = 12f + (lineCount * 12.5f)
                if (idx % 2 == 1) canvas.drawRect(left, y, right, y + rowH, zebraBg)
                canvas.drawText("${idx + 1}", colX[0] + 10f, y + 15f, bodyPaint)
                itemLines.forEachIndexed { li, l -> canvas.drawText(l, colX[1] + 7f, y + 15f + (li * 12f), boldBody) }
                ketLines.forEachIndexed { li, l -> canvas.drawText(l, colX[2] + 7f, y + 15f + (li * 12f), bodyPaint) }
                val amountText = row.jumlah?.let { Formatters.formatRupiah(it) } ?: "-"
                val amountW = boldBody.measureText(amountText)
                canvas.drawText(amountText, colX[4] - amountW - 8f, y + 15f, boldBody)
                colX.forEach { cx -> canvas.drawLine(cx, y, cx, y + rowH, borderPaint) }
                canvas.drawRect(left, y, right, y + rowH, borderPaint)
                y += rowH
            }

            // Total Row
            val totH = 26f
            canvas.drawRect(left, y, right, y + totH, summaryBg)
            canvas.drawRect(left, y, right, y + totH, borderPaint)
            canvas.drawText("TOTAL NOMINAL", colX[1] + 7f, y + 16.5f, greenBold)
            val totalFormatted = Formatters.formatRupiah(data.nominal)
            val totalW = greenBold.measureText(totalFormatted)
            canvas.drawText(totalFormatted, colX[4] - totalW - 8f, y + 16.5f, greenBold)
            colX.forEach { cx -> canvas.drawLine(cx, y, cx, y + totH, borderPaint) }
            y += totH + 14f

            // Terbilang Box
            val terbilang = "Terbilang: ${Formatters.terbilang(data.nominal)}"
            val terbLines = wrapTextLines(terbilang, boldBody, (right - left) - 24f, maxLines = 2)
            val terbH = 14f + (terbLines.size * 13f)
            canvas.drawRect(left, y, right, y + terbH, zebraBg)
            canvas.drawRect(left, y, right, y + terbH, borderPaint)
            terbLines.forEachIndexed { li, l ->
                canvas.drawText(l, left + 12f, y + 16f + (li * 12.5f), boldBody)
            }
            y += terbH + 12f

            if (data.note.isNotBlank()) {
                val noteLines = wrapTextLines("Catatan: ${data.note}", mutedPaint, (right - left) - 12f, maxLines = 3)
                noteLines.forEach { l ->
                    canvas.drawText(l, left + 4f, y, mutedPaint)
                    y += 12.5f
                }
                y += 6f
            }

            // Outer frame accent at bottom of content
            val sigY = (y + 38f).coerceAtLeast(560f).coerceAtMost(700f)
            val signer = pimpinanName.ifBlank { data.pimpinanSignerName }.trim()
                .ifBlank { "................................" }

            canvas.drawText("Petugas / Bendahara,", left + 20f, sigY, mutedPaint)
            canvas.drawText("Mengetahui, Pimpinan Pesantren,", right - 195f, sigY, mutedPaint)
            canvas.drawLine(left + 20f, sigY + 54f, left + 185f, sigY + 54f, borderPaint)
            canvas.drawLine(right - 195f, sigY + 54f, right - 15f, sigY + 54f, borderPaint)
            canvas.drawText("( ${data.petugas.ifBlank { "..................." }} )", left + 20f, sigY + 69f, boldBody)
            canvas.drawText("( $signer )", right - 195f, sigY + 69f, boldBody)

            // Thin footer stamp
            canvas.drawRect(left - 8f, 98f, right + 8f, (sigY + 92f).coerceAtMost(810f), outerBorder)
            canvas.drawText(
                "Dokumen sah diterbitkan oleh sistem MY RIMUT • Pondok Pesantren Riyadlul Muttaqien",
                left,
                824f,
                mutedPaint
            )

            document.finishPage(page)
            document.writeTo(outputStream)
            document.close()
            true
        } catch (_: Exception) {
            false
        }
    }
}
