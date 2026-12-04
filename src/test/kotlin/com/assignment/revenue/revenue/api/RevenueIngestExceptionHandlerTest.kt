package com.assignment.revenue.revenue.api

import com.assignment.revenue.revenue.application.ingest.IngestRetryExhaustedException
import com.assignment.revenue.revenue.application.ingest.InvalidIngestRequestException
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.springframework.dao.PessimisticLockingFailureException

class RevenueIngestExceptionHandlerTest : DescribeSpec({

    val handler = RevenueIngestExceptionHandler()

    it("요청 형식 오류는 400과 원인 문구로 응답한다") {
        val problem = handler.handleInvalidRequest(InvalidIngestRequestException("요청 본문은 매출 레코드의 JSON 배열이어야 합니다."))

        problem.status shouldBe 400
        problem.detail shouldBe "요청 본문은 매출 레코드의 JSON 배열이어야 합니다."
    }

    it("재시도를 모두 실패하면 503과 다시 보내라는 문구로 응답한다") {
        val problem = handler.handleRetryExhausted(IngestRetryExhaustedException(PessimisticLockingFailureException("deadlock")))

        problem.status shouldBe 503
        problem.detail.shouldNotBeNull() shouldContain "같은 요청을 다시 보내 주세요"
    }
})
