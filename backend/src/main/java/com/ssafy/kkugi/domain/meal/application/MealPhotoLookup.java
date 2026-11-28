package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.domain.meal.model.MealPhotoReference;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 식사가 가리키는 사진 인식을 읽어 사진과 원본 인식의 읽기 값을 만든다. 사진 인식은 식사의 회원 것만 읽는다(REQ-NF-02). */
@Component
@RequiredArgsConstructor
class MealPhotoLookup {

    private final MealPhotoRecognitionRepository repository;
    private final MealPhotoUrls photoUrls;

    /** 사진 없는 식사면 없다. */
    MealPhotoView photoOf(Meal meal) {
        if (!meal.hasPhoto()) {
            return null;
        }
        MealPhotoRecognition recognition =
                repository
                        .findByIdAndMemberId(meal.getPhotoRecognitionId(), meal.getMemberId())
                        .orElseThrow(() -> missing(meal));
        return view(recognition, meal);
    }

    /** 식사가 가리키는 사진 인식의 영역별 후보 수. 저장 재시도와 수정에서 항목의 후보를 확인할 때 쓴다. 사진 없는 식사면 없다. */
    MealPhotoReference referenceOf(Meal meal) {
        if (!meal.hasPhoto()) {
            return null;
        }
        return repository
                .findByIdAndMemberId(meal.getPhotoRecognitionId(), meal.getMemberId())
                .map(MealPhotoReference::of)
                .orElseThrow(() -> missing(meal));
    }

    /** 여러 식사의 사진 인식을 한 번에 읽는다. 돌려준 함수는 사진 없는 식사에 없음을 준다. */
    Function<Meal, MealPhotoView> photosOf(long memberId, List<Meal> meals) {
        List<Long> ids =
                meals.stream().filter(Meal::hasPhoto).map(Meal::getPhotoRecognitionId).toList();
        Map<Long, MealPhotoRecognition> recognitions =
                ids.isEmpty()
                        ? Map.of()
                        : repository.findByIdInAndMemberId(ids, memberId).stream()
                                .collect(
                                        Collectors.toMap(
                                                MealPhotoRecognition::getId, Function.identity()));
        return meal -> {
            if (!meal.hasPhoto()) {
                return null;
            }
            MealPhotoRecognition recognition = recognitions.get(meal.getPhotoRecognitionId());
            if (recognition == null) {
                throw missing(meal);
            }
            return view(recognition, meal);
        };
    }

    /**
     * 보관해 둔 사진 읽기 값의 주소를 지금 다시 서명한다. presigned URL은 유효 시간이 지나면 열리지 않으므로, 멱등 재생처럼 예전에 만든 읽기 값을 다시
     * 돌려줄 때 부른다. 객체 키는 사진 인식이 가리키는 사진에서 다시 읽는다. 회원의 사진 인식이 아니거나 S3로 옮기기 전 사진이면 주소가 없다.
     */
    MealPhotoView withFreshUrl(long memberId, MealPhotoView photo) {
        if (photo == null) {
            return null;
        }
        String url =
                repository
                        .findByIdAndMemberId(photo.recognitionId(), memberId)
                        .map(recognition -> photoUrls.of(recognition.getPhoto()))
                        .orElse(null);
        return photo.withPhotoUrl(url);
    }

    private MealPhotoView view(MealPhotoRecognition recognition, Meal meal) {
        return MealPhotoView.of(recognition, meal.getItems(), photoUrls.of(recognition.getPhoto()));
    }

    // 식사는 자기 회원의 사진 인식으로만 만들어지고 사진 인식은 지우지 않으므로 생기지 않는다
    private static IllegalStateException missing(Meal meal) {
        return new IllegalStateException("식사가 가리키는 사진 인식이 없다. mealId=" + meal.getId());
    }
}
