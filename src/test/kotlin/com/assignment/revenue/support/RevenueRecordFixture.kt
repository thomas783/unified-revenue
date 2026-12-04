package com.assignment.revenue.support

import com.assignment.revenue.revenue.domain.ChannelDetail
import com.assignment.revenue.revenue.domain.RecordStatus
import com.assignment.revenue.revenue.domain.RevenueRecord
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode
import java.time.LocalDate
import java.time.OffsetDateTime

private val mapper = JsonMapper.builder().build()

/**
 * 파서를 거치지 않고 만드는 테스트용 RevenueRecord. payload를 주지 않으면 공통 필드와 extra로 원문을 만든다.
 */
fun revenueRecord(
    source: String = "SHINHAN",
    sourceTxnId: String = "50001",
    businessId: Long = 1001,
    status: RecordStatus = RecordStatus.APPROVED,
    amount: Long = 15000,
    transactedAt: String = "2026-11-27T09:14:05+09:00",
    businessDate: String = "2026-11-27",
    detail: ChannelDetail = ChannelDetail.Card,
    extra: Map<String, String> = emptyMap(),
    payload: ObjectNode? = null,
    index: Int = 0,
): RevenueRecord {
    val body = payload ?: mapper.createObjectNode()
        .put("business_id", businessId)
        .put("revenue_type", detail.revenueType.name)
        .put("source", source)
        .put("source_txn_id", sourceTxnId)
        .put("status", status.name)
        .put("amount", amount)
        .put("transacted_at", transactedAt)
        .put("business_date", businessDate)
        .apply { extra.forEach { (name, value) -> put(name, value) } }
    return RevenueRecord(
        index = index,
        businessId = businessId,
        source = source,
        sourceTxnId = sourceTxnId,
        status = status,
        amount = amount,
        transactedAt = OffsetDateTime.parse(transactedAt),
        businessDate = LocalDate.parse(businessDate),
        payload = body,
        detail = detail,
    )
}
