package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.domain.meal.model.RecognitionFailure;
import java.math.BigDecimal;
import java.util.List;

/**
 * 사진에서 음식을 알아보는 포트. 사진 인식 유스케이스가 소유하고, 구현은 공통 {@code infrastructure/ai}가 FastAPI {@code POST
 * /ai/vision}으로 한다(ADR-0011, API 규약 12장). 인식기는 음식 이름만 알려 주고, 양과 영양은 Meal이 음식 목록에서 가져온다(Q-MEAL-05).
 */
public interface FoodPhotoRecognizer {

    /**
     * 사진 한 장을 인식한다. 정한 시간 안에 끝나지 않거나 인식 서버가 실패해도 예외를 던지지 않고 {@link Failed}를 돌려준다.
     *
     * @param photo 형식을 확인한 사진 바이트
     * @param format 사진 형식
     */
    Result recognize(byte[] photo, PhotoFormat format);

    /** 인식 결과. 성공이나 실패 둘 중 하나다. */
    sealed interface Result permits Recognized, Failed {}

    /**
     * 인식 서버가 돌려준 결과 그대로다. 영역 번호, 후보 수와 순위, 이름 중복 같은 계약은 사진 인식 애그리거트가 확인한다.
     *
     * @param modelName 등록 모델 이름
     * @param modelVersion 레지스트리 버전
     * @param modelStage 레지스트리 stage. 없을 수 있다
     * @param regions 음식이 있는 영역. 1단계는 사진 전체 영역 하나다(S15P31E101-660)
     */
    record Recognized(
            String modelName,
            String modelVersion,
            String modelStage,
            List<RecognizedRegion> regions)
            implements Result {

        public Recognized {
            regions = List.copyOf(regions);
        }
    }

    /**
     * 음식 하나가 있는 영역과 그 음식의 대안 후보.
     *
     * @param regionNo 영역 번호. 1부터 이어진다
     * @param box 영역의 상자. 사진 전체 영역이면 없다
     * @param foods 확률 내림차순 대안 후보
     */
    record RecognizedRegion(int regionNo, Box box, List<RecognizedFood> foods) {

        public RecognizedRegion {
            foods = List.copyOf(foods);
        }

        /** 사진 전체를 한 음식으로 인식한 영역. */
        public static RecognizedRegion wholePhoto(List<RecognizedFood> foods) {
            return new RecognizedRegion(1, null, foods);
        }
    }

    /** 사진의 너비와 높이를 1로 본 영역 상자. 범위는 사진 인식 애그리거트가 확인한다. */
    record Box(BigDecimal x, BigDecimal y, BigDecimal width, BigDecimal height) {}

    /** 인식하지 못했다. 사진은 그대로 보관한다(Q-MEAL-18). */
    record Failed(RecognitionFailure reason) implements Result {}

    /**
     * 인식 서버가 영역에서 찾은 음식 후보 하나.
     *
     * @param rank 영역 안의 확률 순위. 1이 가장 높다
     * @param code 모델의 음식 분류 코드
     * @param name 음식 이름. Meal은 이 이름과 글자가 같은 음식을 음식 목록에서 찾는다
     * @param confidence 확률. 회원에게 보내지 않는다
     */
    record RecognizedFood(int rank, String code, String name, BigDecimal confidence) {}
}
