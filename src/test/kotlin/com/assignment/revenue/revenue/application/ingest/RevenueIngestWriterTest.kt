package com.assignment.revenue.revenue.application.ingest

import com.assignment.revenue.support.TestcontainersConfiguration
import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainInOrder
import org.springframework.aop.framework.Advised
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import

@SpringBootTest
@Import(TestcontainersConfiguration::class)
@ApplyExtension(SpringExtension::class)
class RevenueIngestWriterTest(
    private val revenueIngestWriter: RevenueIngestWriter,
) : BehaviorSpec({

    given("적재 writer 프록시에서") {

        `when`("어드바이스가 걸리는 순서를 보면") {
            val advices = (revenueIngestWriter as Advised).advisors.map { it.advice.javaClass.simpleName }

            then("동시 실행 제한이 트랜잭션보다 바깥에 있어, 한도를 기다리는 동안 DB 연결을 쥐지 않는다") {
                advices shouldContainInOrder listOf("ConcurrencyLimitInterceptor", "TransactionInterceptor")
            }
        }
    }
})
