package com.assignment.revenue.revenue.domain

import tools.jackson.databind.node.ObjectNode
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * 검증을 통과한 표준 포맷 매출 레코드.
 * payload는 받은 원문에서 card_number를 뺀 것이고(docs/DESIGN_DECISIONS.md D-10), detail은 revenue_type별로 시스템이 해석한 채널 필드다.
 */
class RevenueRecord(
    val index: Int,
    val businessId: Long,
    val source: String,
    val sourceTxnId: String,
    val status: RecordStatus,
    val amount: Long,
    val transactedAt: OffsetDateTime,
    val businessDate: LocalDate,
    val payload: ObjectNode,
    val detail: ChannelDetail,
) {
    /** revenue_type은 채널 상세에서 정해진다. 둘이 어긋난 레코드를 만들 수 없도록 따로 받지 않는다. */
    val revenueType: RevenueType get() = detail.revenueType

    val key: RecordKey get() = RecordKey(source, sourceTxnId)

    /** revenue 테이블에서 이 레코드가 들어갈 행의 키. 같은 거래의 승인과 취소는 다른 행이다. */
    val rowKey: RevenueRowKey get() = RevenueRowKey(key, status)

    // 원문이 로그에 그대로 남지 않도록 식별자만 보여 준다.
    override fun toString(): String =
        "RevenueRecord(index=$index, source=$source, sourceTxnId=$sourceTxnId, status=$status)"
}
