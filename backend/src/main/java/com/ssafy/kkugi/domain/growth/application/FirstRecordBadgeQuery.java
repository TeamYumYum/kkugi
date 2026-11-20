package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.MemberBadgeRepository;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 기록 하나로 받은 첫 기록 뱃지를 읽는다(S15P31E101-790 플랜 D5).
 *
 * <p>저장 응답의 {@code newBadges}는 "이 호출이 새로 준 뱃지"가 아니라 이 조회의 결과다. 그래서 Growth 이벤트 핸들러가 먼저 지급했거나 같은 기록을
 * 재전송해도 응답이 같다. 저장 컨트롤러가 첫 기록 지급({@link FirstRecordBadgeAwarder})을 시도한 뒤에 부른다.
 *
 * <p>"이 기록으로 받았다"는 획득 시각이 기록의 생성 시각과 같거나 늦은 것으로 판단한다. 식사·운동의 생성 시각과 뱃지의 획득 시각은 모두 한국 시간 {@link
 * LocalDateTime}이다. 회원이 이미 첫 기록 뱃지를 받은 뒤에 저장한 기록은 생성 시각이 획득 시각보다 늦으므로 빈 목록이 된다.
 *
 * <p>읽기만 한다. 지급하지 않고 알리지도 않는다.
 */
@Service
@RequiredArgsConstructor
public class FirstRecordBadgeQuery {
    private final MemberBadgeRepository earned;

    /**
     * @param memberId 기록한 회원
     * @param category 기록의 분류. {@code DIET} 또는 {@code WORKOUT}
     * @param since 기록의 생성 시각(한국 시간). 같은 시각에 받은 뱃지도 포함한다
     * @return 그 분류의 첫 기록 뱃지 가운데 {@code since} 이후에 받은 것. 없으면 빈 목록
     */
    @Transactional(readOnly = true)
    public List<GrowthBadge> earnedSince(Long memberId, String category, LocalDateTime since) {
        // 획득 시각은 DB DATETIME(6)의 정밀도다. 방금 저장한 기록의 생성 시각은 메모리 값이라 마이크로초보다 잘 수 있으므로,
        // DB에서 읽은 값과 같은 정밀도로 내려 맞춘다. 내려 맞추므로 경계의 뱃지를 놓치지 않는다
        LocalDateTime boundary = since.truncatedTo(ChronoUnit.MICROS);
        return earned.findFirstRecordsEarnedSince(memberId, category, boundary).stream()
                .map(row -> GrowthBadge.awarded(row.getBadge(), row.getEarnedAt()))
                .toList();
    }
}
