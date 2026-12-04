package com.assignment.revenue.notification.application

/**
 * 알림 문구를 내보내는 곳. 운영에서는 콘솔(표준 출력)이고, 테스트에서는 출력된 문구를 모아 검증한다.
 * idempotencyKey는 알림 대기 행의 id다. 같은 행은 다시 보내도 같은 키로 오므로, 외부 알림 서버로 보내는 구현은
 * 이 키를 요청에 실어 받는 쪽이 중복을 거르게 한다(docs/DESIGN_DECISIONS.md D-02).
 */
interface NotificationOutput {
    fun print(idempotencyKey: String, message: String)
}
