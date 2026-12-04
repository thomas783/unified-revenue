package com.assignment.revenue.revenue.application.ingest

import com.assignment.revenue.revenue.application.ingest.dto.CommonFieldsResult
import com.assignment.revenue.revenue.domain.RecordStatus
import com.assignment.revenue.revenue.domain.RevenueType
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.datatest.withData
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode
import java.math.BigInteger
import java.time.LocalDate
import java.time.OffsetDateTime

/** 필드를 지울 때 쓰는 표시. null은 JSON null로 넣는다. */
private object Missing

private const val BUSINESS_ID = "business_id는 정수여야 합니다."
private const val REVENUE_TYPE = "revenue_type은 CARD, DELIVERY_APP, ONLINE_SHOPPING 가운데 하나여야 합니다."
private const val SOURCE = "source는 비어 있지 않은 문자열이어야 합니다."
private const val SOURCE_TXN_ID = "source_txn_id는 비어 있지 않은 문자열이어야 합니다."
private const val STATUS = "status는 APPROVED, CANCELED 가운데 하나여야 합니다."
private const val AMOUNT = "amount는 정수여야 합니다."
private const val TRANSACTED_AT = "transacted_at은 오프셋이 있는 ISO-8601 시각이어야 합니다."
private const val BUSINESS_DATE = "business_date는 yyyy-MM-dd 형식의 날짜여야 합니다."

private val TOO_LARGE_FOR_LONG = BigInteger("9223372036854775808")

private data class Case(val name: String, val field: String, val value: Any?, val reason: String)

class CommonFieldsParserTest : DescribeSpec({

    val mapper = JsonMapper.builder().build()

    fun record(vararg overrides: Pair<String, Any?>): ObjectNode {
        val node = mapper.readTree(
            """
            {"business_id": 1001, "revenue_type": "CARD", "source": "SHINHAN", "source_txn_id": "50001", "status": "APPROVED",
             "amount": 15000, "transacted_at": "2026-11-27T09:14:05+09:00", "business_date": "2026-11-27"}
            """.trimIndent(),
        ) as ObjectNode
        overrides.forEach { (field, value) ->
            when (value) {
                Missing -> node.remove(field)
                null -> node.putNull(field)
                is String -> node.put(field, value)
                is Int -> node.put(field, value)
                is Double -> node.put(field, value)
                is BigInteger -> node.put(field, value)
                else -> error("지원하지 않는 값: $value")
            }
        }
        return node
    }

    fun reasonOf(node: ObjectNode): String = CommonFieldsParser.parse(node).shouldBeInstanceOf<CommonFieldsResult.Invalid>().reason

    describe("parse") {

        it("공통 필드 8개를 타입에 맞게 읽는다") {
            CommonFieldsParser.parse(record()) shouldBe CommonFieldsResult.Valid(
                businessId = 1001,
                revenueType = RevenueType.CARD,
                source = "SHINHAN",
                sourceTxnId = "50001",
                status = RecordStatus.APPROVED,
                amount = 15000,
                transactedAt = OffsetDateTime.parse("2026-11-27T09:14:05+09:00"),
                businessDate = LocalDate.parse("2026-11-27"),
            )
        }

        context("받는 값의 경계") {
            withData(
                nameFn = { (name, _) -> name },
                "금액 0" to record("amount" to 0),
                "음수 금액" to record("amount" to -15000),
                "연도 0001" to record("business_date" to "0001-01-01", "transacted_at" to "0001-01-01T00:00:00+09:00"),
                "연도 9999" to record("business_date" to "9999-12-31", "transacted_at" to "9999-12-31T23:59:59+09:00"),
                "다른 오프셋의 시각" to record("transacted_at" to "2026-11-27T00:14:05Z"),
            ) { (_, node) ->
                CommonFieldsParser.parse(node).shouldBeInstanceOf<CommonFieldsResult.Valid>()
            }
        }

        context("형식이 틀린 필드는 그 필드의 규칙으로 알린다") {
            withData(
                nameFn = { it.name },
                Case("business_id 없음", "business_id", Missing, BUSINESS_ID),
                Case("business_id null", "business_id", null, BUSINESS_ID),
                Case("business_id 문자열", "business_id", "1001", BUSINESS_ID),
                Case("business_id 소수", "business_id", 1001.5, BUSINESS_ID),
                Case("business_id 64비트 초과", "business_id", TOO_LARGE_FOR_LONG, BUSINESS_ID),
                Case("revenue_type 없음", "revenue_type", Missing, REVENUE_TYPE),
                Case("revenue_type 소문자", "revenue_type", "card", REVENUE_TYPE),
                Case("revenue_type 모르는 값", "revenue_type", "CASH", REVENUE_TYPE),
                Case("revenue_type 숫자", "revenue_type", 1, REVENUE_TYPE),
                Case("source 없음", "source", Missing, SOURCE),
                Case("source 빈 문자열", "source", "", SOURCE),
                Case("source 공백", "source", "   ", SOURCE),
                Case("source 숫자", "source", 123, SOURCE),
                Case("source_txn_id 없음", "source_txn_id", Missing, SOURCE_TXN_ID),
                Case("source_txn_id 빈 문자열", "source_txn_id", "", SOURCE_TXN_ID),
                Case("source_txn_id 숫자", "source_txn_id", 50001, SOURCE_TXN_ID),
                Case("status 없음", "status", Missing, STATUS),
                Case("status 모르는 값", "status", "PENDING", STATUS),
                Case("status 소문자", "status", "approved", STATUS),
                Case("amount 없음", "amount", Missing, AMOUNT),
                Case("amount 문자열", "amount", "15000", AMOUNT),
                Case("amount 소수", "amount", 1.5, AMOUNT),
                Case("amount 64비트 초과", "amount", TOO_LARGE_FOR_LONG, AMOUNT),
                Case("transacted_at 없음", "transacted_at", Missing, TRANSACTED_AT),
                Case("transacted_at 오프셋 없음", "transacted_at", "2026-11-27T09:14:05", TRANSACTED_AT),
                Case("transacted_at 날짜만", "transacted_at", "2026-11-27", TRANSACTED_AT),
                Case("transacted_at 형식 아님", "transacted_at", "not-a-time", TRANSACTED_AT),
                Case("transacted_at 5자리 연도", "transacted_at", "+10000-01-01T00:00:00+09:00", TRANSACTED_AT),
                Case("transacted_at 연도 0000", "transacted_at", "0000-01-01T00:00:00+09:00", TRANSACTED_AT),
                Case("business_date 없음", "business_date", Missing, BUSINESS_DATE),
                Case("business_date 슬래시", "business_date", "2026/11/27", BUSINESS_DATE),
                Case("business_date 없는 달", "business_date", "2026-13-01", BUSINESS_DATE),
                Case("business_date 시각 포함", "business_date", "2026-11-27T00:00:00+09:00", BUSINESS_DATE),
                Case("business_date 연도 0000", "business_date", "0000-01-01", BUSINESS_DATE),
                Case("business_date 5자리 연도", "business_date", "+10000-01-01", BUSINESS_DATE),
            ) { case ->
                reasonOf(record(case.field to case.value)) shouldBe case.reason
            }
        }

        it("여러 필드가 틀리면 docs/API.md 표의 순서상 앞선 필드 하나만 알린다") {
            reasonOf(record("amount" to "x", "business_id" to "x")) shouldBe BUSINESS_ID
            reasonOf(record("business_date" to "x", "status" to "x")) shouldBe STATUS
            reasonOf(record("source_txn_id" to Missing, "source" to Missing)) shouldBe SOURCE
        }
    }
})
