package com.assignment.revenue.revenue.api

import com.assignment.revenue.revenue.api.dto.IngestResponse
import com.assignment.revenue.revenue.application.ingest.RevenueIngestService
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.JsonNode

/**
 * 표준 포맷 매출 레코드(승인·취소)의 배열을 받아 적재한다.
 * 레코드마다 결과를 돌려주며, 잘못된 레코드는 그 건만 INVALID다(docs/DESIGN_DECISIONS.md D-05 R2).
 */
@RestController
@RequestMapping("/api/v1/revenues")
class RevenueIngestController(
    private val revenueIngestService: RevenueIngestService,
) {
    @PostMapping
    fun ingest(@RequestBody body: JsonNode): IngestResponse = IngestResponse.of(revenueIngestService.ingest(body))
}
