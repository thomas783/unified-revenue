package com.assignment.revenue.revenue.application.ingest.channel

import com.assignment.revenue.revenue.application.ingest.dto.ChannelFieldsResult
import com.assignment.revenue.revenue.domain.RevenueType
import tools.jackson.databind.JsonNode

/**
 * revenue_type별 채널 필드 처리 전략. revenue_type마다 구현을 하나씩 Spring 빈으로 둔다.
 * 공통 필드 검증을 통과한 레코드에 대해 RevenueRecordParser가 부른다.
 * 시스템이 해석하는 채널 필드만 검증하고, 나머지는 payload 원문에 그대로 둔다(docs/DESIGN_DECISIONS.md D-05 V2).
 */
interface ChannelFieldsParser {
    /** 이 전략이 맡는 revenue_type. 기동할 때 타입마다 정확히 하나씩 있는지 RevenueRecordParser가 검사한다. */
    val revenueType: RevenueType

    fun parse(node: JsonNode): ChannelFieldsResult
}
