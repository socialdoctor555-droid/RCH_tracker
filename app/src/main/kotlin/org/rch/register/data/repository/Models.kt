package org.rch.register.data.repository

import org.rch.register.data.db.*
import org.rch.register.domain.*
import java.time.LocalDate

data class PwSummary(
    val woman: PregnantWomanEntity, val weeks: Int, val edd: LocalDate,
    val ancDue: Boolean, val ancMissed: Boolean, val deliveryDue: Boolean,
    val highRisk: Boolean, val pncDue: Boolean, val hbncDueBabies: Int,
    val deliveryDate: LocalDate? = null,
    val riskReasons: List<String> = emptyList(),
) {
    val isDelivered: Boolean get() = deliveryDate != null || woman.status == PwStatus.DELIVERED_PNC_HBNC
}

enum class Kpi(val count: (PwSummary) -> Int) {
    ANC_DUE({ if (it.ancDue) 1 else 0 }),
    ANC_MISSED({ if (it.ancMissed) 1 else 0 }),
    DELIVERY_DUE({ if (it.deliveryDue) 1 else 0 }),
    HIGH_RISK({ if (it.highRisk && it.woman.status == PwStatus.ACTIVE_ANC) 1 else 0 }),
    PNC_DUE({ if (it.pncDue) 1 else 0 }),
    HBNC_DUE({ it.hbncDueBabies }),
}

data class BabyRecord(val baby: NewbornEntity, val visits: List<HbncVisitEntity>)
data class DeliveryRecord(val outcome: DeliveryOutcomeEntity, val babies: List<BabyRecord>)
data class PwDetail(
    val woman: PregnantWomanEntity, val visits: List<AncVisitEntity>, val delivery: DeliveryRecord?,
    val pnc: List<PncVisitEntity>, val weeks: Int, val edd: LocalDate, val ancWindows: List<AncWindowState>,
    val risk: RiskResult, val td: TdAdvice, val bmi: Double?, val recommendedGain: WeightGain?,
    val weightGainKg: Double?,
)
