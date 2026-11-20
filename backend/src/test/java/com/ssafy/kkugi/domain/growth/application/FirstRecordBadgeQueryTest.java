package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * 플랜 S15P31E101-790 D5. 저장 응답이 쓰는 "이 기록으로 받은 첫 기록 뱃지" 조회의 경계를 본다. 획득 사실을 직접 넣고 조회만 부른다. 테스트가 끝나면
 * 롤백된다.
 */
@SpringBootTest
@Transactional
class FirstRecordBadgeQueryTest {
    private static final long MEMBER = 790_451L;
    private static final long OTHER_MEMBER = 790_452L;
    private static final String DIET_FIRST = "DIET_FIRST_RECORD";
    private static final String WORKOUT_FIRST = "WORKOUT_FIRST_RECORD";
    private static final String PROTEIN = "DIET_PROTEIN_T790_451";

    /** 기록의 생성 시각이다. DB가 담는 마이크로초 자리까지 채운다 */
    private static final LocalDateTime RECORDED_AT =
            LocalDateTime.of(2026, 10, 20, 13, 0, 0, 123_456_000);

    @Autowired private FirstRecordBadgeQuery query;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        badge(DIET_FIRST, "DIET", "FIRST_RECORD", 1);
        badge(WORKOUT_FIRST, "WORKOUT", "FIRST_RECORD", 1);
        badge(PROTEIN, "DIET", "PROTEIN_G", 5);
        jdbc.update("delete from member_badge where member_id in (?, ?)", MEMBER, OTHER_MEMBER);
    }

    @Test
    void 생성_시각과_같은_시각에_받은_뱃지를_포함한다() {
        earned(MEMBER, DIET_FIRST, RECORDED_AT);

        assertThat(query.earnedSince(MEMBER, "DIET", RECORDED_AT))
                .singleElement()
                .satisfies(
                        badge -> {
                            assertThat(badge.code()).isEqualTo(DIET_FIRST);
                            assertThat(badge.category()).isEqualTo("DIET");
                            assertThat(badge.conditionKind()).isEqualTo("FIRST_RECORD");
                            assertThat(badge.earnedAt())
                                    .isEqualTo(RECORDED_AT.atOffset(ZoneOffset.ofHours(9)));
                        });
    }

    @Test
    void 생성_시각보다_늦게_받은_뱃지를_포함한다() {
        earned(MEMBER, DIET_FIRST, RECORDED_AT.plusSeconds(3));

        assertThat(query.earnedSince(MEMBER, "DIET", RECORDED_AT))
                .extracting(GrowthBadge::code)
                .containsExactly(DIET_FIRST);
    }

    @Test
    void 생성_시각보다_먼저_받은_뱃지는_담지_않는다() {
        // 1마이크로초 이른 획득이다. 이미 받은 회원이 나중에 저장한 기록에 해당한다
        earned(MEMBER, DIET_FIRST, RECORDED_AT.minusNanos(1_000));

        assertThat(query.earnedSince(MEMBER, "DIET", RECORDED_AT)).isEmpty();
    }

    @Test
    void 생성_시각이_마이크로초보다_잘아도_같은_마이크로초의_뱃지를_포함한다() {
        // 방금 저장한 기록의 생성 시각은 메모리 값이라 나노초 자리가 남을 수 있다
        earned(MEMBER, DIET_FIRST, RECORDED_AT);

        assertThat(query.earnedSince(MEMBER, "DIET", RECORDED_AT.plusNanos(700)))
                .extracting(GrowthBadge::code)
                .containsExactly(DIET_FIRST);
    }

    @Test
    void 다른_분류와_누적_뱃지와_다른_회원의_뱃지는_담지_않는다() {
        earned(MEMBER, WORKOUT_FIRST, RECORDED_AT.plusSeconds(1));
        earned(MEMBER, PROTEIN, RECORDED_AT.plusSeconds(1));
        earned(OTHER_MEMBER, DIET_FIRST, RECORDED_AT.plusSeconds(1));

        assertThat(query.earnedSince(MEMBER, "DIET", RECORDED_AT)).isEmpty();
        assertThat(query.earnedSince(MEMBER, "WORKOUT", RECORDED_AT))
                .extracting(GrowthBadge::code)
                .containsExactly(WORKOUT_FIRST);
    }

    private void badge(String code, String category, String kind, int threshold) {
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at) select ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP where not exists (select 1 from badge where code = ?)",
                code,
                code,
                code,
                category,
                kind,
                threshold,
                code);
    }

    private void earned(long memberId, String code, LocalDateTime earnedAt) {
        jdbc.update(
                "insert into member_badge (member_id, badge_id, earned_at, evidence_streak_count,"
                        + " created_at) select ?, id, ?, 0, CURRENT_TIMESTAMP from badge where code = ?",
                memberId,
                Timestamp.valueOf(earnedAt),
                code);
    }
}
