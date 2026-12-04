package com.assignment.revenue.ingest.persistence

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Table

/** 클레임(취소). 원거래와는 외래 키 없이 (source, source_txn_id)로 연결한다(docs/09-erd.md E-7). */
@Entity
@Table(name = "revenue_claim")
class RevenueClaimEntity : RevenueBaseEntity() {

    @Column(name = "claim_type", nullable = false, updatable = false, length = 20)
    lateinit var claimType: String
        protected set
}
