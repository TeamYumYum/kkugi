package com.nyamnyam.feature.home.data.model

import java.time.Instant
import java.time.LocalDate

/** Missing dates have no judgment; they are never inferred as missed goals. */
data class HomeDietWeek(
    val today: LocalDate,
    val judgments: Map<LocalDate, Boolean>,
    val loadedAt: Instant,
)

/** Server-counted progress, not the number of locally completed sessions. */
data class HomeWorkoutWeek(
    val weekStart: LocalDate,
    val countedCount: Int,
    val targetCount: Int,
    val loadedAt: Instant,
)
