package org.rch.register.data.backup

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.rch.register.data.db.*
import org.rch.register.domain.ClinicalRules
import org.rch.register.domain.PwStatus
import java.io.BufferedOutputStream
import java.io.BufferedWriter
import java.io.OutputStreamWriter

/** Plain, unencrypted register for PHC reporting. Never contains Aadhaar data or photos. */
class CsvExporter(private val context: Context, private val database: AppDatabase, private val rules: ClinicalRules) {
    suspend fun export(target: Uri) = withContext(Dispatchers.IO) {
        val areas = database.areaDao().observeAll().first().associate { it.id to it.name }
        val rawOut = checkNotNull(context.contentResolver.openOutputStream(target, "wt"))
        BufferedWriter(OutputStreamWriter(BufferedOutputStream(rawOut, 16_384), Charsets.UTF_8)).use { writer ->
            writer.write("\uFEFF")
            fun writeRow(cols: List<String>) {
                for (i in cols.indices) {
                    if (i > 0) writer.write(",")
                    writer.write(cell(cols[i]))
                }
                writer.write("\r\n")
            }
            writeRow(HEADER)
            for (status in PwStatus.entries) {
                for ((w, rawVisits) in database.pregnantWomanDao().observeByStatus(status).first()) {
                    val visits = rawVisits.filter { !it.isDeleted }
                    val sorted = if (visits.size <= 1) visits else visits.sortedByDescending { it.visitDate }
                    val bp = sorted.firstOrNull { it.bpSystolic != null && it.bpDiastolic != null }
                    val risk = rules.risk(w.riskProfile(), visits.map { it.reading() })
                    writeRow(
                        listOf(
                            areas[w.areaId].orEmpty(),
                            w.name,
                            w.husbandOrGuardianName,
                            w.dateOfBirth?.toString().orEmpty(),
                            "${w.currentAgeYears()}",
                            w.mobileNumber,
                            w.rchMcpId.orEmpty(),
                            "${w.registrationDate}",
                            "${w.lmpDate}",
                            "${w.edd(rules)}",
                            status.name,
                            "${visits.size}",
                            sorted.firstNotNullOfOrNull { it.hbGramsPerDl }?.toString().orEmpty(),
                            bp?.let { "${it.bpSystolic}/${it.bpDiastolic}" }.orEmpty(),
                            if (risk.isHighRisk) "Yes" else "No",
                        ),
                    )
                }
            }
            writer.flush()
        }
    }

    private fun cell(value: String): String {
        // Stops spreadsheet apps treating typed text as a formula.
        val safe = when (value.firstOrNull()) {
            '=', '+', '-', '@' -> "'$value"
            else -> value
        }
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }

    companion object {
        private val HEADER = listOf(
            "Area", "Name", "Husband/Guardian", "DOB", "Age", "Mobile", "ABHA ID",
            "Registered", "LMP", "EDD", "Status", "ANC visits", "Latest Hb", "Latest BP", "High risk",
        )
    }
}
