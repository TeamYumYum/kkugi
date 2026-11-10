package com.ssafy.kkugi.domain.coaching.application;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** 기동 때 역할 표를 검증하여 잘못된 분류로 추천하지 않게 한다(S15P31E101-583). */
@Component
public class LastMealFoodRoles {
    private static final String HEADER =
            "source_id,name,role,pairable,family,main_ingredient,count_unit_grams,light,note";
    private final List<Entry> entries;

    public LastMealFoodRoles() {
        try (var input =
                new ClassPathResource("coaching/last-meal-food-roles.csv").getInputStream()) {
            entries = read(new InputStreamReader(input, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("마지막 끼니 역할 표를 읽지 못했습니다", e);
        }
    }

    public List<Entry> entries() {
        return entries;
    }

    static List<Entry> read(Reader input) throws IOException {
        var reader = new BufferedReader(input);
        if (!HEADER.equals(reader.readLine())) invalid("열 이름");
        var result = new ArrayList<Entry>();
        var sourceIds = new HashSet<String>();
        String line;
        while ((line = reader.readLine()) != null) {
            var columns = columns(line);
            if (columns.size() != 9) invalid("열 개수");
            String sourceId = columns.get(0);
            if (sourceId.isBlank() || sourceId.length() > 30 || !sourceIds.add(sourceId)) {
                invalid("원본 식품코드");
            }
            if (columns.get(1).isBlank()) invalid("음식 이름");
            Role role = Role.valueOf(columns.get(2));
            boolean pairable = flag(columns.get(3));
            Family family = Family.valueOf(columns.get(4));
            Ingredient ingredient = Ingredient.valueOf(columns.get(5));
            Integer unit = columns.get(6).isEmpty() ? null : Integer.valueOf(columns.get(6));
            if (role == Role.EGG ? unit == null || unit < 1 : unit != null) invalid("개당 중량");
            result.add(
                    new Entry(
                            sourceId,
                            columns.get(1),
                            role,
                            pairable,
                            family,
                            ingredient,
                            unit,
                            flag(columns.get(7))));
        }
        if (result.isEmpty()) invalid("빈 역할 표");
        return List.copyOf(result);
    }

    private static boolean flag(String value) {
        if (value.equals("Y")) return true;
        if (value.equals("N")) return false;
        throw new IllegalArgumentException("역할 표의 Y/N 값이 잘못됐습니다");
    }

    private static List<String> columns(String line) {
        var result = new ArrayList<String>();
        var value = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    value.append('"');
                    i++;
                } else quoted = !quoted;
            } else if (ch == ',' && !quoted) {
                result.add(value.toString());
                value.setLength(0);
            } else value.append(ch);
        }
        if (quoted) invalid("닫히지 않은 인용부호");
        result.add(value.toString());
        return result;
    }

    private static void invalid(String field) {
        throw new IllegalArgumentException("마지막 끼니 역할 표 오류: " + field);
    }

    public enum Role {
        MEAL,
        RICE,
        PROTEIN,
        EGG,
        SUPPLEMENT
    }

    public enum Family {
        SEAFOOD,
        GENERAL
    }

    public enum Ingredient {
        BEEF,
        PORK,
        CHICKEN,
        DUCK,
        SEAFOOD,
        EGG,
        TOFU,
        NONE
    }

    public record Entry(
            String sourceId,
            String name,
            Role role,
            boolean pairable,
            Family family,
            Ingredient mainIngredient,
            Integer countUnitGrams,
            boolean light) {}
}
