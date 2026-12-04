package com.assignment.revenue.revenue.persistence

import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDate

interface HolidayRepository : JpaRepository<HolidayEntity, LocalDate>
