package com.assignment.revenue.config

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe

class TimeConfigSpec : DescribeSpec({

    describe("clock") {
        it("Asia/Seoul 시간대로 현재 시각을 읽는다") {
            TimeConfig().clock().zone shouldBe KST
        }
    }
})
