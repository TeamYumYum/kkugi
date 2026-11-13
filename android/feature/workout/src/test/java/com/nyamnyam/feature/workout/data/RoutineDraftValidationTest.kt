package com.nyamnyam.feature.workout.data

import com.nyamnyam.feature.workout.data.model.DraftError
import com.nyamnyam.feature.workout.data.model.DraftField
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.SetTargetDraft
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.toRequest
import com.nyamnyam.feature.workout.data.model.validate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/** 플랜 S15P31E101-114의 T11·T12. 폰이 서버와 같은 예시(D27, -113 승인 Q4)로 편집 입력을 즉시 검증하는지 본다 */
class RoutineDraftValidationTest {
    @Test
    fun draftValidationRejectsOutOfRange() {
        val cases: List<Pair<RoutineDraft, DraftError>> =
            listOf(
                weightDraft(name = "   ") to DraftError(DraftField.NAME),
                weightDraft(name = "가".repeat(51)) to DraftError(DraftField.NAME),
                RoutineDraft(name = "루틴", exercises = emptyList()) to DraftError(DraftField.EXERCISES),
                weightDraft(targets = emptyList()) to DraftError(DraftField.TARGETS, exerciseIndex = 0),
                weightDraft(weight = "-0.01") to DraftError(DraftField.WEIGHT, 0, 0),
                weightDraft(weight = "1000.01") to DraftError(DraftField.WEIGHT, 0, 0),
                weightDraft(weight = "0.125") to DraftError(DraftField.WEIGHT, 0, 0),
                weightDraft(reps = "0") to DraftError(DraftField.REPS, 0, 0),
                weightDraft(reps = "1000") to DraftError(DraftField.REPS, 0, 0),
                weightDraft(reps = "a") to DraftError(DraftField.REPS, 0, 0),
                weightDraft(reps = "") to DraftError(DraftField.REPS, 0, 0),
                durationDraft(duration = "0") to DraftError(DraftField.DURATION, 0, 0),
                durationDraft(duration = "86401") to DraftError(DraftField.DURATION, 0, 0),
                durationDraft(duration = "") to DraftError(DraftField.DURATION, 0, 0),
                weightDraft(rest = "-1") to DraftError(DraftField.REST, 0),
                weightDraft(rest = "3601") to DraftError(DraftField.REST, 0),
                weightDraft(rest = "90.9") to DraftError(DraftField.REST, 0),
                repsDraft(weight = "20") to DraftError(DraftField.WEIGHT, 0, 0),
                durationDraft(reps = "5") to DraftError(DraftField.REPS, 0, 0),
            )
        cases.forEachIndexed { index, (draft, expected) ->
            val errors = draft.validate()
            assertTrue("경우 $index: $draft", errors.contains(expected))
        }
    }

    @Test
    fun draftValidationAcceptsBoundaries() {
        val cases =
            listOf(
                weightDraft(name = "가".repeat(50)),
                weightDraft(weight = "0"),
                weightDraft(weight = "1000"),
                weightDraft(weight = "1.23"),
                weightDraft(weight = "1.2300"),
                weightDraft(reps = "1"),
                weightDraft(reps = "999"),
                durationDraft(duration = "1"),
                durationDraft(duration = "86400"),
                weightDraft(rest = "0"),
                weightDraft(rest = "3600"),
                weightDraft(rest = ""),
                repsDraft(),
            )
        cases.forEachIndexed { index, draft ->
            assertEquals("경우 $index: $draft", emptyList<DraftError>(), draft.validate())
        }
        assertEquals(
            null,
            weightDraft(rest = "")
                .toRequest()
                .exercises
                .single()
                .restSeconds,
        )
        assertEquals(
            90,
            weightDraft(rest = "90")
                .toRequest()
                .exercises
                .single()
                .restSeconds,
        )
    }

    /** 플랜 S15P31E101-677 T1. 무게·횟수 방식의 빈 무게는 통과하고 0kg으로 보낸다. 다른 방식의 무게 칸은 여전히 보내지 않는다 */
    @Test
    fun blankWeightSavesAsZero() {
        val draft = weightDraft(weight = "")

        assertEquals(emptyList<DraftError>(), draft.validate())
        assertEquals(
            BigDecimal.ZERO,
            draft
                .toRequest()
                .exercises
                .single()
                .targets
                .single()
                .targetWeightKg,
        )
        assertEquals(
            null,
            repsDraft()
                .toRequest()
                .exercises
                .single()
                .targets
                .single()
                .targetWeightKg,
        )
    }

    private fun weightDraft(
        name: String = "루틴",
        weight: String = "60",
        reps: String = "8",
        rest: String = "90",
        targets: List<SetTargetDraft> = listOf(SetTargetDraft(weightKg = weight, reps = reps)),
    ) = RoutineDraft(name, listOf(RoutineExerciseDraft(null, 42, RecordType.WEIGHT_REPS, WeightType.EXTERNAL, rest, targets)))

    private fun repsDraft(weight: String = "") =
        RoutineDraft(
            "루틴",
            listOf(
                RoutineExerciseDraft(
                    null,
                    42,
                    RecordType.REPS,
                    WeightType.NONE,
                    "90",
                    listOf(SetTargetDraft(weightKg = weight, reps = "10")),
                ),
            ),
        )

    private fun durationDraft(
        duration: String = "30",
        reps: String = "",
    ) = RoutineDraft(
        "루틴",
        listOf(
            RoutineExerciseDraft(
                null,
                42,
                RecordType.DURATION,
                WeightType.NONE,
                "90",
                listOf(SetTargetDraft(reps = reps, durationSeconds = duration)),
            ),
        ),
    )
}
