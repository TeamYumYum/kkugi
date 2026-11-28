package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;

import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationJobService.Job;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Experience;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Goal;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.SessionLength;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Style;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Survey;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 플랜 S15P31E101-807 T13을 서비스 수준에서 본다(리뷰 R1 F2, R2 F3). 두 등록이 사전 확인(같은 키 조회, 진행 중 수, 한도)을 모두 지난 뒤
 * INSERT 직전에서 만나게 해, {@link AiRoutineRecommendationJobService#register}의 유일 키 충돌 분기를 정해진 순서로 지난다.
 *
 * <p>만나는 자리는 사전 확인 다음, INSERT 바로 앞에서 불리는 {@code engine.checkRegistrable}이다. 이 메서드를 spy로 감싸 두 호출이
 * 장벽에서 모두 만난 뒤에야 INSERT로 간다. 그래서 두 등록은 상대가 커밋하기 전의 상태로 사전 확인을 지났고, 진 쪽의 결과(409 또는 같은 작업)는 catch
 * 분기에서만 나올 수 있다. 장벽을 지난 호출 수가 2인지로 이를 확인한다.
 *
 * <p>Docker가 필요하므로 기본 빌드에서 빼고 {@code ./gradlew mysqlTest}로 돌린다. 작업은 실행하지 않으므로 워커를 끈다.
 */
@Tag("mysql")
@Testcontainers
@SpringBootTest
@TestPropertySource(
        properties = {
            "spring.flyway.enabled=true",
            "spring.jpa.hibernate.ddl-auto=none",
            "kkugi.worker.ai-routine.enabled=false"
        })
class AiRoutineRecommendationJobRegisterIT {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final long A = 98_271L;
    private static final long WAIT_SECONDS = 20;
    private static final Survey SURVEY =
            new Survey(
                    3,
                    Style.ANY,
                    Goal.HEALTH,
                    null,
                    List.of(),
                    List.of(),
                    List.of(),
                    null,
                    SessionLength.FROM_45_TO_60,
                    Experience.NONE,
                    "무릎 수술을 했다");

    @Autowired AiRoutineRecommendationJobService jobs;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean AiRoutineRecommendationEngine engine;
    @MockitoBean AiRoutineRecommender recommender;
    @MockitoBean MemberProfileQueryService profiles;

    /** 사전 확인을 지나 INSERT 직전에서 만난 등록 수. */
    private final AtomicInteger metBeforeInsert = new AtomicInteger();

    @BeforeEach
    void setUp() {
        given(profiles.findProfile(anyLong()))
                .willReturn(
                        Optional.of(
                                new MemberProfileSnapshot(
                                        "FEMALE",
                                        null,
                                        null,
                                        new BigDecimal("60.0"),
                                        "MAINTAIN",
                                        "MODERATE")));
        CyclicBarrier beforeInsert = new CyclicBarrier(2);
        doAnswer(
                        invocation -> {
                            beforeInsert.await(WAIT_SECONDS, TimeUnit.SECONDS);
                            metBeforeInsert.incrementAndGet();
                            return invocation.callRealMethod();
                        })
                .when(engine)
                .checkRegistrable(anyLong(), any());
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from ai_routine_recommendation_job where member_id = ?", A);
    }

    @Test
    void 다른_등록_키_두_개가_동시에_오면_하나는_작업을_받고_하나는_409() throws Exception {
        CompletableFuture<Object> first =
                CompletableFuture.supplyAsync(() -> registerOrError(UUID.randomUUID()));
        CompletableFuture<Object> second =
                CompletableFuture.supplyAsync(() -> registerOrError(UUID.randomUUID()));

        List<Object> outcomes =
                List.of(
                        first.get(WAIT_SECONDS, TimeUnit.SECONDS),
                        second.get(WAIT_SECONDS, TimeUnit.SECONDS));

        // 둘 다 사전 확인을 지났다. 그러므로 409는 유일 키 충돌을 잡은 catch 분기에서 났다
        assertThat(metBeforeInsert).hasValue(2);
        assertThat(outcomes).hasOnlyElementsOfTypes(Job.class, ErrorCode.class);
        assertThat(outcomes).filteredOn(Job.class::isInstance).hasSize(1);
        assertThat(outcomes)
                .filteredOn(ErrorCode.class::isInstance)
                .containsExactly(ErrorCode.WORKOUT_AI_RECOMMENDATION_IN_PROGRESS);
        assertThat(activeCount()).isEqualTo(1);
        assertThat(jobCount()).isEqualTo(1);
    }

    @Test
    void 같은_등록_키_두_개가_동시에_오면_둘_다_같은_작업을_받는다() throws Exception {
        UUID key = UUID.randomUUID();
        CompletableFuture<Object> first = CompletableFuture.supplyAsync(() -> registerOrError(key));
        CompletableFuture<Object> second =
                CompletableFuture.supplyAsync(() -> registerOrError(key));

        Object a = first.get(WAIT_SECONDS, TimeUnit.SECONDS);
        Object b = second.get(WAIT_SECONDS, TimeUnit.SECONDS);

        // 둘 다 사전 확인의 같은 키 조회를 비어 있는 채로 지났다. 그러므로 진 쪽은 catch 분기의 다시 찾기로 같은 작업을 받았다
        assertThat(metBeforeInsert).hasValue(2);
        assertThat(a).isInstanceOf(Job.class);
        assertThat(b).isInstanceOf(Job.class);
        assertThat(((Job) a).jobId()).isEqualTo(((Job) b).jobId());
        assertThat(jobCount()).isEqualTo(1);
    }

    /** 등록하고 작업을 돌려준다. 업무 오류면 그 오류 코드를 돌려준다. */
    private Object registerOrError(UUID key) {
        try {
            return jobs.register(A, key, SURVEY, new BigDecimal("70.0"));
        } catch (BusinessException e) {
            return e.getErrorCode();
        }
    }

    private long activeCount() {
        return jdbc.queryForObject(
                "select count(*) from ai_routine_recommendation_job"
                        + " where member_id = ? and status in ('PENDING', 'RUNNING')",
                Long.class,
                A);
    }

    private long jobCount() {
        return jdbc.queryForObject(
                "select count(*) from ai_routine_recommendation_job where member_id = ?",
                Long.class,
                A);
    }
}
