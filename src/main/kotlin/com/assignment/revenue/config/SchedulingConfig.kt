package com.assignment.revenue.config

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling

/**
 * 주기 작업(@Scheduled: 알림 주기 조회, 입금예정일 보강)을 켠다. 테스트에서는 scheduling.enabled=false로 모두 끈다.
 * 주기 작업이 테스트가 만든 행을 동시에 바꾸면 결과가 실행 순서에 따라 달라지기 때문이다.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty(name = ["scheduling.enabled"], matchIfMissing = true)
@EnableScheduling
class SchedulingConfig
