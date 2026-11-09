package com.ssafy.kkugi.domain.coaching.application;

/**
 * 서버 시작 때 한 번 도는 작업의 공통 지연(S15P31E101-579). 시작 실행은 {@code ApplicationReadyEvent} 리스너가 아니라
 * {@code @Scheduled(initialDelayString = StartupJob.DELAY)}다. 리스너는 main 스레드에서 돌고 모두 끝나야 readiness가
 * 준비되어 health가 UP이 되는데, 회원 수에 비례하는 판정이 그 자리에 있으면 배포의 health 확인(200초)을 넘긴다. 지연만 주면 Spring이 한 번만
 * 돌린다(S15P31E101-545).
 *
 * <p>지연은 설정 {@code kkugi.coaching.startup-delay-minutes}(기본 1분)다. 테스트 설정은 하루로 늘린다. 전체 테스트는 몇 분을 돌고
 * Spring 컨텍스트는 캐시되어 살아 있으므로, 1분이면 시작 작업이 테스트 중인 공유 DB에 돌아 다른 테스트의 행을 지울 수 있다(리뷰 F1).
 */
final class StartupJob {

    static final String DELAY = "${kkugi.coaching.startup-delay-minutes:1}";

    private StartupJob() {}
}
