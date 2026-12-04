package com.assignment.revenue.revenue.api

import com.assignment.revenue.revenue.application.ingest.IngestResult
import com.assignment.revenue.revenue.application.ingest.RecordOutcome

/** 적재 API 응답. 결과별 건수와 레코드별 결과를 담는다. */
data class IngestResponse(
    val summary: Map<String, Int>,
    val results: List<RecordResultResponse>,
) {
    companion object {
        fun of(outcomes: List<RecordOutcome>): IngestResponse {
            val counts = outcomes.groupingBy { it.result }.eachCount()
            return IngestResponse(
                summary = IngestResult.entries.associate { it.name.lowercase() to (counts[it] ?: 0) },
                results = outcomes.map {
                    RecordResultResponse(it.index, it.source, it.sourceTxnId, it.result, it.reason)
                },
            )
        }
    }
}
