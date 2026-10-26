package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import java.math.BigDecimal;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 현재 몸무게(S15P31E101-230). Coaching 체중 기록이 현재 몸무게를 갖고, Member 프로필의 몸무게는 온보딩 때 입력한 시작 체중이다. 기록이 하나도
 * 없을 때만 시작 체중으로 대신한다. 최신 체중 API와 코칭 계획 계산이 같은 규칙을 쓴다.
 */
@Service
@RequiredArgsConstructor
public class LatestWeightService {

    private final WeightRecordRepository repository;
    private final MemberProfileQueryService memberProfiles;

    /** 온보딩 전이거나 없는 회원이면 비어 있다. */
    @Transactional(readOnly = true)
    public Optional<LatestWeight> latest(long memberId) {
        return memberProfiles
                .findProfile(memberId)
                .map(MemberProfileSnapshot::startWeightKg)
                .map(startWeightKg -> resolve(memberId, startWeightKg));
    }

    /** 프로필을 이미 읽은 호출자용. 가장 최근 기록, 없으면 {@code startWeightKg}. */
    @Transactional(readOnly = true)
    public LatestWeight resolve(long memberId, BigDecimal startWeightKg) {
        return repository
                .findFirstByMemberIdOrderByRecordedOnDesc(memberId)
                .map(
                        record ->
                                new LatestWeight(
                                        record.getWeight().getValue(), record.getRecordedOn()))
                .orElseGet(() -> new LatestWeight(startWeightKg, null));
    }
}
