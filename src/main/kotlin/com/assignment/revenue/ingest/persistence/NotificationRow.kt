package com.assignment.revenue.ingest.persistence

import java.time.LocalDate

/** first_sale_notification에 넣을 알림 대기 행 하나. */
data class NotificationRow(
    val businessId: Long,
    val businessDate: LocalDate,
    val revenueId: Long,
    val payloadJson: String,
)
