package com.ssafy.kkugi.domain.meal.presentation;

import com.ssafy.kkugi.domain.meal.application.MealApplication;
import com.ssafy.kkugi.domain.meal.infrastructure.MealInfrastructure;
import com.ssafy.kkugi.domain.meal.model.MealModel;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

public class MealPresentation {
    public record RequestDto(String value) {}

    public static class Allowed {
        MealApplication.Allowed useCase;
        MealModel model;
    }

    public static class UsesInfrastructure {
        MealInfrastructure.Allowed value;
    }

    @Transactional
    public static class TransactionalController {}

    public static class PublishesEvent {
        ApplicationEventPublisher publisher;
    }

    public static class ReturnsEntity {
        public MealModel get() {
            return null;
        }
    }
}
