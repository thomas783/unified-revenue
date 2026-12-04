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
import java.time.format.DateTimeParseException

/**
 * 공통 필드는 이곳에서 엄격하게 검증하고, 채널별 필드는 revenue_type별 전략(ChannelFieldsParser)에 맡긴다(docs/DESIGN_DECISIONS.md D-05 V2).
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
            source?.takeIf { it.isStorableText() },
            sourceTxnId?.takeIf { it.isStorableText() },
            reason,
        )

        val businessId = node.longOrNull("business_id") ?: return invalid("business_id는 정수여야 합니다.")
        val revenueType = node.enumOrNull<RevenueType>("revenue_type")
            ?: return invalid("revenue_type은 ${RevenueType.entries.joinToString()} 가운데 하나여야 합니다.")
        if (source.isNullOrBlank()) return invalid("source는 비어 있지 않은 문자열이어야 합니다.")
        if (source.codePointLength() > MAX_SOURCE_LENGTH) return invalid("source는 ${MAX_SOURCE_LENGTH}자 이하여야 합니다.")
        if (sourceTxnId.isNullOrBlank()) return invalid("source_txn_id는 비어 있지 않은 문자열이어야 합니다.")
        if (sourceTxnId.codePointLength() > MAX_SOURCE_TXN_ID_LENGTH) {
            return invalid("source_txn_id는 ${MAX_SOURCE_TXN_ID_LENGTH}자 이하여야 합니다.")
        }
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
        unstorableTextReason(payload)?.let { return invalid(it) }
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
        get(field)?.takeIf { it.isString }?.stringValue()

    private fun JsonNode.longOrNull(field: String): Long? =
        get(field)?.takeIf { it.isIntegralNumber && it.canConvertToLong() }?.longValue()

    private inline fun <reified E : Enum<E>> JsonNode.enumOrNull(field: String): E? =
        textOrNull(field)?.let { value -> enumValues<E>().firstOrNull { it.name == value } }

    private fun parseOffsetDateTime(value: String): OffsetDateTime? =
        try {
            OffsetDateTime.parse(value).takeIf { it.year in SUPPORTED_YEARS }
        } catch (_: DateTimeParseException) {
            null
        }

    private fun parseLocalDate(value: String): LocalDate? =
        try {
            LocalDate.parse(value).takeIf { it.year in SUPPORTED_YEARS }
        } catch (_: DateTimeParseException) {
            null
        }

    /**
     * 저장할 payload(card_number를 뺀 원문)에서 PostgreSQL에 그대로 저장할 수 없는 문자가 든 첫 필드를 찾는다.
     * U+0000은 jsonb와 text가 받지 않아 요청 전체가 실패하고, 짝 없는 서로게이트는 JDBC가 ?로 바꿔 원문이 달라진다.
     */
    private fun unstorableTextReason(payload: ObjectNode): String? {
        for ((name, value) in payload.properties()) {
            if (!name.isStorableText()) return "필드 이름에 $UNSTORABLE_TEXT"
            if (!value.isStorableTree()) return "$name 값에 $UNSTORABLE_TEXT"
        }
        return null
    }

    private fun JsonNode.isStorableTree(): Boolean =
        when {
            isString -> stringValue().isStorableText()
            isObject -> properties().all { (name, value) -> name.isStorableText() && value.isStorableTree() }
            isArray -> values().all { it.isStorableTree() }
            else -> true
        }

    private fun String.isStorableText(): Boolean {
        var i = 0
        while (i < length) {
            val c = this[i]
            when {
                c == '\u0000' -> return false
                c.isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate() -> i++
                c.isSurrogate() -> return false
            }
            i++
        }
        return true
    }

    private fun String.codePointLength(): Int = codePointCount(0, length)

    private companion object {
        const val CARD_NUMBER = "card_number"

        // revenue의 source varchar(30), source_txn_id varchar(100)과 같다. PostgreSQL은 코드 포인트로 센다.
        const val MAX_SOURCE_LENGTH = 30
        const val MAX_SOURCE_TXN_ID_LENGTH = 100

        // 4자리 연도만 받는다. LocalDate.parse는 +10000, -0001 같은 확장 연도도 받지만 INVALID 문구(yyyy-MM-dd, ISO-8601)가
        // 약속하는 형식이 아니고, PostgreSQL 범위(date는 5874897년, timestamptz는 294276년까지)를 넘으면 요청 전체가 실패한다.
        val SUPPORTED_YEARS = 1..9999

        const val UNSTORABLE_TEXT = "저장할 수 없는 문자(U+0000이나 짝이 없는 서로게이트)가 있습니다."
    }
}
