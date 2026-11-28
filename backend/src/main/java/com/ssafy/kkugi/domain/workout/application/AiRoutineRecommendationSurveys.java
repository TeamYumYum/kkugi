package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.DiscomfortArea;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Experience;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Goal;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.SessionLength;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Style;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Survey;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 설문과 작업 행의 JSON 칸 사이를 바꾼다(S15P31E101-807). 작업 entity는 설문 모양을 모르고 {@code Map}으로만 둔다. 값 이름은 enum 이름
 * 그대로이고, 비어 있는 직접 입력은 칸을 두지 않는다.
 */
public final class AiRoutineRecommendationSurveys {
    private AiRoutineRecommendationSurveys() {}

    public static Map<String, Object> toMap(Survey survey) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("timesPerWeek", survey.timesPerWeek());
        map.put("style", survey.style().name());
        map.put("goal", survey.goal().name());
        putIfPresent(map, "goalNote", survey.goalNote());
        map.put("focusBodyParts", names(survey.focusBodyParts()));
        map.put("excludedBodyParts", names(survey.excludedBodyParts()));
        map.put("discomfortAreas", names(survey.discomfortAreas()));
        putIfPresent(map, "discomfortNote", survey.discomfortNote());
        map.put("sessionLength", survey.sessionLength().name());
        map.put("experience", survey.experience().name());
        putIfPresent(map, "freeText", survey.freeText());
        return map;
    }

    /**
     * @throws IllegalArgumentException 칸이 빠졌거나 모르는 값이다
     */
    public static Survey fromMap(Map<String, Object> map) {
        if (map == null) {
            throw new IllegalArgumentException("설문이 없다");
        }
        return new Survey(
                ((Number) required(map, "timesPerWeek")).intValue(),
                Style.valueOf((String) required(map, "style")),
                Goal.valueOf((String) required(map, "goal")),
                (String) map.get("goalNote"),
                values(map, "focusBodyParts", BodyPart::valueOf),
                values(map, "excludedBodyParts", BodyPart::valueOf),
                values(map, "discomfortAreas", DiscomfortArea::valueOf),
                (String) map.get("discomfortNote"),
                SessionLength.valueOf((String) required(map, "sessionLength")),
                Experience.valueOf((String) required(map, "experience")),
                (String) map.get("freeText"));
    }

    private static void putIfPresent(Map<String, Object> map, String key, String value) {
        if (value != null) {
            map.put(key, value);
        }
    }

    private static List<String> names(Collection<? extends Enum<?>> values) {
        return values.stream().map(Enum::name).toList();
    }

    private static Object required(Map<String, Object> map, String key) {
        Object value = map.get(key);
        if (value == null) {
            throw new IllegalArgumentException("설문 칸이 없다: " + key);
        }
        return value;
    }

    private static <E> List<E> values(
            Map<String, Object> map, String key, Function<String, E> parse) {
        Object value = map.get(key);
        if (value == null) {
            return List.of();
        }
        List<E> result = new ArrayList<>();
        for (Object item : (Collection<?>) value) {
            result.add(parse.apply((String) item));
        }
        return List.copyOf(result);
    }
}
