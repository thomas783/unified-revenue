package com.assignment.revenue.support

import com.assignment.revenue.notification.application.NotificationOutput
import java.util.concurrent.ConcurrentLinkedQueue

/** 출력된 알림 문구와 멱등 키를 모아 두는 테스트용 NotificationOutput. failure를 두면 출력하지 않고 그 예외를 던진다. */
class RecordingNotificationOutput : NotificationOutput {
    private val printed = ConcurrentLinkedQueue<Pair<String, String>>()

    @Volatile
    var failure: Throwable? = null

    override fun print(idempotencyKey: String, message: String) {
        failure?.let { throw it }
        printed += idempotencyKey to message
    }

    fun messages(): List<String> = printed.map { it.second }

    fun idempotencyKeys(): List<String> = printed.map { it.first }

    fun clear() {
        printed.clear()
        failure = null
    }
}
