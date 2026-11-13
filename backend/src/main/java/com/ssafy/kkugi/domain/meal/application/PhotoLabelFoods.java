package com.ssafy.kkugi.domain.meal.application;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * 사진 인식 라벨 가운데 음식 이름과 글자가 달라 이름으로 연결되지 않는 라벨을 같은 뜻의 공용 음식 원본 식품코드에 잇는 대응표(S15P31E101-688). 기동 때
 * 검증하여 잘못된 표로 다른 음식의 영양을 붙이지 않게 한다. 음식이 시드에서 제공 중인지는 {@code PhotoLabelFoodsTest}가 CI에서 확인한다.
 */
@Component
public class PhotoLabelFoods {

    static final String RESOURCE = "meal/photo-label-foods.csv";
    private static final String HEADER = "label,source_id,food_name";

    private final Map<String, Entry> byKey;

    public PhotoLabelFoods() {
        try (var input = new ClassPathResource(RESOURCE).getInputStream()) {
            byKey = index(read(new InputStreamReader(input, StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new IllegalStateException("사진 라벨 대응표를 읽지 못했습니다", e);
        }
    }

    PhotoLabelFoods(List<Entry> entries) {
        byKey = index(entries);
    }

    /** 인식 이름의 모든 공백 문자를 지운 키로 대응하는 음식의 원본 식품코드를 찾는다. */
    public Optional<String> sourceIdOf(String recognizedName) {
        return Optional.ofNullable(byKey.get(comparisonKey(recognizedName))).map(Entry::sourceId);
    }

    List<Entry> entries() {
        return List.copyOf(byKey.values());
    }

    /** 이름 비교에 쓰는 키. 일반 공백, 탭, 전각 공백 등 모든 공백 문자를 지운다. */
    static String comparisonKey(String name) {
        return name.replaceAll("(?U)\\s", "");
    }

    static List<Entry> read(Reader input) throws IOException {
        var reader = new BufferedReader(input);
        if (!HEADER.equals(reader.readLine())) invalid("열 이름");
        var entries = new ArrayList<Entry>();
        String line;
        while ((line = reader.readLine()) != null) {
            if (line.indexOf('"') >= 0) invalid("따옴표");
            String[] columns = line.split(",", -1);
            if (columns.length != 3) invalid("열 개수");
            for (String column : columns) {
                if (column.isBlank()) invalid("빈 값");
            }
            entries.add(new Entry(columns[0], columns[1], columns[2]));
        }
        if (entries.isEmpty()) invalid("빈 대응표");
        return List.copyOf(entries);
    }

    private static Map<String, Entry> index(List<Entry> entries) {
        var byKey = new HashMap<String, Entry>();
        for (Entry entry : entries) {
            if (byKey.putIfAbsent(comparisonKey(entry.label()), entry) != null) {
                invalid("라벨 중복: " + entry.label());
            }
        }
        return Map.copyOf(byKey);
    }

    private static void invalid(String reason) {
        throw new IllegalArgumentException("사진 라벨 대응표가 잘못됐습니다: " + reason);
    }

    /** 라벨 한 행. {@code foodName}은 리뷰용 확인 열이며 조회에 쓰지 않는다. */
    record Entry(String label, String sourceId, String foodName) {}
}
