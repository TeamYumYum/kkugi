package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.*;

import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class LastMealFoodRolesTest {
    private static final String HEADER =
            "source_id,name,role,pairable,family,main_ingredient,count_unit_grams,light,note\n";

    @Test
    void allRolesReferToActiveSeedFoodsWithServingAndWithoutConvenienceMeals() throws Exception {
        var seed = new HashMap<String, String>();
        var servings = new HashMap<String, String>();
        var row =
                Pattern.compile(
                        "^\\(CONVERT\\(X'([0-9a-fA-F]+)' USING utf8mb4\\),CONVERT\\(X'([0-9a-fA-F]+)' USING utf8mb4\\),[^,]+,[^,]+,[^,]+,[^,]+,([^,]+),(\\d+),");
        try (var lines =
                Files.lines(Path.of("src/main/resources/db/migration/R__meal_food_seed.sql"))) {
            lines.forEach(
                    line -> {
                        var match = row.matcher(line);
                        if (match.find() && match.group(4).equals("1")) {
                            seed.put(decode(match.group(1)), decode(match.group(2)));
                            servings.put(decode(match.group(1)), match.group(3));
                        }
                    });
        }
        var roles = new LastMealFoodRoles().entries();
        assertThat(roles).isNotEmpty();
        assertThat(seed).isNotEmpty();
        for (var role : roles) {
            assertThat(seed).as(role.sourceId()).containsKey(role.sourceId());
            assertThat(seed.get(role.sourceId()))
                    .doesNotContain("삼각김밥", "주먹밥", "컵라면", "즉석밥", "편의점 도시락");
            // 1인분이 없으면 계산기가 조용히 빼므로 표에 올리지 않는다(리뷰 U5)
            assertThat(servings.get(role.sourceId())).as(role.sourceId()).isNotEqualTo("NULL");
        }
    }

    @Test
    void realTableFollowsDesignRuleExamples() {
        var byName = new HashMap<String, LastMealFoodRoles.Entry>();
        for (var role : new LastMealFoodRoles().entries()) byName.put(role.name(), role);
        // L24: 육회 비빔밥은 소고기 메뉴라 소고기 수육과 묶이지 않는다(리뷰 U1)
        assertThat(byName.get("육회 비빔밥").mainIngredient())
                .isEqualTo(LastMealFoodRoles.Ingredient.BEEF);
        assertThat(byName.get("소고기 수육").mainIngredient())
                .isEqualTo(LastMealFoodRoles.Ingredient.BEEF);
        // 완결 메뉴는 곁들임 가능 목록 밖이다(리뷰 U2)
        for (var name : new String[] {"짬뽕밥", "오징어 짜장밥", "오므라이스", "모듬 초밥"})
            assertThat(byName.get(name).pairable()).as(name).isFalse();
        assertThat(byName.get("유부초밥").family()).isEqualTo(LastMealFoodRoles.Family.GENERAL);
        // L23: 초밥은 해산물 계열이라 생선구이를 곁들일 수 있다
        assertThat(byName.get("모듬 초밥").family()).isEqualTo(LastMealFoodRoles.Family.SEAFOOD);
        assertThat(byName.get("연어구이").mainIngredient())
                .isEqualTo(LastMealFoodRoles.Ingredient.SEAFOOD);
    }

    @Test
    void rejectsUnknownRoleFlagsFamilyIngredientAndInvalidEggUnits() {
        for (var row :
                new String[] {
                    "a,음식,OTHER,N,GENERAL,NONE,,N,",
                    "a,음식,MEAL,X,GENERAL,NONE,,N,",
                    "a,음식,MEAL,N,OTHER,NONE,,N,",
                    "a,음식,MEAL,N,GENERAL,OTHER,,N,",
                    "a,음식,MEAL,N,GENERAL,NONE,,X,",
                    "a,음식,EGG,N,GENERAL,EGG,,Y,",
                    "a,음식,EGG,N,GENERAL,EGG,0,Y,",
                    "a,음식,MEAL,N,GENERAL,NONE,50,N,"
                }) {
            assertThatThrownBy(() -> LastMealFoodRoles.read(new StringReader(HEADER + row)))
                    .as(row)
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void rejectsDuplicateSourceIdsAndMalformedColumns() {
        String row = "a,음식,MEAL,N,GENERAL,NONE,,N,";
        for (var csv :
                new String[] {
                    HEADER,
                    "wrong\n" + row,
                    HEADER + row + "\n" + row,
                    HEADER + "a,음식",
                    HEADER + "\"a,음식"
                }) {
            assertThatThrownBy(() -> LastMealFoodRoles.read(new StringReader(csv)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void readsQuotedNamesAndCountUnits() throws Exception {
        var entries =
                LastMealFoodRoles.read(
                        new StringReader(HEADER + "a,\"달걀, 삶은 것\",EGG,N,GENERAL,EGG,50,Y,"));
        assertThat(entries.getFirst().name()).isEqualTo("달걀, 삶은 것");
        assertThat(entries.getFirst().countUnitGrams()).isEqualTo(50);
        assertThat(entries.getFirst().light()).isTrue();
    }

    private static String decode(String hex) {
        return new String(HexFormat.of().parseHex(hex), StandardCharsets.UTF_8);
    }
}
