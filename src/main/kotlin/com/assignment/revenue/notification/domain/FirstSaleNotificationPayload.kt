package com.assignment.revenue.notification.domain

import com.assignment.revenue.common.KST
import com.assignment.revenue.revenue.domain.RevenueRecord
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 알림 대기 행에 담는 문구 재료(docs/ERD.md E-2). 출력할 때 템플릿에 채운다.
 */
data class FirstSaleNotificationPayload(
    val businessName: String,
    val transactedTime: String,
    val channelName: String,
    val amount: Long,
) {
    /** 콘솔에 출력할 두 줄 문구(과제 §3.1, docs/SPEC_DECISIONS.md S-15). 첫 줄은 제목, 둘째 줄은 본문이고 금액에는 천 단위 쉼표를 붙인다. */
    fun toMessage(): String =
        "$TITLE\n$businessName 사장님, $transactedTime ${channelName}에서 ${String.format(Locale.ROOT, "%,d", amount)}원 매출이 발생했어요. " +
            "오늘도 힘내세요!"

    companion object {
        const val TITLE = "오늘 첫 매출이 확인됐어요"

        private val HH_MM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        /** 시각은 Asia/Seoul로 바꾼 HH:mm(초는 버림, docs/SPEC_DECISIONS.md S-15)이다. */
        fun of(record: RevenueRecord, businessName: String): FirstSaleNotificationPayload =
            FirstSaleNotificationPayload(
                businessName = businessName,
                transactedTime = record.transactedAt.atZoneSameInstant(KST).format(HH_MM),
                channelName = ChannelName.displayNameOf(record.source),
                amount = record.amount,
            )

        /** 사업장 테이블에 없는 사업장의 대체 문구(docs/SPEC_DECISIONS.md S-13). */
        fun fallbackBusinessName(businessId: Long): String = "사업장 $businessId"
    }
}
