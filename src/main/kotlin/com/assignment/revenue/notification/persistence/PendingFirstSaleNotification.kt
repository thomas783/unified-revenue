package com.assignment.revenue.notification.persistence

/** 잠근 출력 대기 행. payloadJson은 알림 문구 재료(FirstSaleNotificationPayload)의 JSON이다. */
data class PendingFirstSaleNotification(val id: Long, val payloadJson: String)
