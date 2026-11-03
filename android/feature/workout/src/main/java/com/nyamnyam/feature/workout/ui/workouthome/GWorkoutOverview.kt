package com.nyamnyam.feature.workout.ui.workouthome

import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import com.nyamnyam.feature.workout.data.model.WorkoutStreak

internal data class GWorkoutOverview(
    val routines: List<Routine> = emptyList(),
    val todaySchedules: List<WorkoutSchedule> = emptyList(),
    val scheduleSessions: List<com.nyamnyam.feature.workout.data.model.WorkoutSession> = emptyList(),
    val goal: WeeklyGoal? = null,
    val streak: WorkoutStreak? = null,
    val routinesLoaded: Boolean = false,
    val schedulesLoaded: Boolean = false,
)
