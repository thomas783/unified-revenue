package com.assignment.revenue.support

import com.assignment.revenue.notification.application.NotificationOutput
import java.util.concurrent.ConcurrentLinkedQueue

/** 출력된 알림 문구와 멱등 키를 모아 두는 테스트용 NotificationOutput. */
class RecordingNotificationOutput : NotificationOutput {
    private val printed = ConcurrentLinkedQueue<Pair<String, String>>()

    override fun print(idempotencyKey: String, message: String) {
        printed += idempotencyKey to message
    }

    fun messages(): List<String> = printed.map { it.second }

    fun idempotencyKeys(): List<String> = printed.map { it.first }

    fun clear() = printed.clear()
}
