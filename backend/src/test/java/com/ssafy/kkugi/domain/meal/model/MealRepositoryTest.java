package com.ssafy.kkugi.domain.meal.model;

import static com.ssafy.kkugi.domain.meal.model.MealItemTest.rice;
import static com.ssafy.kkugi.domain.meal.model.MealTest.CLIENT_UUID;
import static com.ssafy.kkugi.domain.meal.model.MealTest.MEMBER_ID;
import static com.ssafy.kkugi.domain.meal.model.MealTest.at;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.RollbackException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

// 엔티티 매핑을 H2(MySQL 호환 모드)에서 확인한다. MySQL 마이그레이션은 compose MySQL에서 따로 확인한다.
@SpringBootTest
@Transactional
class MealRepositoryTest {

    @Autowired private MealRepository mealRepository;
    @Autowired private EntityManager entityManager;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private PlatformTransactionManager transactionManager;

    // T22
    @Test
    void 저장하고_식사_ID로_다시_읽는다() {
        LocalDateTime now = at(16, 12, 30);
        List<MealItem> items = List.of(rice(210), MealItem.unlisted("할머니 손만두"));
        mealRepository.save(
                Meal.record(CLIENT_UUID, MEMBER_ID, 1, now, MealType.LUNCH, items, now));
        entityManager.flush();
        entityManager.clear();

        Meal found = mealRepository.findByClientUuid(CLIENT_UUID).orElseThrow();

        assertThat(found.getMemberId()).isEqualTo(MEMBER_ID);
        assertThat(found.getEatenAt()).isEqualTo(now);
        assertThat(found.getMealType()).isEqualTo(MealType.LUNCH);
        assertThat(found.getItems()).containsExactlyElementsOf(items);
        assertThat(found.getItems().get(1).getAmount()).isEqualTo(FoodAmount.ZERO);
        assertThat(found.getItems().get(1).getNutritionPer100g()).isEqualTo(NutritionPer100g.ZERO);
        assertThat(found.getCreatedAt()).isEqualTo(now);
    }

    // T23
    @Test
    void 같은_식사_ID는_두_번_저장되지_않는다() {
        LocalDateTime now = at(16, 12, 30);
        mealRepository.save(
                Meal.record(
                        CLIENT_UUID, MEMBER_ID, 1, now, MealType.LUNCH, List.of(rice(210)), now));
        entityManager.flush();

        Meal duplicate =
                Meal.record(
                        CLIENT_UUID, MEMBER_ID, 1, now, MealType.LUNCH, List.of(rice(100)), now);

        // IDENTITY 키라 save가 바로 INSERT한다. 저장소 프록시를 거친 예외는 Spring 예외로 바뀐다
        assertThatThrownBy(
                        () -> {
                            mealRepository.save(duplicate);
                            entityManager.flush();
                        })
                .isInstanceOfAny(DataIntegrityViolationException.class, PersistenceException.class);
    }

    // T27
    @Test
    void 고친_항목_목록이_그대로_다시_읽힌다() {
        LocalDateTime now = at(16, 12, 0);
        mealRepository.save(
                Meal.record(
                        CLIENT_UUID,
                        MEMBER_ID,
                        1,
                        now,
                        MealType.LUNCH,
                        List.of(rice(210), rice(100)),
                        now));
        flushAndClear();
        List<List<MealItem>> changes =
                List.of(
                        // 2개 -> 1개
                        List.of(rice(150)),
                        // 1개 -> 3개
                        List.of(rice(150), rice(80), MealItem.unlisted("김치")),
                        // 목록에 있는 음식 -> 목록에 없는 음식
                        List.of(MealItem.unlisted("할머니 손만두"), rice(80), MealItem.unlisted("김치")));

        for (List<MealItem> items : changes) {
            mealRepository
                    .findByClientUuid(CLIENT_UUID)
                    .orElseThrow()
                    .change(now, MealType.LUNCH, items, at(16, 13, 0));
            flushAndClear();

            Meal found = mealRepository.findByClientUuid(CLIENT_UUID).orElseThrow();
            assertThat(found.getItems()).containsExactlyElementsOf(items);
        }
        Meal last = mealRepository.findByClientUuid(CLIENT_UUID).orElseThrow();
        assertThat(last.getItems().get(0).getNutritionPer100g()).isEqualTo(NutritionPer100g.ZERO);
        assertThat(last.totalNutrition().kcal()).isEqualTo(new BigDecimal("104"));
    }

    // T28
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 같은_식사를_동시에_고치면_나중_저장이_실패한다() {
        String uuid = "7c9e6679-7425-40de-944b-e07fc1f90ae7";
        LocalDateTime now = at(16, 12, 0);
        inTransaction(
                em ->
                        em.persist(
                                Meal.record(
                                        uuid,
                                        MEMBER_ID,
                                        1,
                                        now,
                                        MealType.LUNCH,
                                        List.of(rice(210)),
                                        now)));
        EntityManager first = entityManagerFactory.createEntityManager();
        EntityManager second = entityManagerFactory.createEntityManager();
        try {
            first.getTransaction().begin();
            second.getTransaction().begin();
            Meal readByFirst = findByUuid(first, uuid);
            Meal readBySecond = findByUuid(second, uuid);
            readBySecond.getItems();

            readByFirst.change(
                    now, MealType.LUNCH, List.of(rice(100), rice(150), rice(200)), at(16, 13, 0));
            first.getTransaction().commit();
            readBySecond.change(now, MealType.LUNCH, List.of(rice(50)), at(16, 13, 1));

            assertThatThrownBy(() -> second.getTransaction().commit())
                    .isInstanceOf(RollbackException.class)
                    .hasCauseInstanceOf(OptimisticLockException.class);
            inTransaction(
                    em ->
                            assertThat(findByUuid(em, uuid).getItems())
                                    .containsExactly(rice(100), rice(150), rice(200)));
        } finally {
            first.close();
            second.close();
            inTransaction(
                    em -> {
                        em.createNativeQuery(
                                        "delete from meal_item where meal_id in"
                                                + " (select id from meal where client_uuid = ?1)")
                                .setParameter(1, uuid)
                                .executeUpdate();
                        em.createNativeQuery("delete from meal where client_uuid = ?1")
                                .setParameter(1, uuid)
                                .executeUpdate();
                    });
        }
    }

    // 플랜 S15P31E101-283 T16. 탈퇴로 회원 ID가 지워진 식사는 회원 조건 조회와 잠금 조회에 나오지 않는다
    @Test
    void 회원_ID가_없는_식사는_회원_조건_조회와_잠금_조회에_나오지_않는다() {
        LocalDateTime now = at(16, 12, 30);
        Meal meal =
                mealRepository.save(
                        Meal.record(
                                CLIENT_UUID,
                                MEMBER_ID,
                                1,
                                now,
                                MealType.LUNCH,
                                List.of(rice(210)),
                                now));
        entityManager.flush();
        entityManager
                .createNativeQuery("update meal set member_id = null where id = ?1")
                .setParameter(1, meal.getId())
                .executeUpdate();
        entityManager.clear();

        assertThat(mealRepository.findActiveByIdAndMemberId(meal.getId(), MEMBER_ID)).isEmpty();
        assertThat(mealRepository.findOwnForUpdate(meal.getId(), MEMBER_ID)).isEmpty();
        assertThat(mealRepository.findByIdAndMemberId(meal.getId(), MEMBER_ID)).isEmpty();
        assertThat(mealRepository.findByClientUuid(CLIENT_UUID).orElseThrow().getMemberId())
                .isNull();
    }

    // 플랜 S15P31E101-283 T17. 탈퇴 처리가 버전을 올리므로, 그 전에 식사를 읽은 저장이 늦게 써도 회원 ID를 되살리지 못한다
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 사진_식사의_회원_ID_지우기는_버전을_올리고_늦은_저장을_실패시킨다() {
        long member = 9_283_017L;
        String uuid = "5b0e4c2a-283f-4d17-9a1e-0c7d3e2f1a17";
        LocalDateTime now = at(16, 12, 0);
        Long[] recognitionId = new Long[1];
        inTransaction(
                em -> {
                    MealPhotoRecognition recognition =
                            PhotoFixtures.separateFoods(
                                    member,
                                    MealPhoto.of(PhotoFixtures.jpeg()),
                                    PhotoFixtures.model(),
                                    List.of(PhotoFixtures.unlisted(1, "쌀밥")));
                    em.persist(recognition);
                    em.persist(
                            Meal.record(
                                    uuid,
                                    member,
                                    1,
                                    now,
                                    MealType.LUNCH,
                                    List.of(MealItem.unlisted("쌀밥").fromCandidate(1, 1)),
                                    MealPhotoReference.of(recognition),
                                    now));
                    recognitionId[0] = recognition.getId();
                });
        EntityManager stale = entityManagerFactory.createEntityManager();
        try {
            stale.getTransaction().begin();
            Meal readBefore = findByUuid(stale, uuid);
            readBefore.getItems();
            long versionBefore = readBefore.getVersion();

            int changed =
                    new TransactionTemplate(transactionManager)
                            .execute(status -> mealRepository.clearMemberIdOfPhotoMeals(member));
            readBefore.change(
                    now,
                    MealType.LUNCH,
                    List.of(MealItem.unlisted("김밥")),
                    new MealPhotoReference(recognitionId[0], member, List.of(1)),
                    at(16, 13, 0));

            assertThat(changed).isEqualTo(1);
            assertThatThrownBy(() -> stale.getTransaction().commit())
                    .isInstanceOf(RollbackException.class)
                    .hasCauseInstanceOf(OptimisticLockException.class);
            inTransaction(
                    em -> {
                        Meal found = findByUuid(em, uuid);
                        assertThat(found.getMemberId()).isNull();
                        assertThat(found.getVersion()).isEqualTo(versionBefore + 1);
                        assertThat(found.getItems())
                                .containsExactly(MealItem.unlisted("쌀밥").fromCandidate(1, 1));
                    });
        } finally {
            stale.close();
            inTransaction(
                    em -> {
                        em.createNativeQuery(
                                        "delete from meal_item where meal_id in"
                                                + " (select id from meal where client_uuid = ?1)")
                                .setParameter(1, uuid)
                                .executeUpdate();
                        em.createNativeQuery("delete from meal where client_uuid = ?1")
                                .setParameter(1, uuid)
                                .executeUpdate();
                        deleteRecognition(em, recognitionId[0]);
                    });
        }
    }

    /** 사진 인식과 그 후보·사진을 외래 키 순서대로 지운다. */
    static void deleteRecognition(EntityManager em, Long recognitionId) {
        if (recognitionId == null) {
            return;
        }
        Object photoId =
                em.createNativeQuery("select photo_id from meal_photo_recognition where id = ?1")
                        .setParameter(1, recognitionId)
                        .getSingleResult();
        em.createNativeQuery(
                        "delete from meal_photo_recognition_candidate where recognition_id = ?1")
                .setParameter(1, recognitionId)
                .executeUpdate();
        em.createNativeQuery("delete from meal_photo_recognition where id = ?1")
                .setParameter(1, recognitionId)
                .executeUpdate();
        em.createNativeQuery("delete from meal_photo where id = ?1")
                .setParameter(1, photoId)
                .executeUpdate();
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private void inTransaction(Consumer<EntityManager> work) {
        EntityManager em = entityManagerFactory.createEntityManager();
        try {
            em.getTransaction().begin();
            work.accept(em);
            em.getTransaction().commit();
        } finally {
            if (em.getTransaction().isActive()) {
                em.getTransaction().rollback();
            }
            em.close();
        }
    }

    private static Meal findByUuid(EntityManager em, String uuid) {
        return em.createQuery("select m from Meal m where m.clientUuid = :uuid", Meal.class)
                .setParameter("uuid", uuid)
                .getSingleResult();
    }
}
