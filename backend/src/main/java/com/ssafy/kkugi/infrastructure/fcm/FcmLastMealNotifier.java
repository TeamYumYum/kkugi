package com.ssafy.kkugi.infrastructure.fcm;

import com.ssafy.kkugi.domain.coaching.application.LastMealNotifier;
import java.time.LocalDate;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 실제 발송은 FcmNotifier가 커밋 뒤에 수행한다(S15P31E101-476 D7). */
@Component
@RequiredArgsConstructor
class FcmLastMealNotifier implements LastMealNotifier {
    private final FcmNotifier notifier;

    @Override
    public void notifyRecommendation(Long memberId, LocalDate date, String foodName) {
        notifyRecommendation(memberId, date, foodName, false);
    }

    @Override
    public void notifyRecommendation(
            Long memberId, LocalDate date, String foodName, boolean lightDinner) {
        notifier.send(
                memberId,
                new PushMessage(
                        "LAST_MEAL:" + date,
                        "오늘의 마지막 끼니",
                        lightDinner ? "칼로리가 얼마 남지 않아 가벼운 음식을 추천해요" : foodName + " 어때요?",
                        Map.of("type", "LAST_MEAL", "date", date.toString())));
    }
}
