package com.assignment.revenue

import com.assignment.revenue.common.KST
import com.assignment.revenue.support.TestcontainersConfiguration
import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.springframework.beans.factory.getBeansOfType
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.ApplicationContext
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.queryForObject
import org.springframework.scheduling.config.ScheduledTaskHolder
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Clock
import java.time.ZoneId

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration::class)
@AutoConfigureMetrics
@ApplyExtension(SpringExtension::class)
class ApplicationSmokeTest(
    private val jdbcTemplate: JdbcTemplate,
    private val clock: Clock,
    private val applicationContext: ApplicationContext,
    @LocalServerPort private val port: Int,
) : BehaviorSpec({

    val http = HttpClient.newHttpClient()

    fun get(path: String): HttpResponse<String> =
        http.send(
            HttpRequest.newBuilder(URI.create("http://localhost:$port$path")).GET().build(),
            HttpResponse.BodyHandlers.ofString(),
        )

    given("애플리케이션이 Testcontainers PostgreSQL에 연결되어 떠 있을 때") {

        `when`("JVM과 Clock의 시간대를 확인하면") {
            then("모두 Asia/Seoul이다") {
                ZoneId.systemDefault() shouldBe KST
                clock.zone shouldBe KST
            }
        }

        `when`("DB 세션의 시간대를 조회하면") {
            val timeZone = jdbcTemplate.queryForObject<String>("SHOW TIMEZONE")
            val offset = jdbcTemplate.queryForObject<String>("SELECT to_char(now(), 'TZH:TZM')")

            then("Asia/Seoul이고 현재 시각이 +09:00으로 표시된다") {
                timeZone shouldBe "Asia/Seoul"
                offset shouldBe "+09:00"
            }
        }

        `when`("등록된 주기 작업(@Scheduled)을 조회하면") {
            val scheduledTasks = applicationContext.getBeansOfType<ScheduledTaskHolder>().values.flatMap { it.scheduledTasks }

            then("테스트에서는 하나도 없다(scheduling.enabled=false)") {
                scheduledTasks.shouldBeEmpty()
            }
        }

        `when`("actuator 엔드포인트를 호출하면") {
            val health = get("/actuator/health")
            val prometheus = get("/actuator/prometheus")

            then("health는 UP이고 prometheus는 지표를 노출한다") {
                health.statusCode() shouldBe 200
                health.body() shouldContain "\"status\":\"UP\""
                prometheus.statusCode() shouldBe 200
                prometheus.body() shouldContain "jvm_memory_used_bytes"
            }
        }
    }
})
