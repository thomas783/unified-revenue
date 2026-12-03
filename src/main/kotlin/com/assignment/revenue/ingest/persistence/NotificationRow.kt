package com.assignment.revenue.ingest.persistence

import java.time.LocalDate

/** first_sale_notification에 넣을 알림 대기 행 하나. */
data class NotificationRow(
    val businessId: Long,
    val businessDate: LocalDate,
    val revenueId: Long,
    /** 요청 배열에서의 순번. 사업장·영업일마다 첫 건을 고르는 데 쓴다. */
    val requestIndex: Int,
    val payloadJson: String,
)
