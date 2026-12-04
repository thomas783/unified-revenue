package com.assignment.revenue.support

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary

/** 콘솔 대신 RecordingNotificationOutput으로 알림을 받아 테스트에서 검증한다. */
@TestConfiguration(proxyBeanMethods = false)
class RecordingNotificationOutputConfiguration {

    @Bean
    @Primary
    fun recordingNotificationOutput(): RecordingNotificationOutput = RecordingNotificationOutput()
}
