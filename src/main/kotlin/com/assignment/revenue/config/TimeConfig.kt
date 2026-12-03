package com.assignment.revenue.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock
import java.time.ZoneId

val KST: ZoneId = ZoneId.of("Asia/Seoul")

@Configuration(proxyBeanMethods = false)
class TimeConfig {

    @Bean
    fun clock(): Clock = Clock.system(KST)
}
