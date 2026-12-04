package com.assignment.revenue.ingest.persistence

import jakarta.persistence.Entity
import jakarta.persistence.Table

/** 매출(승인). 표준 포맷의 status가 APPROVED인 레코드(docs/09-erd.md E-7, E-9). */
@Entity
@Table(name = "revenue")
class RevenueEntity : RevenueBaseEntity()
