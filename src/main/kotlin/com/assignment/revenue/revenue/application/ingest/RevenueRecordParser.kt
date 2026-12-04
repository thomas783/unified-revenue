package com.assignment.revenue.revenue.application.ingest

import com.assignment.revenue.revenue.application.ingest.channel.ChannelFieldsParser
import com.assignment.revenue.revenue.application.ingest.dto.ChannelFieldsResult
import com.assignment.revenue.revenue.application.ingest.dto.CommonFieldsResult
import com.assignment.revenue.revenue.application.ingest.dto.ParseResult
import com.assignment.revenue.revenue.domain.RevenueRecord
import com.assignment.revenue.revenue.domain.RevenueType
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.node.ObjectNode

/**
 * 레코드 하나를 검증해 RevenueRecord로 만든다. 단계마다 맡은 곳이 따로 있고, 이 클래스는 순서대로 이어 붙인다.
 * 공통 필드는 CommonFieldsParser, 채널별 필드는 revenue_type별 전략(ChannelFieldsParser, docs/DESIGN_DECISIONS.md D-05 V2),
 * DB가 그대로 받지 못하는 값은 StorageConstraints가 거른다.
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

        // 1. 형식: 공통 필드, 그다음 revenue_type별 채널 필드
        val common = when (val result = CommonFieldsParser.parse(node)) {
            is CommonFieldsResult.Valid -> result
            is CommonFieldsResult.Invalid -> return invalid(result.reason)
        }
        val detail = when (val result = channelFieldsParserByType.getValue(common.revenueType).parse(node)) {
            is ChannelFieldsResult.Valid -> result.detail
            is ChannelFieldsResult.Invalid -> return invalid(result.reason)
        }

        // card_number는 revenue_type과 상관없이 지운다. 카드 처리기로 옮기면 revenue_type을 잘못 붙인 레코드에
        // 섞여 온 card_number가 저장된다(docs/DESIGN_DECISIONS.md D-10).
        val payload = (node as ObjectNode).deepCopy().apply { remove(CARD_NUMBER) }

        // 2. 저장 제약
        StorageConstraints.identifierViolation(common.source, common.sourceTxnId)?.let { return invalid(it) }
        StorageConstraints.unstorableTextViolation(payload)?.let { return invalid(it) }

        return ParseResult.Valid(
            RevenueRecord(
                index = index,
                businessId = common.businessId,
                source = common.source,
                sourceTxnId = common.sourceTxnId,
                status = common.status,
                amount = common.amount,
                transactedAt = common.transactedAt,
                businessDate = common.businessDate,
                payload = payload,
                detail = detail,
            ),
        )
    }

    private companion object {
        const val CARD_NUMBER = "card_number"
    }
}
