package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.domain.meal.application.PhotoLabelFoods.Entry;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

// S15P31E101-688 T5~T6b. 대응표 형식 검증과, 실제 대응표가 음식 시드(R__meal_food_seed.sql)와 맞는지 확인한다.
// 시드를 다시 만들어 대응표 음식이 빠지거나 이름이 바뀌면 이 테스트가 실패한다. 같은 MR에서 대응표 행을 고친다(플랜 D7).
class PhotoLabelFoodsTest {

    private static final String HEADER = "label,source_id,food_name\n";
    private static final Pattern SEED_ROW =
            Pattern.compile(
                    "^\\(CONVERT\\(X'([0-9a-f]+)' USING utf8mb4\\),CONVERT\\(X'([0-9a-f]+)' USING"
                            + " utf8mb4\\),[\\d.]+,[\\d.]+,[\\d.]+,[\\d.]+,\\w+,(\\d),(NULL|CONVERT\\(X'[0-9a-f]+'"
                            + " USING utf8mb4\\)),");

    @Test
    void 잘못된_대응표는_읽지_않는다() {
        for (String csv :
                List.of(
                        "label,source_id\n그린샐러드,D1\n",
                        HEADER + "그린샐러드,D1\n",
                        HEADER + "그린샐러드,D1,채소 샐러드,여분\n",
                        HEADER + "그린샐러드, ,채소 샐러드\n",
                        HEADER + "\"그린샐러드\",D1,채소 샐러드\n",
                        HEADER)) {
            assertThatThrownBy(() -> PhotoLabelFoods.read(new StringReader(csv)))
                    .as(csv)
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(
                        () ->
                                new PhotoLabelFoods(
                                        List.of(
                                                new Entry("그린샐러드", "D1", "채소 샐러드"),
                                                new Entry("그린 샐러드", "D2", "다른 샐러드"))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 같은_음식을_가리키는_서로_다른_라벨은_읽는다() throws IOException {
        List<Entry> entries =
                PhotoLabelFoods.read(
                        new StringReader(HEADER + "그린샐러드,D1,채소 샐러드\n양상추샐러드,D1,채소 샐러드\n"));

        PhotoLabelFoods foods = new PhotoLabelFoods(entries);

        assertThat(foods.sourceIdOf("그린샐러드")).contains("D1");
        assertThat(foods.sourceIdOf("양상추샐러드")).contains("D1");
    }

    @Test
    void 인식_이름의_공백을_지워_대응표를_찾는다() {
        PhotoLabelFoods foods = new PhotoLabelFoods(List.of(new Entry("그린샐러드", "D1", "채소 샐러드")));

        for (String name : List.of("그린샐러드", "그린 샐러드", "그린\t샐러드", "그린　샐러드")) {
            assertThat(foods.sourceIdOf(name)).as(name).contains("D1");
        }
        assertThat(foods.sourceIdOf("샐러드")).isEmpty();
    }

    @Test
    void 대응표의_음식은_시드의_제공_중_공용_음식이다() throws IOException {
        Map<String, String> seed = activeFoods(true);
        List<Entry> entries = new PhotoLabelFoods().entries();

        assertThat(entries).isNotEmpty();
        for (Entry entry : entries) {
            assertThat(seed.get(entry.sourceId()))
                    .as("%s → %s", entry.label(), entry.sourceId())
                    .isEqualTo(entry.foodName());
        }
    }

    @Test
    void 대응표의_라벨은_이름으로_연결되지_않는_라벨이다() throws IOException {
        Set<String> names = new HashSet<>();
        for (String name : activeFoods(false).values()) {
            names.add(PhotoLabelFoods.comparisonKey(name));
        }

        for (Entry entry : new PhotoLabelFoods().entries()) {
            assertThat(names)
                    .as("이름으로 이미 연결되는 라벨: %s", entry.label())
                    .doesNotContain(PhotoLabelFoods.comparisonKey(entry.label()));
        }
    }

    /** 시드에서 제공 중인 음식의 원본 식품코드와 이름. {@code generalOnly}면 업체가 없는 음식만 담는다. */
    private static Map<String, String> activeFoods(boolean generalOnly) throws IOException {
        String sql =
                new ClassPathResource("db/migration/R__meal_food_seed.sql")
                        .getContentAsString(StandardCharsets.UTF_8);
        Map<String, String> foods = new HashMap<>();
        for (String line : sql.split("\n")) {
            Matcher row = SEED_ROW.matcher(line);
            if (row.find()
                    && row.group(3).equals("1")
                    && (!generalOnly || row.group(4).equals("NULL"))) {
                foods.put(hex(row.group(1)), hex(row.group(2)));
            }
        }
        assertThat(foods).hasSizeGreaterThan(1000);
        return foods;
    }

    private static String hex(String value) {
        return new String(HexFormat.of().parseHex(value), StandardCharsets.UTF_8);
    }
}
