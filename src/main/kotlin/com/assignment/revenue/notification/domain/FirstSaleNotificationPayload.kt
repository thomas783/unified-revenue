package com.assignment.revenue.notification.domain

import com.assignment.revenue.config.KST
import com.assignment.revenue.ingest.domain.RevenueRecord
import java.time.format.DateTimeFormatter

/**
 * 알림 대기 행에 담는 문구 재료(docs/09 E-2). 출력할 때 템플릿에 채운다.
 */
data class FirstSaleNotificationPayload(
    val businessName: String,
    val transactedTime: String,
    val channelName: String,
    val amount: Long,
) {
    companion object {
        private val HH_MM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        /** 시각은 Asia/Seoul로 바꾼 HH:mm(초는 버림, docs/02 S-15)이다. */
        fun of(record: RevenueRecord, businessName: String): FirstSaleNotificationPayload =
            FirstSaleNotificationPayload(
                businessName = businessName,
                transactedTime = record.transactedAt.atZoneSameInstant(KST).format(HH_MM),
                channelName = ChannelName.of(record.source),
                amount = record.amount,
            )

        /** 사업장 테이블에 없는 사업장의 대체 문구(docs/02 S-13). */
        fun fallbackBusinessName(businessId: Long): String = "사업장 $businessId"
    }
}
