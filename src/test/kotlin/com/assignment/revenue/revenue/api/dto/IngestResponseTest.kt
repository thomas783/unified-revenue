package com.assignment.revenue.revenue.api.dto

import com.assignment.revenue.revenue.application.ingest.dto.IngestResult
import com.assignment.revenue.revenue.application.ingest.dto.RecordOutcome
import com.assignment.revenue.revenue.domain.RevenueType
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe

class IngestResponseTest : DescribeSpec({

    describe("of") {

        it("결과별 건수를 세고, 없는 결과도 0으로 담는다") {
            val response = IngestResponse.of(
                listOf(
                    RecordOutcome(0, "SHINHAN", "1", RevenueType.CARD, IngestResult.CREATED),
                    RecordOutcome(1, "SHINHAN", "2", RevenueType.CARD, IngestResult.CREATED),
                    RecordOutcome(2, null, null, null, IngestResult.INVALID, "status는 APPROVED, CANCELED 가운데 하나여야 합니다."),
                ),
            )

            response.summary shouldBe mapOf("created" to 2, "duplicate" to 0, "conflict" to 0, "invalid" to 1)
        }

        it("레코드별 결과를 받은 순서대로 옮긴다") {
            val response = IngestResponse.of(
                listOf(
                    RecordOutcome(0, "KB", "9", RevenueType.CARD, IngestResult.DUPLICATE, "같은 요청에 같은 레코드가 이미 있습니다."),
                    RecordOutcome(1, "BAEMIN", "1", RevenueType.DELIVERY_APP, IngestResult.CONFLICT, "충돌"),
                ),
            )

            response.results shouldContainExactly listOf(
                RecordResultResponse(0, "KB", "9", IngestResult.DUPLICATE, "같은 요청에 같은 레코드가 이미 있습니다."),
                RecordResultResponse(1, "BAEMIN", "1", IngestResult.CONFLICT, "충돌"),
            )
        }

        it("빈 요청이면 모든 건수가 0이고 결과가 없다") {
            val response = IngestResponse.of(emptyList())

            response.summary.values.toSet() shouldBe setOf(0)
            response.summary.keys shouldBe setOf("created", "duplicate", "conflict", "invalid")
            response.results shouldBe emptyList()
        }
    }
})
