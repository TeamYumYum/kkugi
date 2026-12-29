package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeightKg;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 온보딩 때 입력한 시작 체중을 첫 체중 기록으로 남긴다(S15P31E101-230). 시작 체중은 Member 프로필 공개 조회로 읽는다. 온보딩한 날 회원이 이미 기록했으면
 * 그대로 둔다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StartWeightService {

    private final WeightRecordWriter writer;
    private final MemberProfileQueryService memberProfiles;

    /**
     * 온보딩 전이거나 없는 회원이면 아무것도 하지 않는다. 회원의 같은 날 기록과 동시에 써서 유일 제약에 걸리면 이미 기록이 있는 것이므로 건너뛴다.
     *
     * @param onboardedOn 온보딩을 마친 한국 시간 날짜. 이 날짜의 기록으로 남긴다
     * @return 새로 기록했으면 true
     */
    public boolean recordStartWeight(long memberId, LocalDate onboardedOn) {
        return memberProfiles
                .findProfile(memberId)
                .map(
                        profile ->
                                recordIfAbsent(
                                        memberId,
                                        WeightKg.of(profile.startWeightKg()),
                                        onboardedOn))
                .orElse(false);
    }

    private boolean recordIfAbsent(long memberId, WeightKg weight, LocalDate onboardedOn) {
        try {
            return writer.recordStartIfAbsent(memberId, weight, onboardedOn);
        } catch (DataIntegrityViolationException e) {
            log.info("같은 날 체중 기록이 먼저 저장되어 시작 체중 기록을 건너뛴다. memberId={}", memberId, e);
            return false;
        }
    }
}
