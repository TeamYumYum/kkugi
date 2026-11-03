package com.ssafy.kkugi.infrastructure.fcm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.application.CoachingMemberEraser;
import com.ssafy.kkugi.domain.coaching.application.WeeklyReportNotificationService;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReport;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Comment;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.CommentSource;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Diet;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.DietLevel;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Nutrients;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Weight;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.WeightTrend;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Workout;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.WorkoutLevel;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportRepository;
import com.ssafy.kkugi.domain.member.application.MemberDevices;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-460 T15. 알림 표시를 저장하는 트랜잭션이 롤백되면 보내지 않는다. 커밋되면 키와 주 월요일을 실어 보낸다.
@SpringBootTest
class FcmWeeklyReportNotifierTest {

    private static final long MEMBER = 94_701L;
    private static final LocalDate LAST_WEEK =
            LocalDate.now(ZoneId.of("Asia/Seoul"))
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    .minusWeeks(1);

    @Autowired private WeeklyReportNotificationService service;
    @Autowired private WeeklyReportRepository reports;
    @Autowired private CoachingMemberEraser eraser;
    @Autowired private PlatformTransactionManager transactionManager;
    @MockitoBean private FcmClient client;
    @MockitoBean private MemberDevices memberDevices;

    @BeforeEach
    void setUp() {
        given(client.enabled()).willReturn(true);
        given(memberDevices.tokensOf(anyLong())).willReturn(List.of("token-1"));
        reports.saveAndFlush(
                WeeklyReport.of(
                        MEMBER,
                        LAST_WEEK,
                        LAST_WEEK,
                        new WeeklyReportContent(
                                WeeklyReportContent.VERSION,
                                new Diet(7, 0, 0, null, null, DietLevel.NO_RECORD),
                                new Nutrients(null, null, null, null),
                                new Workout(null, null, WorkoutLevel.NO_GOAL),
                                new Weight(null, null, null, WeightTrend.NO_RECORD),
                                new Comment("기록해 봐요.", CommentSource.FIXED))));
    }

    @AfterEach
    void cleanUp() {
        eraser.erase(MEMBER);
    }

    // T15
    @Test
    void 롤백되면_보내지_않고_커밋되면_보낸다() throws Exception {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            service.notifyLastWeek();
                            status.setRollbackOnly();
                        });

        verify(client, after(500).never()).send(anyList(), anyMap());
        assertThat(
                        reports.findByMemberIdAndWeekStartDate(MEMBER, LAST_WEEK)
                                .orElseThrow()
                                .isNotified())
                .isFalse();

        service.notifyLastWeek();

        verify(client, timeout(5000))
                .send(
                        eq(List.of("token-1")),
                        eq(
                                Map.of(
                                        PushMessage.FIELD_MEMBER_ID,
                                        String.valueOf(MEMBER),
                                        PushMessage.FIELD_KEY,
                                        "WEEKLY_REPORT:" + LAST_WEEK,
                                        PushMessage.FIELD_TITLE,
                                        FcmWeeklyReportNotifier.TITLE,
                                        PushMessage.FIELD_BODY,
                                        FcmWeeklyReportNotifier.BODY,
                                        FcmWeeklyReportNotifier.FIELD_WEEK_START_DATE,
                                        LAST_WEEK.toString())));
    }

    @Test
    void 알림_키와_본문에는_숫자_대신_주_월요일만_싣는다() {
        PushMessage message = FcmWeeklyReportNotifier.messageOf(LocalDate.of(2026, 11, 9));

        assertThat(message.key()).isEqualTo("WEEKLY_REPORT:2026-11-09");
        assertThat(message.extra()).containsExactlyEntriesOf(Map.of("weekStartDate", "2026-11-09"));
        assertThat(message.title() + message.body()).doesNotContainPattern("[0-9]");
    }
}
