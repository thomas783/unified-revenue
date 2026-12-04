package com.assignment.revenue.notification.application

import org.springframework.stereotype.Component

/**
 * 알림 문구를 표준 출력에 그대로 쓴다(docs/DESIGN_DECISIONS.md D-02 출력 수단). 로거를 거치지 않으므로 접두어가 붙지 않는다.
 * System.out은 autoflush라 println마다 flush되므로, 버퍼에 남은 채 프로세스가 멈춰 사라지지 않는다(JDK 21에서 확인).
 * println 하나로 두 줄을 쓰므로 스레드끼리 섞이지 않는다.
 * 콘솔에는 중복을 거를 받는 쪽이 없으므로 멱등 키는 쓰지 않는다.
 */
@Component
class ConsoleNotificationOutput : NotificationOutput {
    override fun print(idempotencyKey: String, message: String) {
        println(message)
    }
}
