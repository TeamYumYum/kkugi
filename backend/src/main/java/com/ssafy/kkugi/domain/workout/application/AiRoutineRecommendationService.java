package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Candidate;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Goal;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Recommendation;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.RecommendedExercise;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Survey;
import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.PreviewExercise;
import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.PreviewRoutine;
import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.SaveRoutine;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation.StoredExercise;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation.StoredRoutine;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationRepository;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.Routine;
import com.ssafy.kkugi.domain.workout.model.RoutineRecommender.RecommendedRoutine;
import com.ssafy.kkugi.domain.workout.model.RoutineRecommender.RecommendedSet;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 설문 기반 AI 루틴 추천(REQ-WORKOUT-01, D54, S15P31E101-573). 회원마다 한 주(한국 시간 월요일 시작)에 5번까지 받는다. 추천을 저장했을
 * 때만 센다. AI 실패·시간 초과·결과 확인 실패는 세지 않는다.
 *
 * <p>추천 받기는 세 단계다. 횟수 확인(읽기) → 프로필·후보 읽기와 AI 호출(트랜잭션 없음, 최대 55초 동안 DB 연결을 잡지 않는다) → 저장(쓰기 트랜잭션). 동시
 * 요청은 유일 키 {@code (member_id, week_start_date, ordinal)}가 가른다. 진 쪽은 새 트랜잭션에서 순번을 다시 센다. 그래서 횟수가 남아
 * 있으면 동시 요청이 모두 성공하고, 다시 센 순번이 5를 넘을 때만 429다(플랜 결정 8·9).
 *
 * <p>Coaching을 읽지 않는다(순환). 주는 이 서비스의 시계로 계산하고, 현재 체중은 앱이 보낸다(플랜 결정 7·14).
 */
@Slf4j
@Service
public class AiRoutineRecommendationService {
    /** AI 계약의 후보 상한. 넘으면 AI를 부르지 않는다(플랜 결정 15). */
    static final int MAX_CANDIDATES = 400;

    /** 유일 키 충돌 뒤 다시 저장하는 횟수. 한 주의 순번이 5개라 그 이상 충돌할 수 없다. */
    private static final int MAX_STORE_RETRIES = 5;

    private static final int MAX_ROUTINES = 7;
    private static final int MAX_EXERCISES_PER_ROUTINE = 10;
    private static final int MAX_ROUTINE_NAME = 20;
    private static final int MAX_SETS = 10;

    private final AiRoutineRecommendationRepository recommendations;
    private final ExerciseRepository catalog;
    private final MemberProfileQueryService profiles;
    private final AiRoutineRecommender recommender;
    private final RoutineRecommendationService ruleRecommendations;
    private final TransactionTemplate writeTx;
    private final Clock clock;

    // ponytail: 서버(JVM)마다 따로 센다. 블루그린 전환 중에는 두 서버가 한 번씩 받을 수 있고, 그때는 유일 키가 횟수를 지킨다. 받아들인다
    private final Set<Long> inProgress = ConcurrentHashMap.newKeySet();

    @Autowired
    public AiRoutineRecommendationService(
            AiRoutineRecommendationRepository recommendations,
            ExerciseRepository catalog,
            MemberProfileQueryService profiles,
            AiRoutineRecommender recommender,
            RoutineRecommendationService ruleRecommendations,
            PlatformTransactionManager transactionManager) {
        this(
                recommendations,
                catalog,
                profiles,
                recommender,
                ruleRecommendations,
                transactionManager,
                Clock.system(WorkoutRecordData.SEOUL));
    }

    AiRoutineRecommendationService(
            AiRoutineRecommendationRepository recommendations,
            ExerciseRepository catalog,
            MemberProfileQueryService profiles,
            AiRoutineRecommender recommender,
            RoutineRecommendationService ruleRecommendations,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.recommendations = recommendations;
        this.catalog = catalog;
        this.profiles = profiles;
        this.recommender = recommender;
        this.ruleRecommendations = ruleRecommendations;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.clock = clock.withZone(WorkoutRecordData.SEOUL);
    }

    /** 이번 주 사용 현황. 다음 초기화는 다음 월요일 0시(한국 시간)다. */
    @Transactional(readOnly = true)
    public Usage usage(Long memberId) {
        LocalDate week = weekStart();
        List<AiRoutineRecommendation> used =
                recommendations.findAllByMemberIdAndWeekStartDateOrderByOrdinalAsc(memberId, week);
        return new Usage(
                used.size(),
                remaining(used.size()),
                week.plusWeeks(1).atStartOfDay(WorkoutRecordData.SEOUL).toOffsetDateTime(),
                used.stream()
                        .map(r -> new UsageItem(r.getId(), offset(r.getCreatedAt())))
                        .toList());
    }

    /**
     * 설문으로 추천을 받는다. 트랜잭션을 열지 않는다. AI 호출 동안 DB 연결을 잡지 않으려고, 저장만 {@link #store}가 새 트랜잭션에서 한다.
     *
     * @param weightKg 앱이 보낸 현재 체중. null이면 프로필의 시작 체중을 쓴다
     */
    public Result recommend(Long memberId, Survey request, BigDecimal weightKg) {
        checkSurvey(request);
        // 같은 회원의 추천은 한 번에 하나만 만든다. 남은 1회에 여러 요청이 와 LLM을 여러 번 부르지 않게 한다(리뷰 R2 F2)
        if (!inProgress.add(memberId)) {
            throw new BusinessException(ErrorCode.WORKOUT_AI_RECOMMENDATION_IN_PROGRESS);
        }
        try {
            return recommendOnce(memberId, withoutBlankNotes(request), weightKg);
        } finally {
            inProgress.remove(memberId);
        }
    }

    private Result recommendOnce(Long memberId, Survey survey, BigDecimal weightKg) {
        LocalDate week = weekStart();
        if (recommendations.countByMemberIdAndWeekStartDate(memberId, week)
                >= AiRoutineRecommendation.WEEKLY_LIMIT) {
            throw new BusinessException(ErrorCode.WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED);
        }
        MemberProfileSnapshot profile =
                profiles.findProfile(memberId)
                        .filter(
                                p ->
                                        p.gender() != null
                                                && p.activityLevel() != null
                                                && p.startWeightKg() != null)
                        .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_ONBOARDED));
        List<Candidate> candidates = candidates();
        checkCandidates(survey, candidates);

        Map<Long, Candidate> byId =
                candidates.stream()
                        .collect(Collectors.toMap(Candidate::exerciseId, Function.identity()));
        Recommendation recommendation =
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
                        .orElseThrow(AiRoutineRecommendationService::unavailable);
        List<StoredRoutine> routines = verify(recommendation, byId);
        if (routines == null) {
            log.warn("AI 루틴 추천 결과가 계약 밖이라 버렸다. memberId={}", memberId);
            throw unavailable();
        }
        // 의료 안내: 불편한 곳을 고르면 늘 띄운다. 자유 입력의 수술·통증은 AI 표시로 판단한다(D54)
        boolean medicalNotice =
                recommendation.needsMedicalNotice() || !survey.discomfortAreas().isEmpty();
        for (int retry = 0; ; retry++) {
            try {
                Result result =
                        writeTx.execute(
                                status ->
                                        store(
                                                memberId,
                                                routines,
                                                medicalNotice,
                                                recommendation.comment()));
                return result;
            } catch (DataIntegrityViolationException e) {
                // 같은 순번을 다른 요청이 먼저 저장했다. 새 트랜잭션에서 다시 센다
                if (retry >= MAX_STORE_RETRIES) {
                    throw e;
                }
            }
        }
    }

    /** 만든 추천을 다시 본다. 설명은 저장하지 않으므로 없다. 다른 회원의 추천은 없는 추천과 같다. */
    @Transactional(readOnly = true)
    public Result get(Long memberId, Long recommendationId) {
        AiRoutineRecommendation recommendation = owned(memberId, recommendationId);
        long used = recommendations.countByMemberIdAndWeekStartDate(memberId, weekStart());
        return new Result(
                recommendation.getId(),
                recommendation.isMedicalNotice(),
                null,
                remaining(used),
                preview(recommendation.getRoutines(), active(recommendation.getRoutines())));
    }

    /**
     * 고른 루틴을 규칙 추천과 같은 규칙으로 저장한다(REQ-WORKOUT-32, 플랜 결정 18-20). AI 결과에는 기본·보조 구분이 없어 보조 자리로 본다. 같은
     * 추천을 여러 번 저장할 수 있다.
     */
    @Transactional
    public List<Routine> save(Long memberId, Long recommendationId, List<SaveRoutine> selected) {
        List<StoredRoutine> routines = owned(memberId, recommendationId).getRoutines();
        Map<String, RecommendedRoutine> templates = new HashMap<>();
        for (int i = 0; i < routines.size(); i++) {
            StoredRoutine routine = routines.get(i);
            String key = AiRoutineRecommendation.key(i);
            templates.put(
                    key,
                    new RecommendedRoutine(
                            key,
                            routine.name(),
                            routine.timesPerWeek(),
                            routine.exercises().stream()
                                    .map(AiRoutineRecommendationService::slot)
                                    .toList()));
        }
        return ruleRecommendations.save(
                memberId, selected, (key, goal) -> Optional.ofNullable(templates.get(key)));
    }

    private Result store(
            Long memberId, List<StoredRoutine> routines, boolean medicalNotice, String comment) {
        // AI 호출 사이에 꺼진 운동은 그 자리만 뺀다. 남는 자리가 없으면 실패로 보고 세지 않는다
        List<PreviewRoutine> preview = preview(routines, active(routines));
        if (preview.isEmpty()) {
            log.warn("AI 루틴 추천의 운동이 모두 꺼져 버렸다. memberId={}", memberId);
            throw unavailable();
        }
        // 주는 저장하는 시각으로 다시 정한다. 일요일 밤에 보낸 요청이 월요일에 끝나면 새 주에 센다
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate week = weekOf(now.toLocalDate());
        long used = recommendations.countByMemberIdAndWeekStartDate(memberId, week);
        if (used >= AiRoutineRecommendation.WEEKLY_LIMIT) {
            throw new BusinessException(ErrorCode.WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED);
        }
        int ordinal = (int) used + 1;
        AiRoutineRecommendation saved =
                recommendations.saveAndFlush(
                        AiRoutineRecommendation.create(
                                memberId, week, ordinal, routines, medicalNotice, now));
        return new Result(saved.getId(), medicalNotice, comment, remaining(ordinal), preview);
    }

    /** AI의 422 조건 가운데 후보와 관계없는 것을 먼저 검사한다(플랜 결정 16). 범위와 길이는 요청 검증이 본다. */
    private static void checkSurvey(Survey survey) {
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
    private static Survey withoutBlankNotes(Survey s) {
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

    /**
     * 받은 결과를 다시 확인한다(플랜 결정 17). 후보 밖 ID, D27·계약 범위 밖 값, 기록 방식과 맞지 않는 횟수·시간이 하나라도 있으면 null(전체 실패)이다.
     */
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
    private static List<PreviewRoutine> preview(
            List<StoredRoutine> routines, Map<Long, Exercise> active) {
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

    private Map<Long, Exercise> active(List<StoredRoutine> routines) {
        Set<Long> ids =
                routines.stream()
                        .flatMap(r -> r.exercises().stream())
                        .map(StoredExercise::exerciseId)
                        .collect(Collectors.toSet());
        return catalog.findAllById(ids).stream()
                .filter(Exercise::isActive)
                .collect(Collectors.toMap(Exercise::getId, Function.identity()));
    }

    /** 저장 규칙의 자리. 세트마다 AI의 같은 값이고 보조 자리다(플랜 결정 19). */
    private static com.ssafy.kkugi.domain.workout.model.RoutineRecommender.RecommendedExercise slot(
            StoredExercise exercise) {
        return new com.ssafy.kkugi.domain.workout.model.RoutineRecommender.RecommendedExercise(
                null,
                exercise.bodyPart(),
                exercise.recordType(),
                false,
                exercise.restSeconds(),
                Collections.nCopies(
                        exercise.sets(),
                        new RecommendedSet(exercise.reps(), exercise.durationSeconds())));
    }

    private AiRoutineRecommendation owned(Long memberId, Long recommendationId) {
        return recommendations
                .findByIdAndMemberId(recommendationId, memberId)
                .orElseThrow(
                        () -> new BusinessException(ErrorCode.WORKOUT_AI_RECOMMENDATION_NOT_FOUND));
    }

    private LocalDate weekStart() {
        return weekOf(LocalDate.now(clock));
    }

    private static LocalDate weekOf(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static OffsetDateTime offset(LocalDateTime seoul) {
        return seoul.atZone(WorkoutRecordData.SEOUL).toOffsetDateTime();
    }

    private static int remaining(long used) {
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

    private static BusinessException unavailable() {
        return new BusinessException(ErrorCode.WORKOUT_AI_RECOMMENDATION_UNAVAILABLE);
    }

    /** 추천 결과. {@code comment}는 추천 받기 응답에만 있고 다시 보기에서는 null이다. */
    public record Result(
            Long recommendationId,
            boolean needsMedicalNotice,
            String comment,
            int remainingCount,
            List<PreviewRoutine> routines) {}

    public record Usage(
            int usedCount,
            int remainingCount,
            OffsetDateTime resetsAt,
            List<UsageItem> recommendations) {}

    public record UsageItem(Long recommendationId, OffsetDateTime createdAt) {}
}
