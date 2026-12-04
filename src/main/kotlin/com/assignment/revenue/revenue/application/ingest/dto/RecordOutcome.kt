package com.assignment.revenue.revenue.application.ingest.dto

import com.assignment.revenue.revenue.domain.RevenueType

/** 레코드 하나의 처리 결과. 응답과 지표를 만들 때 쓴다. */
data class RecordOutcome(
    val index: Int,
    val source: String?,
    val sourceTxnId: String?,
    val revenueType: RevenueType?,
    val result: IngestResult,
    val reason: String? = null,
)
