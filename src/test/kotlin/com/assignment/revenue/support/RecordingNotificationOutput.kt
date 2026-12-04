package com.assignment.revenue.support

import com.assignment.revenue.notification.application.NotificationOutput
import java.util.concurrent.ConcurrentLinkedQueue

/** 출력된 알림 문구를 모아 두는 테스트용 NotificationOutput. */
class RecordingNotificationOutput : NotificationOutput {
    private val messages = ConcurrentLinkedQueue<String>()

    override fun print(message: String) {
        messages += message
    }

    fun messages(): List<String> = messages.toList()

    fun clear() = messages.clear()
}
