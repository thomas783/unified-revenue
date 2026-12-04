package com.assignment.revenue.revenue.application.ingest

import com.assignment.revenue.revenue.application.ingest.channel.ChannelFieldsParser
import com.assignment.revenue.revenue.application.ingest.dto.ChannelFieldsResult
import com.assignment.revenue.revenue.application.ingest.dto.ParseResult
import com.assignment.revenue.revenue.domain.RecordStatus
import com.assignment.revenue.revenue.domain.RevenueRecord
import com.assignment.revenue.revenue.domain.RevenueType
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.node.ObjectNode
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * 레코드 하나를 두 단계로 검증한다. 먼저 형식(필드, 타입, 날짜 형식)을 해석하고, 채널별 필드는 revenue_type별 전략(ChannelFieldsParser)에
 * 맡긴다(docs/DESIGN_DECISIONS.md D-05 V2). 그다음 DB가 그대로 받지 못하는 값을 StorageConstraints로 거른다.
 * 전략은 Spring 빈 목록으로 주입받는다. revenue_type마다 전략이 정확히 하나씩 있는지 생성할 때 검사하므로,
 * 빠지거나 겹치면 이 빈을 만들지 못해 애플리케이션이 뜨지 않는다.
 */
@Component
class RevenueRecordParser(channelFieldsParsers: List<ChannelFieldsParser>) {

    init {
        val counts = channelFieldsParsers.groupingBy { it.revenueType }.eachCount()
        val missing = RevenueType.entries.filter { it !in counts }
        val duplicated = counts.filterValues { it > 1 }.keys
        check(missing.isEmpty() && duplicated.isEmpty()) {
            "revenue_type마다 채널 필드 전략이 정확히 하나씩 있어야 합니다. 없음: $missing, 중복: $duplicated"
        }
    }

    private val channelFieldsParserByType: Map<RevenueType, ChannelFieldsParser> =
        channelFieldsParsers.associateBy { it.revenueType }

    fun parse(index: Int, node: JsonNode): ParseResult {
        if (!node.isObject) {
            return ParseResult.Invalid(index, null, null, "레코드는 JSON 객체여야 합니다.")
        }
        val source = node.textOrNull("source")
        val sourceTxnId = node.textOrNull("source_txn_id")

        // 저장할 수 없는 문자가 든 식별자는 응답 JSON에도 그대로 쓸 수 없으므로 돌려주지 않는다.
        fun invalid(reason: String) = ParseResult.Invalid(
            index,
            source?.takeIf(StorageConstraints::isStorableText),
            sourceTxnId?.takeIf(StorageConstraints::isStorableText),
            reason,
        )

        // 1. 형식
        val businessId = node.longOrNull("business_id") ?: return invalid("business_id는 정수여야 합니다.")
        val revenueType = node.enumOrNull<RevenueType>("revenue_type")
            ?: return invalid("revenue_type은 ${RevenueType.entries.joinToString()} 가운데 하나여야 합니다.")
        if (source.isNullOrBlank()) return invalid("source는 비어 있지 않은 문자열이어야 합니다.")
        if (sourceTxnId.isNullOrBlank()) return invalid("source_txn_id는 비어 있지 않은 문자열이어야 합니다.")
        val status = node.enumOrNull<RecordStatus>("status")
            ?: return invalid("status는 ${RecordStatus.entries.joinToString()} 가운데 하나여야 합니다.")
        val amount = node.longOrNull("amount") ?: return invalid("amount는 정수여야 합니다.")
        val transactedAt = node.textOrNull("transacted_at")?.let(::parseOffsetDateTime)
            ?: return invalid("transacted_at은 오프셋이 있는 ISO-8601 시각이어야 합니다.")
        val businessDate = node.textOrNull("business_date")?.let(::parseLocalDate)
            ?: return invalid("business_date는 yyyy-MM-dd 형식의 날짜여야 합니다.")
        val detail = when (val channel = channelFieldsParserByType.getValue(revenueType).parse(node)) {
            is ChannelFieldsResult.Valid -> channel.detail
            is ChannelFieldsResult.Invalid -> return invalid(channel.reason)
        }

        // card_number는 revenue_type과 상관없이 지운다. 카드 처리기로 옮기면 revenue_type을 잘못 붙인 레코드에
        // 섞여 온 card_number가 저장된다(docs/DESIGN_DECISIONS.md D-10).
        val payload = (node as ObjectNode).deepCopy().apply { remove(CARD_NUMBER) }

        // 2. 저장 제약
        StorageConstraints.identifierViolation(source, sourceTxnId)?.let { return invalid(it) }
        StorageConstraints.unstorableTextViolation(payload)?.let { return invalid(it) }
        return ParseResult.Valid(
            RevenueRecord(
                index = index,
                businessId = businessId,
                source = source,
                sourceTxnId = sourceTxnId,
                status = status,
                amount = amount,
                transactedAt = transactedAt,
                businessDate = businessDate,
                payload = payload,
                detail = detail,
            ),
        )
    }

    private fun JsonNode.textOrNull(field: String): String? =
        this[field]?.takeIf { it.isString }?.stringValue()

    private fun JsonNode.longOrNull(field: String): Long? =
        this[field]?.takeIf { it.isIntegralNumber && it.canConvertToLong() }?.longValue()

    private inline fun <reified E : Enum<E>> JsonNode.enumOrNull(field: String): E? =
        textOrNull(field)?.let { value -> enumValues<E>().firstOrNull { it.name == value } }

    private fun parseOffsetDateTime(value: String): OffsetDateTime? =
        runCatching { OffsetDateTime.parse(value) }.getOrNull()?.takeIf { it.year in SUPPORTED_YEARS }

    private fun parseLocalDate(value: String): LocalDate? =
        runCatching { LocalDate.parse(value) }.getOrNull()?.takeIf { it.year in SUPPORTED_YEARS }

    private companion object {
        const val CARD_NUMBER = "card_number"

        // 4자리 연도만 받는다. LocalDate.parse는 +10000, -0001 같은 확장 연도도 받지만 INVALID 문구(yyyy-MM-dd, ISO-8601)가
        // 약속하는 형식이 아니고, PostgreSQL 범위(date는 5874897년, timestamptz는 294276년까지)를 넘으면 요청 전체가 실패한다.
        val SUPPORTED_YEARS = 1..9999
    }
}
