package com.assignment.revenue.revenue.application.ingest.dto

import com.assignment.revenue.revenue.domain.RecordStatus
import com.assignment.revenue.revenue.domain.RevenueType
import java.time.LocalDate
import java.time.OffsetDateTime

/** 공통 필드 8개를 해석한 결과. Invalid면 그 레코드만 INVALID가 된다. */
sealed interface CommonFieldsResult {
    data class Valid(
        val businessId: Long,
        val revenueType: RevenueType,
        val source: String,
        val sourceTxnId: String,
        val status: RecordStatus,
        val amount: Long,
        val transactedAt: OffsetDateTime,
        val businessDate: LocalDate,
    ) : CommonFieldsResult

    data class Invalid(val reason: String) : CommonFieldsResult
}
