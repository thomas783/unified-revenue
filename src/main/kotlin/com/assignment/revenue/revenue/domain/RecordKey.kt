package com.assignment.revenue.revenue.domain

/** 같은 거래를 가리는 키(docs/SPEC_DECISIONS.md S-09). 데드락을 막으려고 이 순서로 정렬해 저장한다. */
data class RecordKey(val source: String, val sourceTxnId: String) : Comparable<RecordKey> {
    override fun compareTo(other: RecordKey): Int =
        compareValuesBy(this, other, RecordKey::source, RecordKey::sourceTxnId)
}
