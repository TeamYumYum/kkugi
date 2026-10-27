package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.MemberStatus;
import java.time.Duration;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 탈퇴 회원 데이터 정리 작업의 대상 회원(REQ-MEMBER-10, Q-NF-04, S15P31E101-290). Meal·Workout·Coaching·Growth가 매일
 * 이 조회로 최근에 탈퇴한 회원을 읽고 자기 데이터를 다시 정리한다. 탈퇴 처리보다 늦게 커밋된 쓰기와 실패한 탈퇴 처리를 공개한 처리 기간(탈퇴 후 최대 2일) 안에 메우기
 * 위해서다.
 *
 * <p>정리 창은 이 한 곳에만 둔다. 컨텍스트마다 같은 값을 따로 두면 서로 어긋날 수 있다. 창이 공개 기간보다 길어서, 한 회원이 창 안에 머무는 동안 매일 다시
 * 처리된다. 실패한 회원도 창이 끝날 때까지 매일 다시 시도된다.
 */
@Service
@RequiredArgsConstructor
public class WithdrawnMembers {

    /** 탈퇴 시각이 지금부터 이 기간 안이면 정리 대상이다. */
    static final Duration CLEANUP_WINDOW = Duration.ofDays(7);

    private final MemberRepository memberRepository;
    private final MemberClock clock;

    /** 정리 창 안에 탈퇴한 회원의 ID를 오름차순으로 돌려준다. 활동 회원과 온보딩 전 회원은 들어가지 않는다. */
    @Transactional(readOnly = true)
    public List<Long> idsInCleanupWindow() {
        return memberRepository.findIdsByStatusSince(
                MemberStatus.DEACTIVATED, clock.now().minus(CLEANUP_WINDOW));
    }
}
