package org.rch.register.data.backup

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.first
import org.rch.register.data.db.*
import org.rch.register.domain.ClinicalRules
import org.rch.register.domain.PwStatus

/** Plain, unencrypted register for PHC reporting. Never contains Aadhaar data or photos. */
class CsvExporter(private val context: Context, private val database: AppDatabase, private val rules: ClinicalRules) {
    suspend fun export(target: Uri) {
        val areas = database.areaDao().observeAll().first().associate { it.id to it.name }
        val rows = mutableListOf(listOf("Area", "Name", "Husband/Guardian", "DOB", "Age", "Mobile", "RCH/MCP ID",
            "Registered", "LMP", "EDD", "Status", "ANC visits", "Latest Hb", "Latest BP", "High risk"))
        for (status in PwStatus.entries) {
            for ((w, visits) in database.pregnantWomanDao().observeByStatus(status).first()) {
                val sorted = visits.sortedByDescending { it.visitDate }
                val bp = sorted.firstOrNull { it.bpSystolic != null && it.bpDiastolic != null }
                val risk = rules.risk(w.riskProfile(), visits.map { it.reading() })
                rows.add(listOf(areas[w.areaId].orEmpty(), w.name, w.husbandOrGuardianName, w.dateOfBirth?.toString().orEmpty(), "${w.currentAgeYears()}",
                    w.mobileNumber, w.rchMcpId.orEmpty(), "${w.registrationDate}", "${w.lmpDate}", "${w.edd(rules)}",
                    status.name, "${visits.size}",
                    sorted.firstNotNullOfOrNull { it.hbGramsPerDl }?.toString().orEmpty(),
                    bp?.let { "${it.bpSystolic}/${it.bpDiastolic}" }.orEmpty(),
                    if (risk.isHighRisk) "Yes" else "No"))
            }
        }
        val csv = rows.joinToString("\r\n") { row -> row.joinToString(",", transform = ::cell) }
        checkNotNull(context.contentResolver.openOutputStream(target, "wt")).use {
            it.write(("\uFEFF" + csv).toByteArray())
        }
    }

    private fun cell(value: String): String {
        // Stops spreadsheet apps treating typed text as a formula.
        val safe = if (value.firstOrNull() in listOf('=', '+', '-', '@')) "'$value" else value
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }
}
