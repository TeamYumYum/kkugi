package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.meal.model.ExifFixtures;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealPhoto;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.domain.meal.model.MealPhotoReference;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.meal.model.PhotoFixtures;
import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.domain.meal.model.PhotoGpsRemover;
import com.ssafy.kkugi.domain.meal.model.RecognitionCandidate;
import com.ssafy.kkugi.domain.meal.model.RecognitionFailure;
import com.ssafy.kkugi.domain.meal.model.RecognitionModel;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

// 플랜 T1~T12. Admin 공개 조회(meal.md 6장). 시계는 2031-03-15 14:00(한국 시간)이다.
// 이 조회는 회원을 가리지 않으므로, 다른 테스트가 남긴 행과 섞이지 않게 기간을 2031-03로 좁혀 부른다.
@SpringBootTest
@Transactional
class MealCorrectionPairQueryServiceTest {

    private static final long MEMBER = 9301L;
    private static final LocalDate TODAY = LocalDate.of(2031, 3, 15);
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);
    private static final LocalDate MONTH_START = LocalDate.of(2031, 3, 1);
    private static final CorrectionPairFilter THIS_MONTH =
            new CorrectionPairFilter(MONTH_START, null, null, null, null, null, null);

    @Autowired private MealRepository mealRepository;
    @Autowired private MealPhotoRecognitionRepository recognitionRepository;
    @Autowired private FoodRepository foodRepository;
    @Autowired private EntityManager entityManager;

    private MealCorrectionPairQueryService service;

    @BeforeEach
    void fixedClock() {
        Clock clock = Clock.fixed(Instant.parse("2031-03-15T05:00:00Z"), MealQueryService.SEOUL);
        service = new MealCorrectionPairQueryService(mealRepository, recognitionRepository, clock);
    }

    // T1
    @Test
    void 인식에_성공했고_식사가_있으며_어제까지_먹은_쌍만_대상이다() {
        long past = keptPair(YESTERDAY.atTime(12, 0));
        long deleted = keptPair(YESTERDAY.atTime(13, 0));
        deleteMeal(deleted);
        keptPair(TODAY.atTime(8, 0));
        MealPhotoRecognition failed =
                recognitionRepository.save(
                        MealPhotoRecognition.failed(MEMBER, photo(), RecognitionFailure.TIMEOUT));
        meal(failed, YESTERDAY.atTime(9, 0), MealItem.unlisted("검색한 음식"));
        recognition("3", candidate(1, "식사 없음", "0.9"));
        meal(null, YESTERDAY.atTime(10, 0), MealItem.unlisted("사진 없는 식사"));
        flush();

        CorrectionPairPage page = service.findPairs(THIS_MONTH, Set.of(), 0, 20);

        assertThat(page.items())
                .extracting(CorrectionPairView::photoRecognitionId)
                .containsExactly(deleted, past);
        assertThat(page.items().getFirst().deleted()).isTrue();
        assertThat(page.items().get(1).deleted()).isFalse();
        assertThat(page.totalElements()).isEqualTo(2);
    }

    // T2
    @Test
    void 어제_23시59분59초는_대상이고_오늘_0시는_아니다() {
        long lastMoment = keptPair(YESTERDAY.atTime(23, 59, 59));
        keptPair(TODAY.atStartOfDay());
        flush();

        assertThat(ids(service.findPairs(THIS_MONTH, Set.of(), 0, 20))).containsExactly(lastMoment);
    }

    // T3
    @Test
    void 넘겨받은_ID는_빼고_센다() {
        long a = keptPair(YESTERDAY.atTime(8, 0));
        long b = keptPair(YESTERDAY.atTime(9, 0));
        long c = keptPair(YESTERDAY.atTime(10, 0));
        flush();

        CorrectionPairPage page = service.findPairs(THIS_MONTH, Set.of(b), 0, 20);

        assertThat(ids(page)).containsExactly(c, a);
        assertThat(page.totalElements()).isEqualTo(2);
    }

    // T4
    @Test
    void 식사한_시각의_최신순이고_같은_시각은_사진_인식_ID의_역순이다() {
        long early = keptPair(YESTERDAY.atTime(8, 0));
        long sameFirst = keptPair(YESTERDAY.atTime(12, 0));
        long sameSecond = keptPair(YESTERDAY.atTime(12, 0));
        long older = keptPair(YESTERDAY.minusDays(1).atTime(20, 0));
        flush();

        assertThat(ids(service.findPairs(THIS_MONTH, Set.of(), 0, 20)))
                .containsExactly(sameSecond, sameFirst, early, older);
    }

    // T5
    @Test
    void 식사한_날짜의_기간으로_거르고_양_끝을_넣는다() {
        keptPair(LocalDate.of(2031, 3, 9).atTime(23, 59));
        long first = keptPair(LocalDate.of(2031, 3, 10).atStartOfDay());
        long last = keptPair(LocalDate.of(2031, 3, 11).atTime(23, 59, 59));
        keptPair(LocalDate.of(2031, 3, 12).atStartOfDay());
        flush();

        CorrectionPairFilter filter =
                new CorrectionPairFilter(
                        LocalDate.of(2031, 3, 10),
                        LocalDate.of(2031, 3, 11),
                        null,
                        null,
                        null,
                        null,
                        null);

        assertThat(ids(service.findPairs(filter, Set.of(), 0, 20))).containsExactly(last, first);
    }

    // T6
    @Test
    void 수정_여부로_거르고_응답의_수정_여부가_계산값과_같다() {
        Food rice = foodRepository.save(food("쌀밥"));
        Food kimchi = foodRepository.save(food("김치"));
        LocalDateTime at = YESTERDAY.atTime(12, 0);
        // 양만 바꿨다 -> 고치지 않았다
        MealPhotoRecognition amountOnly = recognition("3", listed(1, rice, "0.9"));
        meal(amountOnly, at, item(rice, 500).fromCandidate(1));
        // 음식을 바꿨다
        MealPhotoRecognition changed = recognition("3", listed(1, rice, "0.9"));
        meal(changed, at.plusMinutes(1), item(kimchi, 100).fromCandidate(1));
        // 고르지 않은 후보가 있다
        MealPhotoRecognition dropped =
                recognition("3", listed(1, rice, "0.9"), listed(2, kimchi, "0.05"));
        meal(dropped, at.plusMinutes(2), item(rice, 210).fromCandidate(1));
        // 후보에 없는 음식을 더했다
        MealPhotoRecognition added = recognition("3", listed(1, rice, "0.9"));
        meal(added, at.plusMinutes(3), item(rice, 210).fromCandidate(1), MealItem.unlisted("물"));
        flush();

        assertThat(ids(service.findPairs(filter(true), Set.of(), 0, 20)))
                .containsExactly(added.getId(), dropped.getId(), changed.getId());
        assertThat(ids(service.findPairs(filter(false), Set.of(), 0, 20)))
                .containsExactly(amountOnly.getId());
        List<CorrectionPairView> all = service.findPairs(THIS_MONTH, Set.of(), 0, 20).items();
        assertThat(all)
                .extracting(CorrectionPairView::corrected)
                .containsExactly(true, true, true, false);
    }

    // T7
    @Test
    void 음식_이름은_후보나_지금_항목에_들어_있으면_맞고_공백과_영문_대소문자를_무시한다() {
        LocalDateTime at = YESTERDAY.atTime(12, 0);
        MealPhotoRecognition inCandidate = recognition("3", candidate(1, "배추김치", "0.9"));
        meal(inCandidate, at, MealItem.unlisted("물"));
        MealPhotoRecognition inItem = recognition("3", candidate(1, "된장국", "0.9"));
        meal(inItem, at.plusMinutes(1), MealItem.unlisted("김치찌개"));
        MealPhotoRecognition english = recognition("3", candidate(1, "Kimbap", "0.9"));
        meal(english, at.plusMinutes(2), MealItem.unlisted("Kimbap").fromCandidate(1));
        keptPair(at.plusMinutes(3));
        flush();

        assertThat(ids(service.findPairs(foodName(" 김치 "), Set.of(), 0, 20)))
                .containsExactly(inItem.getId(), inCandidate.getId());
        assertThat(ids(service.findPairs(foodName("KIMBAP"), Set.of(), 0, 20)))
                .containsExactly(english.getId());
    }

    // T8
    @Test
    void 모델_버전이_같은_쌍만_남는다() {
        LocalDateTime at = YESTERDAY.atTime(12, 0);
        MealPhotoRecognition v1 = recognition("v1", candidate(1, "쌀밥", "0.9"));
        meal(v1, at, MealItem.unlisted("쌀밥").fromCandidate(1));
        MealPhotoRecognition v2 = recognition("v2", candidate(1, "쌀밥", "0.9"));
        meal(v2, at.plusMinutes(1), MealItem.unlisted("쌀밥").fromCandidate(1));
        flush();

        CorrectionPairFilter filter =
                new CorrectionPairFilter(MONTH_START, null, null, null, "v2", null, null);

        assertThat(ids(service.findPairs(filter, Set.of(), 0, 20))).containsExactly(v2.getId());
    }

    // T9
    @Test
    void 첫_번째_후보의_신뢰도_범위로_거르고_경계를_넣는다() {
        LocalDateTime at = YESTERDAY.atTime(12, 0);
        long low = pairWithConfidence(at, "0.30", "0.20");
        long min = pairWithConfidence(at.plusMinutes(1), "0.50", "0.10");
        long max = pairWithConfidence(at.plusMinutes(2), "0.80", "0.70");
        // 두 번째 후보는 범위 안이지만 첫 번째 후보가 범위 밖이다
        long secondInRange = pairWithConfidence(at.plusMinutes(3), "0.95", "0.60");
        flush();

        CorrectionPairFilter filter =
                new CorrectionPairFilter(
                        MONTH_START,
                        null,
                        null,
                        null,
                        null,
                        new BigDecimal("0.50"),
                        new BigDecimal("0.80"));

        assertThat(ids(service.findPairs(filter, Set.of(), 0, 20))).containsExactly(max, min);
        assertThat(low).isNotIn(max, min);
        assertThat(secondInRange).isNotIn(max, min);
    }

    // T10
    @Test
    void 페이지_내용과_전체_건수가_맞는다() {
        List<Long> expected = new ArrayList<>();
        for (int i = 0; i < 45; i++) {
            expected.addFirst(keptPair(YESTERDAY.atStartOfDay().plusMinutes(i)));
        }
        flush();

        CorrectionPairPage first = service.findPairs(THIS_MONTH, Set.of(), 0, 20);
        CorrectionPairPage second = service.findPairs(THIS_MONTH, Set.of(), 1, 20);
        CorrectionPairPage third = service.findPairs(THIS_MONTH, Set.of(), 2, 20);
        CorrectionPairPage beyond = service.findPairs(THIS_MONTH, Set.of(), 3, 20);

        assertThat(first.items()).hasSize(20);
        assertThat(second.items()).hasSize(20);
        assertThat(third.items()).hasSize(5);
        assertThat(beyond.items()).isEmpty();
        assertThat(List.of(first, second, third, beyond))
                .allSatisfy(
                        page -> {
                            assertThat(page.totalElements()).isEqualTo(45);
                            assertThat(page.size()).isEqualTo(20);
                        });
        List<Long> joined = new ArrayList<>(ids(first));
        joined.addAll(ids(second));
        joined.addAll(ids(third));
        assertThat(joined).isEqualTo(expected);
    }

    // T11
    @Test
    void 상세는_대상_쌍의_저장값을_돌려주고_대상이_아니면_비어_있다() {
        Food rice = foodRepository.save(food("쌀밥"));
        MealPhotoRecognition target =
                recognition("3", listed(1, rice, "0.81"), candidate(2, "할머니 손만두", "0.10"));
        meal(
                target,
                YESTERDAY.atTime(12, 30),
                item(rice, 300).fromCandidate(1),
                MealItem.unlisted("물"));
        long today = keptPair(TODAY.atTime(8, 0));
        MealPhotoRecognition failed =
                recognitionRepository.save(
                        MealPhotoRecognition.failed(MEMBER, photo(), RecognitionFailure.TIMEOUT));
        meal(failed, YESTERDAY.atTime(9, 0), MealItem.unlisted("검색한 음식"));
        flush();

        CorrectionPairView pair = service.findPair(target.getId()).orElseThrow();

        assertThat(pair.modelName()).isEqualTo("nyamnyam-vision");
        assertThat(pair.modelVersion()).isEqualTo("3");
        assertThat(pair.recognizedAt()).isNotNull();
        assertThat(pair.candidates())
                .containsExactly(
                        new CorrectionPairView.Candidate(
                                1, "쌀밥", rice.getId(), 210, new BigDecimal("0.8100")),
                        new CorrectionPairView.Candidate(
                                2, "할머니 손만두", null, 0, new BigDecimal("0.1000")));
        assertThat(pair.items())
                .containsExactly(
                        new CorrectionPairView.Item("쌀밥", rice.getId(), 300, 1),
                        new CorrectionPairView.Item("물", null, 0, null));
        assertThat(pair.corrected()).isTrue();
        assertThat(pair.eatenAt()).isEqualTo(YESTERDAY.atTime(12, 30));
        assertThat(pair.mealType()).isEqualTo("LUNCH");
        assertThat(pair.deleted()).isFalse();
        assertThat(service.findPair(today)).isEmpty();
        assertThat(service.findPair(failed.getId())).isEmpty();
        assertThat(service.findPair(Long.MAX_VALUE)).isEmpty();
    }

    // T12
    @Test
    void 사진은_대상_쌍만_GPS를_지워_돌려주고_원본은_그대로다() {
        // GPS가 남은 사진은 S15P31E101-328 전에 저장된 사진이다
        byte[] original = ExifFixtures.jpegWithGps();
        MealPhotoRecognition target =
                recognitionRepository.save(
                        MealPhotoRecognition.recognized(
                                MEMBER,
                                PhotoFixtures.storedAsIs(original.clone(), PhotoFormat.JPEG),
                                model("3"),
                                List.of(candidate(1, "쌀밥", "0.9"))));
        meal(target, YESTERDAY.atTime(12, 0), MealItem.unlisted("쌀밥").fromCandidate(1));
        MealPhotoRecognition today =
                recognitionRepository.save(
                        MealPhotoRecognition.recognized(
                                MEMBER,
                                PhotoFixtures.storedAsIs(original.clone(), PhotoFormat.JPEG),
                                model("3"),
                                List.of(candidate(1, "쌀밥", "0.9"))));
        meal(today, TODAY.atTime(8, 0), MealItem.unlisted("쌀밥").fromCandidate(1));
        flush();

        CorrectionPairPhoto photo = service.findPairPhoto(target.getId()).orElseThrow();

        assertThat(photo.mediaType()).isEqualTo("image/jpeg");
        assertThat(photo.content())
                .isEqualTo(PhotoGpsRemover.remove(original, PhotoFormat.JPEG))
                .hasSameSizeAs(original);
        assertThat(ExifFixtures.hasGpsValue(photo.content())).isFalse();
        int tiff = ExifFixtures.indexOf(photo.content(), new byte[] {'E', 'x', 'i', 'f', 0, 0}) + 6;
        assertThat(ExifFixtures.ifd0(photo.content(), tiff))
                .doesNotContainKey(ExifFixtures.GPS_INFO)
                .containsKey(ExifFixtures.ORIENTATION);
        assertThat(service.findPairPhoto(today.getId())).isEmpty();
        entityManager.clear();
        assertThat(
                        recognitionRepository
                                .findPhotoByIdAndMemberId(target.getId(), MEMBER)
                                .orElseThrow()
                                .getContent())
                .isEqualTo(original);
    }

    // 플랜 S15P31E101-283 T9. 탈퇴로 회원 ID를 지운 쌍도 같은 내용으로 검수 목록에 남는다(REQ-NF-09)
    @Test
    void 탈퇴한_회원의_쌍도_목록에_같은_내용으로_나온다() {
        long kept = keptPair(YESTERDAY.atTime(12, 0));
        long deleted = keptPair(YESTERDAY.atTime(13, 0));
        deleteMeal(deleted);
        flush();
        CorrectionPairPage before = service.findPairs(THIS_MONTH, Set.of(), 0, 20);

        forgetMember();

        CorrectionPairPage after = service.findPairs(THIS_MONTH, Set.of(), 0, 20);
        assertThat(ids(after)).containsExactly(deleted, kept);
        assertThat(after.items()).isEqualTo(before.items());
        assertThat(after.items().getFirst().deleted()).isTrue();
        assertThat(after.totalElements()).isEqualTo(2);
    }

    // 플랜 S15P31E101-283 T10
    @Test
    void 탈퇴한_회원의_쌍도_상세와_사진을_돌려준다() {
        byte[] original = ExifFixtures.jpegWithGps();
        MealPhotoRecognition target =
                recognitionRepository.save(
                        MealPhotoRecognition.recognized(
                                MEMBER,
                                PhotoFixtures.storedAsIs(original.clone(), PhotoFormat.JPEG),
                                model("3"),
                                List.of(candidate(1, "쌀밥", "0.9"))));
        meal(target, YESTERDAY.atTime(12, 0), MealItem.unlisted("김밥").fromCandidate(1));
        flush();
        CorrectionPairView before = service.findPair(target.getId()).orElseThrow();

        forgetMember();

        assertThat(service.findPair(target.getId())).contains(before);
        CorrectionPairPhoto photo = service.findPairPhoto(target.getId()).orElseThrow();
        assertThat(photo.content()).isEqualTo(PhotoGpsRemover.remove(original, PhotoFormat.JPEG));
        assertThat(ExifFixtures.hasGpsValue(photo.content())).isFalse();
    }

    // 플랜 S15P31E101-283 T11. 이미 검수한 쌍은 사진 인식 ID로 빠지므로 비식별화한 뒤에도 검수 결과와의 연결이 유지된다
    @Test
    void 이미_검수한_탈퇴_회원의_쌍은_목록에서_빠진다() {
        long reviewed = keptPair(YESTERDAY.atTime(8, 0));
        long unreviewed = keptPair(YESTERDAY.atTime(9, 0));
        flush();

        forgetMember();

        CorrectionPairPage page = service.findPairs(THIS_MONTH, Set.of(reviewed), 0, 20);
        assertThat(ids(page)).containsExactly(unreviewed);
        assertThat(page.totalElements()).isEqualTo(1);
    }

    /** 탈퇴 처리와 같은 문장으로 이 테스트 회원의 사진 인식과 사진 식사에서 회원 ID를 지운다. */
    private void forgetMember() {
        recognitionRepository.clearMemberId(MEMBER);
        mealRepository.clearMemberIdOfPhotoMeals(MEMBER);
        entityManager.clear();
        assertThat(
                        entityManager
                                .createQuery(
                                        "select count(m) from Meal m where m.memberId = :member",
                                        Long.class)
                                .setParameter("member", MEMBER)
                                .getSingleResult())
                .isZero();
    }

    private long keptPair(LocalDateTime eatenAt) {
        MealPhotoRecognition recognition = recognition("3", candidate(1, "쌀밥", "0.9"));
        meal(recognition, eatenAt, MealItem.unlisted("쌀밥").fromCandidate(1));
        return recognition.getId();
    }

    private long pairWithConfidence(LocalDateTime eatenAt, String top, String second) {
        MealPhotoRecognition recognition =
                recognition("3", candidate(1, "쌀밥", top), candidate(2, "김치", second));
        meal(
                recognition,
                eatenAt,
                MealItem.unlisted("쌀밥").fromCandidate(1),
                MealItem.unlisted("김치").fromCandidate(2));
        return recognition.getId();
    }

    private MealPhotoRecognition recognition(String version, RecognitionCandidate... candidates) {
        return recognitionRepository.save(
                MealPhotoRecognition.recognized(
                        MEMBER, photo(), model(version), List.of(candidates)));
    }

    private Meal meal(MealPhotoRecognition recognition, LocalDateTime eatenAt, MealItem... items) {
        return mealRepository.save(
                Meal.record(
                        UUID.randomUUID().toString(),
                        MEMBER,
                        1,
                        eatenAt,
                        MealType.LUNCH,
                        List.of(items),
                        recognition == null ? null : MealPhotoReference.of(recognition),
                        eatenAt));
    }

    private void deleteMeal(long photoRecognitionId) {
        Meal meal = mealRepository.findByPhotoRecognitionId(photoRecognitionId).orElseThrow();
        meal.delete(meal.getEatenAt().plusSeconds(1));
    }

    private void flush() {
        entityManager.flush();
        entityManager.clear();
    }

    private static List<Long> ids(CorrectionPairPage page) {
        return page.items().stream().map(CorrectionPairView::photoRecognitionId).toList();
    }

    private static CorrectionPairFilter filter(Boolean corrected) {
        return new CorrectionPairFilter(MONTH_START, null, corrected, null, null, null, null);
    }

    private static CorrectionPairFilter foodName(String foodName) {
        return new CorrectionPairFilter(MONTH_START, null, null, foodName, null, null, null);
    }

    private static MealPhoto photo() {
        return MealPhoto.of(PhotoFixtures.jpeg());
    }

    private static RecognitionModel model(String version) {
        return new RecognitionModel("nyamnyam-vision", version, "Production");
    }

    private static RecognitionCandidate candidate(int rank, String name, String confidence) {
        return RecognitionCandidate.unlisted(rank, "0" + rank, new BigDecimal(confidence), name);
    }

    private static RecognitionCandidate listed(int rank, Food food, String confidence) {
        return RecognitionCandidate.listed(rank, "0" + rank, new BigDecimal(confidence), food);
    }

    private static Food food(String name) {
        return new Food(
                "S-" + UUID.randomUUID().toString().substring(0, 8),
                name,
                new NutritionPer100g(
                        new BigDecimal("130"),
                        new BigDecimal("28.1"),
                        new BigDecimal("2.5"),
                        new BigDecimal("0.3")),
                210,
                true);
    }

    private static MealItem item(Food food, int grams) {
        return MealItem.ofFood(
                food.getId(), food.getName(), food.getNutritionPer100g(), new FoodAmount(grams));
    }
}
