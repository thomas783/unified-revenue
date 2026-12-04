package com.assignment.revenue.revenue.api.dto

import com.assignment.revenue.revenue.application.ingest.dto.IngestResult

/** 적재 API 응답의 레코드별 결과. index는 요청 배열에서의 순번이다. */
data class RecordResultResponse(
    val index: Int,
    val source: String?,
    val sourceTxnId: String?,
    val result: IngestResult,
    val reason: String?,
)
