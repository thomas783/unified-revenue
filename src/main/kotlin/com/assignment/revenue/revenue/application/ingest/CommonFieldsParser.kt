package com.assignment.revenue.revenue.application.ingest

import com.assignment.revenue.revenue.application.ingest.dto.CommonFieldsResult
import com.assignment.revenue.revenue.domain.RecordStatus
import com.assignment.revenue.revenue.domain.RevenueType
import tools.jackson.databind.JsonNode
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * 공통 필드 8개의 형식을 docs/API.md 표의 순서대로 해석한다. 처음 어긋난 필드 하나의 이유를 돌려준다.
 * 저장할 수 있는 값인지(컬럼 길이, 저장할 수 없는 문자)는 여기서 보지 않고 StorageConstraints가 본다.
 */
object CommonFieldsParser {

    // 4자리 연도만 받는다. LocalDate.parse는 +10000, -0001 같은 확장 연도도 받지만 INVALID 문구(yyyy-MM-dd, ISO-8601)가
    // 약속하는 형식이 아니고, PostgreSQL 범위(date는 5874897년, timestamptz는 294276년까지)를 넘으면 요청 전체가 실패한다.
    private val SUPPORTED_YEARS = 1..9999

    fun parse(node: JsonNode): CommonFieldsResult {
        fun invalid(reason: String) = CommonFieldsResult.Invalid(reason)

        val businessId = node.longOrNull("business_id") ?: return invalid("business_id는 정수여야 합니다.")
        val revenueType = node.enumOrNull<RevenueType>("revenue_type")
            ?: return invalid("revenue_type은 ${RevenueType.entries.joinToString()} 가운데 하나여야 합니다.")
        val source = node.textOrNull("source")?.takeIf { it.isNotBlank() }
            ?: return invalid("source는 비어 있지 않은 문자열이어야 합니다.")
        val sourceTxnId = node.textOrNull("source_txn_id")?.takeIf { it.isNotBlank() }
            ?: return invalid("source_txn_id는 비어 있지 않은 문자열이어야 합니다.")
        val status = node.enumOrNull<RecordStatus>("status")
            ?: return invalid("status는 ${RecordStatus.entries.joinToString()} 가운데 하나여야 합니다.")
        val amount = node.longOrNull("amount") ?: return invalid("amount는 정수여야 합니다.")
        val transactedAt = node.textOrNull("transacted_at")?.let(::parseOffsetDateTime)
            ?: return invalid("transacted_at은 오프셋이 있는 ISO-8601 시각이어야 합니다.")
        val businessDate = node.textOrNull("business_date")?.let(::parseLocalDate)
            ?: return invalid("business_date는 yyyy-MM-dd 형식의 날짜여야 합니다.")
        return CommonFieldsResult.Valid(businessId, revenueType, source, sourceTxnId, status, amount, transactedAt, businessDate)
    }

    private fun parseOffsetDateTime(value: String): OffsetDateTime? =
        runCatching { OffsetDateTime.parse(value) }.getOrNull()?.takeIf { it.year in SUPPORTED_YEARS }

    private fun parseLocalDate(value: String): LocalDate? =
        runCatching { LocalDate.parse(value) }.getOrNull()?.takeIf { it.year in SUPPORTED_YEARS }
}
