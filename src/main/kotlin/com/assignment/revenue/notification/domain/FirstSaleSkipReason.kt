package com.assignment.revenue.notification.domain

/**
 * 새로 저장된 승인이 첫 매출 알림 후보가 되지 못한 이유(docs/SPEC_DECISIONS.md S-02, S-11).
 * 지표 태그로 남겨, 알림이 없는 것이 정책상 제외인지 누락인지 운영에서 가릴 수 있게 한다(docs/MONITORING.md).
 */
enum class FirstSaleSkipReason {
    /** 금액이 0 이하다. */
    NON_POSITIVE_AMOUNT,

    /** 영업일이 판정 시점의 오늘(KST)이 아니다. 늦게 도착한 지난 영업일 매출이 여기에 든다. */
    NOT_TODAY,

    /** 채널 필드로 보아 알림 대상이 아니다(예: 네이버 배송비 라인). */
    NOT_ELIGIBLE,
    ;

    /** 지표 태그 값. 다른 태그 값처럼 소문자로 쓴다. */
    val tag: String get() = name.lowercase()
}
