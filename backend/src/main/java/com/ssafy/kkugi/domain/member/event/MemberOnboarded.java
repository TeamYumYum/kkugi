package com.ssafy.kkugi.domain.member.event;

import com.ssafy.kkugi.global.event.EventTopic;
import java.time.LocalDate;

/**
 * 회원이 온보딩을 마쳤다(ADR-0008, 모델 문서 2.2). 온보딩이 커밋된 뒤에만 구독자에게 전달된다. Coaching은 코칭 계획을 만들고 Growth는 꾸기를
 * 시작한다.
 *
 * <p>모든 구독자에게 발행 기록으로 전달한다(ADR-0035). Kafka를 켠 서버는 토픽을 거친다(ADR-0039). 그래서 늦게 오거나 두 번 올 수 있다. 온보딩
 * 날짜는 그사이 바뀌거나 탈퇴로 비워지지 않도록 이벤트에 싣는다. 나머지 값은 구독자가 프로필 공개 조회로 읽는다.
 *
 * @param memberId 온보딩을 마친 회원
 * @param onboardedOn 온보딩을 마친 한국 시간 날짜. 저장한 온보딩 시각의 날짜와 같다
 */
@EventTopic(name = "kkugi.member-onboarded", key = "memberId")
public record MemberOnboarded(Long memberId, LocalDate onboardedOn) {}
