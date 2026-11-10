package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.application.LastMealFoodRoles.*;
import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.LastMealFoodView;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** 정수 g을 탐색하고 마지막 음식의 가능 구간을 계산한다(S15P31E101-583). */
public class LastMealComboPlanner {
    private static final BigDecimal NINETY = new BigDecimal("0.9");

    public record Candidate(Entry role, LastMealFoodView food) {}

    public record Input(
            LastMealBasis basis,
            int lightDinnerKcal,
            Set<Long> excluded,
            List<Candidate> candidates) {}

    public record Option(List<Portion> foods, BigDecimal kcal) {}

    public record Portion(Candidate candidate, int grams, Integer count) {}

    public record Plan(
            List<Option> options,
            boolean lightDinner,
            Map<LastMealMacro, BigDecimal> shortfalls,
            boolean sufficient) {}

    public Plan plan(Input input) {
        var basis = input.basis();
        boolean light =
                basis.getTargetKcal()
                                .subtract(BigDecimal.valueOf(basis.getIntakeKcal()))
                                .compareTo(BigDecimal.valueOf(input.lightDinnerKcal()))
                        <= 0;
        var candidates =
                input.candidates().stream()
                        .filter(c -> !input.excluded().contains(c.food().id()))
                        .filter(c -> c.food().servingGrams() != null && c.food().servingGrams() > 0)
                        .filter(c -> !light || c.role().light())
                        .sorted(Comparator.comparing(c -> c.food().sourceId()))
                        .map(Amounts::new)
                        .filter(a -> a.min <= a.max)
                        .toList();
        var search = new Search(basis);
        for (int size = 1; size <= 3; size++) {
            if (light) combinations(candidates, 0, size, new ArrayList<>(), true, search);
            else meals(candidates, size, search);
            if (search.passed.size() >= 10) break;
        }
        if (!search.passed.isEmpty()) {
            return new Plan(
                    search.passed.stream().sorted(search.order).limit(10).toList(),
                    light,
                    Map.of(),
                    true);
        }
        if (search.fallback == null) return new Plan(List.of(), light, Map.of(), false);
        var deficits = new EnumMap<LastMealMacro, BigDecimal>(LastMealMacro.class);
        long[] totals = totals(search.fallback.foods());
        for (var macro : basis.recommendationFocus()) {
            int i = macro.ordinal() + 1;
            long missing = Math.max(0, search.needed[i] - totals[i]);
            if (missing > 0)
                deficits.put(
                        macro, BigDecimal.valueOf(missing, 4).setScale(2, RoundingMode.CEILING));
        }
        return new Plan(List.of(search.fallback), light, deficits, false);
    }

    /**
     * 일반 저녁은 메뉴 하나에 단백질 반찬 하나와 달걀 하나까지만 붙으므로 역할별로 조합을 만든다. 모든 후보의 세 개 조합을 도는 것보다 탐색이 수천 배
     * 작다(S15P31E101-583 리뷰 U9).
     */
    private static void meals(List<Amounts> all, int size, Search search) {
        var mains =
                all.stream()
                        .filter(
                                a ->
                                        a.c.role().role() == Role.MEAL
                                                || a.c.role().role() == Role.RICE)
                        .toList();
        var proteins = all.stream().filter(a -> a.c.role().role() == Role.PROTEIN).toList();
        var eggs = all.stream().filter(a -> a.c.role().role() == Role.EGG).toList();
        for (var main : mains) {
            if (size == 1) {
                visit(List.of(main), search);
                continue;
            }
            for (var protein : proteins) {
                if (size == 2) visit(List.of(main, protein), search);
                else for (var egg : eggs) visit(List.of(main, protein, egg), search);
            }
            if (size == 2) for (var egg : eggs) visit(List.of(main, egg), search);
        }
    }

    private static void visit(List<Amounts> composition, Search search) {
        if (allowed(composition, false)) search.evaluate(composition);
    }

    private static void combinations(
            List<Amounts> all,
            int from,
            int remaining,
            List<Amounts> chosen,
            boolean light,
            Search search) {
        if (remaining == 0) {
            if (allowed(chosen, light)) search.evaluate(chosen);
            return;
        }
        for (int i = from; i <= all.size() - remaining; i++) {
            chosen.add(all.get(i));
            combinations(all, i + 1, remaining - 1, chosen, light, search);
            chosen.removeLast();
        }
    }

    private static boolean allowed(List<Amounts> items, boolean light) {
        if (light)
            return items.stream().filter(a -> a.c.role().role() == Role.PROTEIN).count() <= 1
                    && items.stream().filter(a -> a.c.role().role() == Role.EGG).count() <= 1;
        var mains =
                items.stream()
                        .filter(
                                a ->
                                        a.c.role().role() == Role.MEAL
                                                || a.c.role().role() == Role.RICE)
                        .toList();
        var proteins = items.stream().filter(a -> a.c.role().role() == Role.PROTEIN).toList();
        long eggs = items.stream().filter(a -> a.c.role().role() == Role.EGG).count();
        if (mains.size() != 1
                || proteins.size() > 1
                || eggs > 1
                || mains.size() + proteins.size() + eggs != items.size()) return false;
        Entry main = mains.getFirst().c.role();
        if (main.role() == Role.RICE && proteins.isEmpty()) return false;
        if (!proteins.isEmpty()) {
            Entry protein = proteins.getFirst().c.role();
            // 완결 메뉴에는 초밥·회덮밥처럼 해산물 계열 메뉴에 해산물 반찬만 붙는다
            boolean seafoodSide = protein.mainIngredient() == Ingredient.SEAFOOD;
            if (!main.pairable() && !(main.family() == Family.SEAFOOD && seafoodSide)) return false;
            // 같은 고기 반찬은 금지하되 해산물끼리는 허용한다(사용자 결정 "같은 고기 반찬 금지", 리뷰 U4)
            if (main.mainIngredient() != Ingredient.NONE
                    && main.mainIngredient() == protein.mainIngredient()
                    && main.mainIngredient() != Ingredient.SEAFOOD) return false;
        }
        return true;
    }

    private static long scaled(BigDecimal value) {
        return value.movePointRight(4).longValueExact();
    }

    private static long[] totals(List<Portion> portions) {
        long[] result = new long[4];
        for (var p : portions) {
            var a = new Amounts(p.candidate());
            for (int i = 0; i < 4; i++) result[i] += a.perGram[i] * p.grams();
        }
        return result;
    }

    private static class Amounts {
        final Candidate c;
        final int min;
        final int max;
        final int step;
        final long[] perGram;

        Amounts(Candidate c) {
            this.c = c;
            var f = c.food();
            int serving = f.servingGrams();
            step = !f.branded() && c.role().role() == Role.EGG ? c.role().countUnitGrams() : 1;
            min =
                    f.branded()
                            ? serving
                            : (int) ((serving * 75L + 100L * step - 1) / (100L * step)) * step;
            max = f.branded() ? serving : (int) (serving * 123L / (100L * step)) * step;
            perGram =
                    new long[] {
                        f.kcal().movePointRight(2).longValueExact(),
                        f.carbohydrateG().movePointRight(2).longValueExact(),
                        f.proteinG().movePointRight(2).longValueExact(),
                        f.fatG().movePointRight(2).longValueExact()
                    };
        }

        Portion portion(int grams) {
            Integer count = null;
            if (c.food().branded()) count = 1;
            else if (c.role().role() == Role.EGG) count = grams / step;
            return new Portion(c, grams, count);
        }
    }

    private static class Search {
        final long[] needed = new long[4];
        final long upper;
        final long middle;
        final List<Option> passed = new ArrayList<>();
        final Comparator<Option> order;
        Option fallback;
        Option best;

        Search(LastMealBasis basis) {
            var range = basis.recommendableKcalRange();
            needed[0] = scaled(range.lower());
            upper = scaled(range.upper());
            middle =
                    scaled(
                            basis.getTargetKcal()
                                    .subtract(BigDecimal.valueOf(basis.getIntakeKcal())));
            var intake =
                    Map.of(
                            LastMealMacro.CARBOHYDRATE,
                            basis.getIntakeCarbG(),
                            LastMealMacro.PROTEIN,
                            basis.getIntakeProteinG(),
                            LastMealMacro.FAT,
                            basis.getIntakeFatG());
            for (var macro : basis.recommendationFocus()) {
                needed[macro.ordinal() + 1] =
                        scaled(
                                basis.macroTargets()
                                        .get(macro)
                                        .multiply(NINETY)
                                        .subtract(intake.get(macro))
                                        .max(BigDecimal.ZERO));
            }
            order =
                    Comparator.comparingInt((Option o) -> o.foods().size())
                            .thenComparing(
                                    o -> o.kcal().subtract(BigDecimal.valueOf(middle, 4)).abs())
                            .thenComparing(
                                    o ->
                                            o.foods().stream()
                                                    .map(p -> p.candidate().food().sourceId())
                                                    .sorted()
                                                    .toList()
                                                    .toString())
                            .thenComparing(
                                    o ->
                                            o.foods().stream()
                                                    .map(Portion::grams)
                                                    .toList()
                                                    .toString());
        }

        void evaluate(List<Amounts> composition) {
            // 미달 후보도 열량 범위는 지킨다. 범위 안에서 가장 많이 담은 양으로 보충률을 비교한다(S15P31E101-583).
            Option fallbackCandidate = withinKcal(composition);
            if (fallbackCandidate != null
                    && (fallback == null
                            || coverage(fallbackCandidate).compareTo(coverage(fallback)) > 0
                            || (coverage(fallbackCandidate).compareTo(coverage(fallback)) == 0
                                    && order.compare(fallbackCandidate, fallback) < 0)))
                fallback = fallbackCandidate;
            best = null;
            // 가장 넓은 양 범위를 마지막에 두어 순회 횟수를 줄인다(S15P31E101-583).
            var sorted = new ArrayList<>(composition);
            sorted.sort(Comparator.comparingInt(a -> (a.max - a.min) / a.step));
            amounts(sorted, 0, new long[4], new ArrayList<>());
            if (best != null) passed.add(best);
        }

        /**
         * 모든 음식을 최대량에서 시작해, 열량 상한 안에 들 때까지 열량이 가장 큰 음식부터 한 단계씩 줄인다. 최소량까지 줄여도 상한을 넘으면 미달 후보로 쓰지
         * 않는다. 과식은 막되 하한에 못 미치는 구성은 미달로 추천한다. 하한까지 막으면 그날 추천이 아예 사라지기 때문이다(S15P31E101-583).
         */
        Option withinKcal(List<Amounts> composition) {
            int[] grams = composition.stream().mapToInt(a -> a.max).toArray();
            while (true) {
                long kcal = 0;
                for (int i = 0; i < grams.length; i++)
                    kcal += composition.get(i).perGram[0] * grams[i];
                if (kcal <= upper) {
                    var portions = new ArrayList<Portion>();
                    for (int i = 0; i < grams.length; i++)
                        portions.add(composition.get(i).portion(grams[i]));
                    return option(portions);
                }
                int largest = -1;
                long largestKcal = -1;
                for (int i = 0; i < grams.length; i++) {
                    Amounts a = composition.get(i);
                    long itemKcal = a.perGram[0] * grams[i];
                    if (grams[i] - a.step >= a.min && itemKcal > largestKcal) {
                        largest = i;
                        largestKcal = itemKcal;
                    }
                }
                if (largest < 0) return null;
                grams[largest] -= composition.get(largest).step;
            }
        }

        BigDecimal coverage(Option option) {
            long[] total = totals(option.foods());
            BigDecimal rate = null;
            for (int i = 1; i < 4; i++)
                if (needed[i] > 0) {
                    BigDecimal value =
                            BigDecimal.valueOf(total[i])
                                    .divide(BigDecimal.valueOf(needed[i]), 16, RoundingMode.DOWN);
                    rate = rate == null ? value : rate.min(value);
                }
            return rate == null ? BigDecimal.ZERO : rate;
        }

        void amounts(List<Amounts> composition, int index, long[] total, List<Portion> portions) {
            Amounts a = composition.get(index);
            if (index == composition.size() - 1) {
                long low = a.min;
                long high = a.max;
                if (a.perGram[0] > 0)
                    high = Math.min(high, Math.floorDiv(upper - total[0], a.perGram[0]));
                else if (total[0] > upper) return;
                for (int i = 0; i < 4; i++) {
                    long missing = needed[i] - total[i];
                    if (missing <= 0) continue;
                    if (a.perGram[i] == 0) return;
                    low = Math.max(low, (missing + a.perGram[i] - 1) / a.perGram[i]);
                }
                low = ((low + a.step - 1) / a.step) * a.step;
                high = high / a.step * a.step;
                if (low > high) return;
                long desired =
                        a.perGram[0] == 0
                                ? low
                                : Math.floorDiv(middle - total[0], a.perGram[0] * a.step) * a.step;
                for (long grams :
                        new long[] {
                            Math.max(low, Math.min(high, desired)),
                            Math.max(low, Math.min(high, desired + a.step))
                        }) {
                    portions.add(a.portion((int) grams));
                    Option candidate = option(portions);
                    if (best == null || order.compare(candidate, best) < 0) best = candidate;
                    portions.removeLast();
                }
                return;
            }
            for (int grams = a.min; grams <= a.max; grams += a.step) {
                if (total[0] + a.perGram[0] * grams > upper) break;
                for (int i = 0; i < 4; i++) total[i] += a.perGram[i] * grams;
                portions.add(a.portion(grams));
                amounts(composition, index + 1, total, portions);
                portions.removeLast();
                for (int i = 0; i < 4; i++) total[i] -= a.perGram[i] * grams;
            }
        }

        Option option(List<Portion> portions) {
            var ordered =
                    portions.stream()
                            .sorted(
                                    Comparator.comparingInt(
                                                    (Portion p) ->
                                                            switch (p.candidate().role().role()) {
                                                                case MEAL, RICE -> 0;
                                                                case PROTEIN -> 1;
                                                                case EGG -> 2;
                                                                case SUPPLEMENT -> 3;
                                                            })
                                            .thenComparing(p -> p.candidate().food().sourceId()))
                            .toList();
            return new Option(ordered, BigDecimal.valueOf(totals(ordered)[0], 4));
        }
    }
}
