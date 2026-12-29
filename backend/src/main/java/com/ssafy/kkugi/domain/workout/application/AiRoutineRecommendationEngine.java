package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationService.Result;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Candidate;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Goal;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Recommendation;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.RecommendedExercise;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Survey;
import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.PreviewExercise;
import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.PreviewRoutine;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation.StoredExercise;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation.StoredRoutine;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationRepository;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * AI 루틴 추천의 계산 부품(S15P31E101-573, 807). 등록 서비스, 작업 실행기, 기존 동기 경로가 함께 쓴다.
 *
 * <p>계산은 두 단계다. {@link #compute}는 트랜잭션 없이 프로필·후보를 읽고 AI를 부른 뒤 결과를 확인한다. 최대 55초 동안 DB 연결을 잡지 않으려는
 * 것이다. {@link #store}는 호출하는 쪽의 쓰기 트랜잭션 안에서 추천을 저장한다. 동시 저장은 유일 키 {@code (member_id,
 * week_start_date, ordinal)}가 가르고, 진 쪽은 새 트랜잭션에서 순번을 다시 센다.
 *
 * <p>Coaching을 읽지 않는다(순환). 주는 이 부품의 시계로 계산하고, 현재 체중은 앱이 보낸다.
 */
@Slf4j
@Component
public class AiRoutineRecommendationEngine {
    /** AI 계약의 후보 상한. 넘으면 AI를 부르지 않는다. */
    static final int MAX_CANDIDATES = 400;

    private static final int MAX_ROUTINES = 7;
    private static final int MAX_EXERCISES_PER_ROUTINE = 10;
    private static final int MAX_ROUTINE_NAME = 20;
    private static final int MAX_SETS = 10;

    private final AiRoutineRecommendationRepository recommendations;
    private final ExerciseRepository catalog;
    private final MemberProfileQueryService profiles;
    private final AiRoutineRecommender recommender;
    private final AiRoutinePassService passes;
    private final Clock clock;

    @Autowired
    public AiRoutineRecommendationEngine(
            AiRoutineRecommendationRepository recommendations,
            ExerciseRepository catalog,
            MemberProfileQueryService profiles,
            AiRoutineRecommender recommender,
            AiRoutinePassService passes) {
        this(
                recommendations,
                catalog,
                profiles,
                recommender,
                passes,
                Clock.system(WorkoutRecordData.SEOUL));
    }

    AiRoutineRecommendationEngine(
            AiRoutineRecommendationRepository recommendations,
            ExerciseRepository catalog,
            MemberProfileQueryService profiles,
            AiRoutineRecommender recommender,
            AiRoutinePassService passes,
            Clock clock) {
        this.recommendations = recommendations;
        this.catalog = catalog;
        this.profiles = profiles;
        this.recommender = recommender;
        this.passes = passes;
        this.clock = clock.withZone(WorkoutRecordData.SEOUL);
    }

    /** 등록 때 AI 없이 확인할 수 있는 것을 확인한다. 프로필이 없으면 403, 후보 검사에 걸리면 400, 후보가 계약 상한을 넘으면 503이다. */
    void checkRegistrable(Long memberId, Survey survey) {
        profile(memberId);
        checkCandidates(survey, candidates());
    }

    /**
     * 프로필·후보를 다시 읽고 AI를 부른 뒤 결과를 확인한다. 트랜잭션 안에서 부르지 않는다.
     *
     * @throws AiUnavailableException AI가 빈 결과를 주거나 예외를 던졌다. 다시 시도할 수 있다
     * @throws BusinessException 다시 해도 같은 실패다. 계약 밖 결과는 {@code UNAVAILABLE}, 프로필이 사라졌으면 {@code
     *     MEMBER_NOT_ONBOARDED}, 후보 검사는 {@code INVALID_INPUT}이나 {@code UNAVAILABLE}이다
     */
    Computed compute(Long memberId, Survey survey, BigDecimal weightKg) {
        MemberProfileSnapshot profile = profile(memberId);
        List<Candidate> candidates = candidates();
        checkCandidates(survey, candidates);
        Map<Long, Candidate> byId =
                candidates.stream()
                        .collect(Collectors.toMap(Candidate::exerciseId, Function.identity()));
        Recommendation recommendation;
        try {
            recommendation =
                    recommender
                            .recommend(
                                    new AiRoutineRecommender.Request(
                                            survey,
                                            new AiRoutineRecommender.Profile(
                                                    profile.gender(),
                                                    weightKg == null
                                                            ? profile.startWeightKg()
                                                            : weightKg,
                                                    profile.activityLevel()),
                                            candidates))
                            .orElse(null);
        } catch (RuntimeException e) {
            throw new AiUnavailableException(e);
        }
        if (recommendation == null) {
            throw new AiUnavailableException(null);
        }
        List<StoredRoutine> routines = verify(recommendation, byId);
        if (routines == null) {
            log.warn("AI 루틴 추천 결과가 계약 밖이라 버렸다. memberId={}", memberId);
            throw unavailable();
        }
        // 의료 안내: 불편한 곳을 고르면 늘 띄운다. 자유 입력의 수술·통증은 AI 표시로 판단한다(D54)
        boolean medicalNotice =
                recommendation.needsMedicalNotice() || !survey.discomfortAreas().isEmpty();
        return new Computed(routines, medicalNotice, recommendation.comment());
    }

    /**
     * 추천을 저장하고 ID를 돌려준다. 호출하는 쪽의 쓰기 트랜잭션 안에서 부른다.
     *
     * @param passHeld 이 작업이 이용권을 썼으면 참. 무료 5회를 넘겨 저장할 수 있다(ADR-0038)
     * @throws BusinessException 운동이 모두 꺼졌으면 {@code UNAVAILABLE}, 이용권 없이 이번 주 5회를 다 썼으면 {@code
     *     LIMIT_EXCEEDED}
     */
    Stored store(
            Long memberId, List<StoredRoutine> routines, boolean medicalNotice, boolean passHeld) {
        // AI 호출 사이에 꺼진 운동은 그 자리만 뺀다. 남는 자리가 없으면 실패로 보고 세지 않는다
        if (preview(routines, active(routines)).isEmpty()) {
            log.warn("AI 루틴 추천의 운동이 모두 꺼져 버렸다. memberId={}", memberId);
            throw unavailable();
        }
        // 주는 저장하는 시각으로 다시 정한다. 일요일 밤에 보낸 요청이 월요일에 끝나면 새 주에 센다
        LocalDateTime now = now();
        LocalDate week = weekOf(now.toLocalDate());
        long used = recommendations.countByMemberIdAndWeekStartDate(memberId, week);
        boolean free = used < AiRoutineRecommendation.WEEKLY_LIMIT;
        if (!free && !passHeld) {
            throw new BusinessException(ErrorCode.WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED);
        }
        Long id =
                recommendations
                        .saveAndFlush(
                                AiRoutineRecommendation.create(
                                        memberId,
                                        week,
                                        (int) used + 1,
                                        routines,
                                        medicalNotice,
                                        now))
                        .getId();
        return new Stored(id, free);
    }

    /** 저장한 추천을 응답 모양으로 만든다. 남은 횟수는 이번 주 무료 횟수와 이용권을 더한 값이다. 읽기 트랜잭션 안에서 부른다. */
    Result result(AiRoutineRecommendation recommendation, String comment) {
        long used =
                recommendations.countByMemberIdAndWeekStartDate(
                        recommendation.getMemberId(), weekStart());
        return new Result(
                recommendation.getId(),
                recommendation.isMedicalNotice(),
                comment,
                remaining(used) + passes.balance(recommendation.getMemberId()),
                preview(recommendation.getRoutines(), active(recommendation.getRoutines())));
    }

    LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    LocalDate weekStart() {
        return weekOf(LocalDate.now(clock));
    }

    private MemberProfileSnapshot profile(Long memberId) {
        return profiles.findProfile(memberId)
                .filter(
                        p ->
                                p.gender() != null
                                        && p.activityLevel() != null
                                        && p.startWeightKg() != null)
                .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_ONBOARDED));
    }

    /** AI의 422 조건 가운데 후보와 관계없는 것을 먼저 검사한다. 범위와 길이는 요청 검증이 본다. */
    static void checkSurvey(Survey survey) {
        if (survey.timesPerWeek() < 1
                || survey.timesPerWeek() > 7
                || hasDuplicate(survey.focusBodyParts())
                || hasDuplicate(survey.excludedBodyParts())
                || hasDuplicate(survey.discomfortAreas())
                || !Collections.disjoint(survey.focusBodyParts(), survey.excludedBodyParts())
                || (survey.goal() == Goal.CUSTOM) != filled(survey.goalNote())
                || survey.discomfortAreas().contains(AiRoutineRecommender.DiscomfortArea.CUSTOM)
                        != filled(survey.discomfortNote())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
    }

    /** 공백뿐인 직접 입력·자유 입력은 보내지 않는다. */
    static Survey withoutBlankNotes(Survey s) {
        return new Survey(
                s.timesPerWeek(),
                s.style(),
                s.goal(),
                filled(s.goalNote()) ? s.goalNote() : null,
                s.focusBodyParts(),
                s.excludedBodyParts(),
                s.discomfortAreas(),
                filled(s.discomfortNote()) ? s.discomfortNote() : null,
                s.sessionLength(),
                s.experience(),
                filled(s.freeText()) ? s.freeText() : null);
    }

    /** 빼고 나면 후보가 없거나, 집중할 부위의 후보가 없으면 400이다. 후보가 계약 상한을 넘으면 AI를 부르지 않는다. */
    private static void checkCandidates(Survey survey, List<Candidate> candidates) {
        Set<BodyPart> usable =
                candidates.stream()
                        .map(Candidate::bodyPart)
                        .filter(part -> !survey.excludedBodyParts().contains(part))
                        .collect(Collectors.toSet());
        if (usable.isEmpty() || !usable.containsAll(survey.focusBodyParts())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        if (candidates.size() > MAX_CANDIDATES) {
            log.warn(
                    "AI 루틴 추천 후보가 계약 상한을 넘어 AI를 부르지 않았다. candidates={}, limit={}",
                    candidates.size(),
                    MAX_CANDIDATES);
            throw unavailable();
        }
    }

    private List<Candidate> candidates() {
        return catalog.findAllByActiveTrueOrderByIdAsc().stream()
                .filter(
                        e ->
                                e.getRecordingPolicy() != null
                                        && e.getRecordingPolicy().getRecordType() != null)
                .map(
                        e ->
                                new Candidate(
                                        e.getId(),
                                        e.getNameKo(),
                                        e.getBodyPart(),
                                        e.getRecordingPolicy().getRecordType()))
                .toList();
    }

    /** 받은 결과를 다시 확인한다. 후보 밖 ID, D27·계약 범위 밖 값, 기록 방식과 맞지 않는 횟수·시간이 하나라도 있으면 null(전체 실패)이다. */
    static List<StoredRoutine> verify(
            Recommendation recommendation, Map<Long, Candidate> candidates) {
        List<AiRoutineRecommender.RecommendedRoutine> routines = recommendation.routines();
        if (routines == null || routines.isEmpty() || routines.size() > MAX_ROUTINES) {
            return null;
        }
        List<StoredRoutine> stored = new ArrayList<>();
        for (AiRoutineRecommender.RecommendedRoutine routine : routines) {
            if (routine == null
                    || routine.name() == null
                    || routine.name().isBlank()
                    || routine.name().codePointCount(0, routine.name().length()) > MAX_ROUTINE_NAME
                    || routine.timesPerWeek() < 1
                    || routine.timesPerWeek() > 7
                    || routine.exercises() == null
                    || routine.exercises().isEmpty()
                    || routine.exercises().size() > MAX_EXERCISES_PER_ROUTINE) {
                return null;
            }
            List<StoredExercise> exercises = new ArrayList<>();
            for (RecommendedExercise exercise : routine.exercises()) {
                Candidate candidate =
                        exercise == null ? null : candidates.get(exercise.exerciseId());
                if (candidate == null
                        || exercise.sets() < 1
                        || exercise.sets() > MAX_SETS
                        || exercise.restSeconds() < 0
                        || exercise.restSeconds() > 3600
                        || !matchesRecordType(exercise, candidate.recordType())) {
                    return null;
                }
                exercises.add(
                        new StoredExercise(
                                candidate.exerciseId(),
                                candidate.bodyPart(),
                                candidate.recordType(),
                                exercise.sets(),
                                exercise.reps(),
                                exercise.durationSeconds(),
                                exercise.restSeconds()));
            }
            stored.add(new StoredRoutine(routine.name(), routine.timesPerWeek(), exercises));
        }
        return stored;
    }

    /** 시간 기록 종목은 시간 1-86,400초만, 나머지는 횟수 1-999회만 있다(D27). */
    private static boolean matchesRecordType(RecommendedExercise e, ExerciseRecordType type) {
        if (type == ExerciseRecordType.DURATION) {
            return e.reps() == null
                    && e.durationSeconds() != null
                    && e.durationSeconds() >= 1
                    && e.durationSeconds() <= 86_400;
        }
        return e.durationSeconds() == null && e.reps() != null && e.reps() >= 1 && e.reps() <= 999;
    }

    /** 규칙 미리보기와 같은 모양. 꺼진 운동의 자리는 빼고 남은 자리는 원래 번호를 둔다. 빈 루틴은 뺀다. */
    static List<PreviewRoutine> preview(List<StoredRoutine> routines, Map<Long, Exercise> active) {
        List<PreviewRoutine> result = new ArrayList<>();
        for (int i = 0; i < routines.size(); i++) {
            StoredRoutine routine = routines.get(i);
            List<PreviewExercise> exercises = new ArrayList<>();
            for (int j = 0; j < routine.exercises().size(); j++) {
                Exercise exercise = active.get(routine.exercises().get(j).exerciseId());
                if (exercise != null) {
                    exercises.add(
                            new PreviewExercise(
                                    j + 1,
                                    exercise.getId(),
                                    exercise.getNameKo(),
                                    exercise.getBodyPart(),
                                    exercise.getRecordingPolicy().getRecordType()));
                }
            }
            if (!exercises.isEmpty()) {
                result.add(
                        new PreviewRoutine(
                                AiRoutineRecommendation.key(i),
                                routine.name(),
                                routine.timesPerWeek(),
                                exercises));
            }
        }
        return result;
    }

    Map<Long, Exercise> active(List<StoredRoutine> routines) {
        Set<Long> ids =
                routines.stream()
                        .flatMap(r -> r.exercises().stream())
                        .map(StoredExercise::exerciseId)
                        .collect(Collectors.toSet());
        return catalog.findAllById(ids).stream()
                .filter(Exercise::isActive)
                .collect(Collectors.toMap(Exercise::getId, Function.identity()));
    }

    static LocalDate weekOf(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    static int remaining(long used) {
        return (int) Math.max(0, AiRoutineRecommendation.WEEKLY_LIMIT - used);
    }

    private static boolean hasDuplicate(Collection<?> values) {
        return new HashSet<>(values).size() != values.size();
    }

    /**
     * AI 서버의 {@code str.strip()}과 같이 유니코드 공백(줄 바꿈 없는 공백 U+00A0, 전각 공백 U+3000, U+0085 포함)만 있으면 빈
     * 값이다. {@link String#isBlank()}는 U+00A0을 공백으로 보지 않아 AI 서버만 422로 거절하게 된다.
     */
    private static boolean filled(String value) {
        return value != null
                && !value.codePoints()
                        .allMatch(
                                c ->
                                        Character.isWhitespace(c)
                                                || Character.isSpaceChar(c)
                                                || c == 0x85);
    }

    static BusinessException unavailable() {
        return new BusinessException(ErrorCode.WORKOUT_AI_RECOMMENDATION_UNAVAILABLE);
    }

    /**
     * 저장한 추천.
     *
     * @param free 무료 횟수로 저장했으면 참. 이용권을 쓴 작업이 주가 바뀌어 무료로 저장되면 이용권을 돌려준다
     */
    record Stored(long recommendationId, boolean free) {}

    /** 확인을 마친 AI 결과. 설명은 길이와 관계없이 그대로 둔다. */
    record Computed(List<StoredRoutine> routines, boolean medicalNotice, String comment) {}

    /** AI가 빈 결과를 주거나 예외를 던졌다. 같은 작업을 다시 시도할 수 있다. */
    static final class AiUnavailableException extends RuntimeException {
        AiUnavailableException(Throwable cause) {
            super("AI 루틴 추천을 받지 못했다", cause);
        }
    }
}
