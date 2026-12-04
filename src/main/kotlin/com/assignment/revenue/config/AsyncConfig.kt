package com.assignment.revenue.config

import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableAsync

/** 알림 디스패처의 커밋 직후 출력(@Async)을 켠다. 테스트에서도 켜 둔다. */
@Configuration(proxyBeanMethods = false)
@EnableAsync
class AsyncConfig
