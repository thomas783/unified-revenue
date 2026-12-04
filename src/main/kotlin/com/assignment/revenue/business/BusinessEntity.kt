package com.assignment.revenue.business

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table

/**
 * 사업장. 운영에는 이미 있는 테이블이라고 가정한다(docs/SPEC_DECISIONS.md S-13).
 */
@Entity
@Table(name = "business")
class BusinessEntity(
    @Id
    @Column(name = "id")
    val id: Long,

    @Column(name = "name", nullable = false, length = 100)
    val name: String,
)
