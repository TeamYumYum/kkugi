package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.MealException;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/** 식사 저장(REQ-MEAL-06·07·13). 같은 UUID의 저장은 저장 순번으로 순서를 맞춘다(docs/design/models/meal.md 1.1). */
@Slf4j
@Service
@RequiredArgsConstructor
public class MealCommandService {

    /** 경합이 아닌 실패를 끝없이 다시 쓰지 않도록 시도 횟수를 제한한다. */
    static final int MAX_ATTEMPTS = 3;

    private final MealWriter writer;
    private final MealClock clock;

    /**
     * 목록에 없는 음식으로 식사를 저장한다. 이름 형식은 저장소를 보기 전에 확인한다. 트랜잭션은 {@link MealWriter}에만 있고, 동시 요청과 경합해 유일
     * 제약이나 낙관적 잠금에 걸리면 그 트랜잭션이 롤백된 뒤 새 트랜잭션으로 다시 쓴다. 바깥 트랜잭션 안에서 부르면 다시 쓰기가 같은 트랜잭션에 묶여 실패하므로 트랜잭션
     * 밖에서만 부른다. 그래도 실패하면 원래 예외를 그대로 올린다.
     */
    public MealSaveResult saveUnlisted(MealSaveCommand command) {
        List<MealItem> items = command.foodNames().stream().map(MealItem::unlisted).toList();
        if (items.isEmpty()) {
            throw new MealException.ItemRequired();
        }
        LocalDateTime eatenAt = MealClock.toSeoul(command.eatenAt());
        LocalDateTime now = clock.now();
        for (int attempt = 1; ; attempt++) {
            try {
                return writer.write(
                        command.memberId(),
                        command.clientUuid(),
                        command.clientRevision(),
                        eatenAt,
                        command.mealType(),
                        items,
                        now);
            } catch (DataIntegrityViolationException | ConcurrencyFailureException e) {
                if (attempt >= MAX_ATTEMPTS) {
                    throw e;
                }
                log.info("같은 식사 UUID의 저장 경합으로 다시 쓴다. attempt={}", attempt, e);
            }
        }
    }
}
