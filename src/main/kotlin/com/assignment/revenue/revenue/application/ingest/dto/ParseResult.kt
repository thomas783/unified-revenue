package com.assignment.revenue.revenue.application.ingest.dto

import com.assignment.revenue.revenue.domain.RevenueRecord

/** 레코드 하나를 검증한 결과. 잘못된 레코드는 그 건만 INVALID로 응답한다(docs/DESIGN_DECISIONS.md D-05). */
sealed interface ParseResult {
    data class Valid(val record: RevenueRecord) : ParseResult

    data class Invalid(
        val index: Int,
        val source: String?,
        val sourceTxnId: String?,
        val reason: String,
    ) : ParseResult
}
