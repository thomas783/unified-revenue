package com.assignment.revenue.config

import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableAsync
import org.springframework.scheduling.annotation.EnableScheduling

/** 알림 디스패처의 커밋 직후 출력(@Async)과 주기 조회(@Scheduled)를 켠다. */
@Configuration(proxyBeanMethods = false)
@EnableAsync
@EnableScheduling
class SchedulingConfig
