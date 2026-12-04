package com.assignment.revenue.revenue.domain

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.comparables.shouldBeLessThan

class RecordKeyTest : DescribeSpec({

    describe("compareTo") {

        it("source를 먼저 비교한다") {
            RecordKey("A", "9") shouldBeLessThan RecordKey("B", "1")
        }

        it("source가 같으면 source_txn_id를 비교한다") {
            RecordKey("A", "1") shouldBeLessThan RecordKey("A", "2")
        }

        it("숫자처럼 보여도 문자열 순서로 비교한다") {
            RecordKey("A", "10") shouldBeLessThan RecordKey("A", "9")
        }

        it("요청마다 들어온 순서가 달라도 정렬하면 같은 순서가 된다") {
            val keys = listOf(RecordKey("KB", "2"), RecordKey("BAEMIN", "9"), RecordKey("KB", "1"))

            keys.sorted() shouldContainExactly keys.reversed().sorted()
            keys.sorted() shouldContainExactly listOf(RecordKey("BAEMIN", "9"), RecordKey("KB", "1"), RecordKey("KB", "2"))
        }
    }
})
