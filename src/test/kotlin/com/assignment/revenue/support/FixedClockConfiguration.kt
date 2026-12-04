package com.assignment.revenue.support

import com.assignment.revenue.common.KST
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import java.time.Clock
import java.time.Instant

/**
 * 샘플의 영업일(2026-11-27)을 "오늘"로 만드는 고정 Clock. "오늘 영업일에만 알린다"(docs/SPEC_DECISIONS.md S-02)를 시험할 때 쓴다.
 */
@TestConfiguration(proxyBeanMethods = false)
class FixedClockConfiguration {

    @Bean
    @Primary
    fun fixedClock(): Clock = Clock.fixed(Instant.parse("2026-11-27T03:00:00Z"), KST)
}
