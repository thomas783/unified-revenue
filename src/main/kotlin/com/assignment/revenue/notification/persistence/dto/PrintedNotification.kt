package com.assignment.revenue.notification.persistence.dto

import com.assignment.revenue.revenue.domain.RevenueType
import java.time.OffsetDateTime

/** 출력한 알림의 지연과 지표를 계산할 값. 출력 시각은 DB 시계로 남긴 값이고, 나머지는 알림을 일으킨 매출 행의 값이다. */
data class PrintedNotification(
    val printedAt: OffsetDateTime,
    /** 매출 행의 저장 시각(revenue.created_at). 알림 지연의 시작점이다(docs/SPEC_DECISIONS.md S-01). */
    val storedAt: OffsetDateTime,
    val receivedAt: OffsetDateTime,
    val revenueType: RevenueType,
)
