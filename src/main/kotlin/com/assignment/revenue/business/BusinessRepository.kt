package com.assignment.revenue.business

import org.springframework.data.jpa.repository.JpaRepository

interface BusinessRepository : JpaRepository<BusinessEntity, Long>
