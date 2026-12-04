package com.assignment.revenue.calendar.domain

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import java.time.LocalDate

class BusinessDayCalendarTest : DescribeSpec({

    // V1 마이그레이션에 있는 공휴일 가운데 이 테스트가 닿는 날만 둔다.
    val holidays = setOf(LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-25"), LocalDate.parse("2027-01-01"))
    val calendar = BusinessDayCalendar(holidays)

    fun plusTwo(base: String, target: BusinessDayCalendar = calendar) = target.plusBusinessDays(LocalDate.parse(base), 2)

    describe("plusBusinessDays") {

        it("기준일 다음 날부터 세어 두 번째 영업일이다(docs/SPEC_DECISIONS.md S-06의 예: 11-27 금요일 → 12-01 화요일)") {
            plusTwo("2026-11-27") shouldBe LocalDate.parse("2026-12-01")
        }

        it("기준일이 주말이어도 다음 날부터 영업일만 센다") {
            plusTwo("2026-11-28") shouldBe LocalDate.parse("2026-12-01")
        }

        it("공휴일을 휴무일로 뺀다(docs/SPEC_DECISIONS.md S-07의 12월 25일 사례)") {
            plusTwo("2026-12-24") shouldBe LocalDate.parse("2026-12-29")
            plusTwo("2026-12-24", BusinessDayCalendar(emptySet())) shouldBe LocalDate.parse("2026-12-28")
        }

        it("연말에서 다음 해로 넘어가며 신정과 주말을 건너뛴다") {
            plusTwo("2026-12-30") shouldBe LocalDate.parse("2027-01-04")
        }

        it("기준일이 금요일이면 1영업일 뒤는 다음 주 월요일이다") {
            calendar.plusBusinessDays(LocalDate.parse("2026-11-27"), 1) shouldBe LocalDate.parse("2026-11-30")
        }

        it("공휴일이 이어지면 모두 건너뛴다") {
            val longHoliday = BusinessDayCalendar(setOf(LocalDate.parse("2026-11-30"), LocalDate.parse("2026-12-01")))
            plusTwo("2026-11-27", longHoliday) shouldBe LocalDate.parse("2026-12-03")
        }

        it("주말에 겹친 공휴일은 한 번만 쉰다") {
            plusTwo("2026-11-27", BusinessDayCalendar(setOf(LocalDate.parse("2026-11-28")))) shouldBe LocalDate.parse("2026-12-01")
        }

        it("0 이하의 영업일 수는 받지 않는다") {
            listOf(0, -1).forEach { days ->
                shouldThrow<IllegalArgumentException> { calendar.plusBusinessDays(LocalDate.parse("2026-11-27"), days) }
            }
        }

        it("공휴일이 적재되지 않은 연도도 기다리지 않고 주말만 빼고 센다(docs/ERD.md E-11)") {
            plusTwo("2026-12-30", BusinessDayCalendar(setOf(LocalDate.parse("2026-12-25")))) shouldBe LocalDate.parse("2027-01-01")
        }
    }
})
