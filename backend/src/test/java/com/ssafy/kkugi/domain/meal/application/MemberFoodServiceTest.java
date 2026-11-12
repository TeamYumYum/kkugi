package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

// 플랜 S15P31E101-656 T6~T8, T17. 탈퇴 정리는 새 트랜잭션을 열므로 테스트를 트랜잭션으로 감싸지 않고 앞뒤로 이 테스트의 음식을 지운다.
@SpringBootTest
class MemberFoodServiceTest {

    private static final long A = 9_656_001L;
    private static final long B = 9_656_002L;
    private static final UUID CLIENT = UUID.fromString("5d0a3b7e-1c2f-4e8a-9b6d-7f3e2a1c0d9b");

    @Autowired private MemberFoodService service;
    @Autowired private MealWithdrawalWriter withdrawalWriter;
    @Autowired private FoodRepository foodRepository;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    @AfterEach
    void clean() {
        jdbc.update(
                "delete from food where source_id like 'MEMBER:%' or source_id = 'T656-CATALOG'");
    }

    // T6
    @Test
    void 같은_회원이_같은_생성_ID로_다시_보내면_음식은_하나다() {
        MemberFoodService.Created first = create(A, CLIENT);
        MemberFoodService.Created second = create(A, CLIENT);

        assertThat(first.created()).isTrue();
        assertThat(second.created()).isFalse();
        assertThat(second.food().id()).isEqualTo(first.food().id());
        assertThat(second.food().owned()).isTrue();
        assertThat(memberFoodCount()).isOne();
    }

    // T7
    @Test
    void 다른_회원이_쓴_생성_ID는_충돌이다() {
        long id = create(A, CLIENT).food().id();

        assertError(() -> create(B, CLIENT), ErrorCode.CONFLICT);
        Food food = foodRepository.findById(id).orElseThrow();
        assertThat(food.isOwnedBy(A)).isTrue();
        assertThat(memberFoodCount()).isOne();
    }

    // T8
    @Test
    void 공용_음식과_다른_회원의_음식과_없는_ID는_숨기지_못한다() {
        long mine = create(A, CLIENT).food().id();
        long catalog =
                foodRepository
                        .save(
                                new Food(
                                        "T656-CATALOG",
                                        "김밥",
                                        new NutritionPer100g(
                                                new BigDecimal("140"),
                                                BigDecimal.ONE,
                                                BigDecimal.ONE,
                                                BigDecimal.ONE),
                                        230,
                                        true))
                        .getId();

        assertError(() -> service.hide(B, mine), ErrorCode.NOT_FOUND);
        assertError(() -> service.hide(A, catalog), ErrorCode.NOT_FOUND);
        assertError(() -> service.hide(A, 999_999_999L), ErrorCode.NOT_FOUND);
        assertThat(foodRepository.findById(mine).orElseThrow().isActive()).isTrue();
        assertThat(foodRepository.findById(catalog).orElseThrow().isActive()).isTrue();

        service.hide(A, mine);
        service.hide(A, mine);
        assertThat(foodRepository.findById(mine).orElseThrow().isActive()).isFalse();
    }

    // 리뷰 U3. 같은 생성 ID의 첫 요청이 동시에 와서 저장이 유일 제약에 걸리면, 먼저 저장된 음식을 재전송처럼 돌려준다
    @Test
    void 같은_생성_ID의_동시_저장에서_진_쪽은_먼저_만든_음식을_받는다() {
        FoodRepository repository = org.mockito.Mockito.mock(FoodRepository.class);
        Food winner = Food.memberOwned(A, CLIENT, "할머니 손만두", 200, 450, null, null, null);
        org.mockito.BDDMockito.given(repository.findBySourceId(Food.memberSourceId(CLIENT)))
                .willReturn(java.util.Optional.empty(), java.util.Optional.of(winner));
        org.mockito.BDDMockito.given(repository.save(org.mockito.ArgumentMatchers.any()))
                .willThrow(new org.springframework.dao.DataIntegrityViolationException("dup"));

        MemberFoodService.Created result =
                new MemberFoodService(repository)
                        .create(A, CLIENT, "할머니 손만두", 200, 450, null, null, null);

        assertThat(result.created()).isFalse();
        assertThat(result.food().owned()).isTrue();
    }

    // 리뷰 U3. 유일 제약 위반인데 다시 읽어도 없으면 원래 예외를 올린다
    @Test
    void 다시_읽어도_없는_무결성_위반은_그대로_올린다() {
        FoodRepository repository = org.mockito.Mockito.mock(FoodRepository.class);
        org.mockito.BDDMockito.given(repository.findBySourceId(org.mockito.ArgumentMatchers.any()))
                .willReturn(java.util.Optional.empty());
        org.mockito.BDDMockito.given(repository.save(org.mockito.ArgumentMatchers.any()))
                .willThrow(new org.springframework.dao.DataIntegrityViolationException("other"));

        assertThatThrownBy(
                        () ->
                                new MemberFoodService(repository)
                                        .create(A, CLIENT, "할머니 손만두", 200, 450, null, null, null))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    // T17
    @Test
    void 탈퇴하면_개인_음식은_제공을_멈추고_소유자를_지운다() {
        long first = create(A, CLIENT).food().id();
        long second = create(A, UUID.randomUUID()).food().id();
        long others = create(B, UUID.randomUUID()).food().id();

        withdrawalWriter.forget(A);
        withdrawalWriter.forget(A);

        for (long id : new long[] {first, second}) {
            Food food = foodRepository.findById(id).orElseThrow();
            assertThat(food.isActive()).isFalse();
            assertThat(food.getOwnerMemberId()).isNull();
            assertThat(food.getName()).isEqualTo("할머니 손만두");
        }
        Food kept = foodRepository.findById(others).orElseThrow();
        assertThat(kept.isActive()).isTrue();
        assertThat(kept.isOwnedBy(B)).isTrue();
    }

    private MemberFoodService.Created create(long memberId, UUID clientUuid) {
        return service.create(memberId, clientUuid, "할머니 손만두", 200, 450, null, null, null);
    }

    private int memberFoodCount() {
        return jdbc.queryForObject(
                "select count(*) from food where source_id like 'MEMBER:%'", Integer.class);
    }

    private static void assertError(
            org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
