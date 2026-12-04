package com.assignment.revenue.revenue.application.deposit

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

/** 입금예정일 보강 스케줄러 설정(docs/DESIGN_DECISIONS.md D-01). */
@ConfigurationProperties("deposit.enrichment")
data class DepositEnrichmentProperties(
    /** 이 스케줄러만 끄는 스위치. 테스트는 scheduling.enabled로 주기 작업을 모두 끄므로 이 값과 상관없다. */
    val enabled: Boolean,
    /** 한 트랜잭션에서 처리하는 행 수. 배경 작업이 연결을 오래 쥐지 않게 제한한다. */
    val batchSize: Int,
    /** 과제 §4의 "DB 저장에 많은 시간이 걸림"을 재현하려고 묶음마다 더하는 지연. 기본 0이다. */
    val simulatedDelay: Duration,
)
