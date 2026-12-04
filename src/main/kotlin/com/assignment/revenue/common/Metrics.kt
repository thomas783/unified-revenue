package com.assignment.revenue.common

/**
 * 애플리케이션이 올리는 지표의 이름(docs/MONITORING.md). 이름은 대시보드와 알림 규칙이 그대로 조회하는 외부 계약이므로,
 * 바꿀 때는 그 문서와 테스트도 함께 고친다. 테스트는 이 상수 대신 문자열로 이름을 확인한다.
 */
object MetricNames {
    const val INGEST_RECORDS = "revenue.ingest.records"
    const val INGEST_RETRIES = "revenue.ingest.retries"
    const val NOTIFICATIONS_ENQUEUED = "first.sale.notifications.enqueued"
    const val NOTIFICATIONS_SKIPPED = "first.sale.notifications.skipped"
    const val NOTIFICATIONS_PRINTED = "first.sale.notifications.printed"
    const val NOTIFICATION_LATENCY = "first.sale.notification.latency"
    const val NOTIFICATION_LATENCY_FROM_RECEIVED = "first.sale.notification.latency.from.received"
    const val DEPOSIT_DATES_CALCULATED = "deposit.dates.calculated"
}

/** 지표 태그의 키와 공용 값. */
object MetricTags {
    const val REVENUE_TYPE = "revenue_type"
    const val RESULT = "result"
    const val STATUS = "status"
    const val REASON = "reason"

    /** revenue_type을 읽기 전에 거른 레코드에 붙이는 revenue_type 값. */
    const val UNKNOWN = "UNKNOWN"
}
