package com.assignment.revenue.notification.application

/** 알림 문구를 내보내는 곳. 운영에서는 콘솔(표준 출력)이고, 테스트에서는 출력된 문구를 모아 검증한다. */
interface NotificationOutput {
    fun print(message: String)
}
