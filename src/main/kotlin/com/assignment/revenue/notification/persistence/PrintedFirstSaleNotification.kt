package com.assignment.revenue.notification.persistence

import java.time.OffsetDateTime

/** 출력을 기록한 결과. 지연은 같은 DB 시계로 잰 printedAt과 매출 행의 시각으로 계산한다(docs/03 D-06). */
data class PrintedFirstSaleNotification(
    val printedAt: OffsetDateTime,
    /** 원본 매출 행을 저장한 시각(INSERT 때의 clock_timestamp()). 원본 커밋의 근사값이다. */
    val revenueCreatedAt: OffsetDateTime,
    /** 적재 요청을 받은 시각. */
    val revenueReceivedAt: OffsetDateTime,
    /** 알림을 만든 매출의 revenue_type. 채널별 출력 건수 지표에 쓴다(docs/03 D-06). */
    val revenueType: String,
)
