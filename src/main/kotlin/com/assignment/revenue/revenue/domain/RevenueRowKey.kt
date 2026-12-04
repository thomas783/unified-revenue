package com.assignment.revenue.revenue.domain

/**
 * revenue 테이블의 행 하나를 가리키는 키(source, source_txn_id, status). 같은 거래의 승인과 취소는 status가 다른 두 행이다
 * (docs/ERD.md E-7). 적재는 행을 이 순서로 정렬해 넣어, 요청마다 키를 잡는 순서를 고정한다(docs/ERD.md 5절).
 */
data class RevenueRowKey(val key: RecordKey, val status: RecordStatus) : Comparable<RevenueRowKey> {
    override fun compareTo(other: RevenueRowKey): Int = compareValuesBy(this, other, { it.key }, { it.status.name })
}
