package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.MealException;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.LocalDateTime;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.stereotype.Service;

/**
 * 오늘 식사의 수정·삭제(REQ-MEAL-09). 회원 자신의 식사만 다루고, 당일 판단은 서버가 명령을 받은 한국 시각으로 한다(REQ-NF-06).
 *
 * <p>같은 식사의 수정·삭제는 {@link MealMutationWriter}가 행 잠금으로 한 줄로 세운다. 잠금을 기다린 요청은 앞 요청이 커밋한 상태 위에 적용되므로,
 * 잠금을 얻은 뒤에도 클라이언트가 본 버전과 같을 때만 적용한다. 버전이 다르면 아무것도 바꾸지 않고 {@link MealVersionConflictException}을
 * 던진다(docs/design/models/meal.md 7장).
 *
 * <p>잠금 대기 시간 초과나 교착처럼 경합으로 실패하면 그 트랜잭션이 롤백된 뒤 새 트랜잭션으로 다시 적용한다. 세 번 모두 실패하면 아무것도 바꾸지 않고 409
 * CONFLICT로 알린다. 바깥 트랜잭션 안에서 부르면 다시 쓰기가 같은 트랜잭션에 묶이므로 트랜잭션 밖에서만 부른다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MealMutationService {

    /** 경합이 아닌 실패를 끝없이 다시 쓰지 않도록 시도 횟수를 제한한다. */
    static final int MAX_ATTEMPTS = 3;

    private final MealMutationWriter writer;
    private final MealClock clock;

    /** 오늘 식사의 시각, 구분, 항목 전체를 바꾼다. HTTP 요청의 항목 형식은 요청 DTO의 Bean Validation이 먼저 확인한다. */
    public ChangedMeal change(MealChangeCommand command) {
        return change(command, null);
    }

    public ChangedMeal change(MealChangeCommand command, MealIdempotencyRequest idempotency) {
        if (command.items().isEmpty()) {
            throw new MealException.ItemRequired();
        }
        LocalDateTime eatenAt = MealClock.toSeoul(command.eatenAt());
        LocalDateTime now = clock.now();
        return retryOnConflict(
                () ->
                        writer.change(
                                command.memberId(),
                                command.mealId(),
                                eatenAt,
                                command.mealType(),
                                command.items(),
                                now,
                                command.expectedVersion(),
                                idempotency));
    }

    /** 오늘 식사를 지운다. 이미 지운 식사는 버전과 관계없이 그대로 두고 성공한다. */
    public void delete(long memberId, long mealId, long expectedVersion) {
        delete(memberId, mealId, expectedVersion, null);
    }

    public void delete(
            long memberId, long mealId, long expectedVersion, MealIdempotencyRequest idempotency) {
        LocalDateTime now = clock.now();
        retryOnConflict(
                () -> {
                    writer.delete(memberId, mealId, now, expectedVersion, idempotency);
                    return null;
                });
    }

    private <T> T retryOnConflict(Supplier<T> write) {
        for (int attempt = 1; ; attempt++) {
            try {
                return write.get();
            } catch (ConcurrencyFailureException e) {
                if (attempt >= MAX_ATTEMPTS) {
                    log.warn("같은 식사의 동시 변경이 겹쳐 적용하지 못했다. attempts={}", attempt, e);
                    throw new BusinessException(
                            ErrorCode.CONFLICT, "같은 식사의 다른 변경과 겹쳐 적용하지 못했다. 다시 보내야 한다");
                }
                log.info("같은 식사의 동시 변경으로 다시 쓴다. attempt={}", attempt, e);
            }
        }
    }
}
