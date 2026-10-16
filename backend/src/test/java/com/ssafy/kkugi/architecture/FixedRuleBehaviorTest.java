package com.ssafy.kkugi.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.meal.application.MealApplication;
import com.ssafy.kkugi.domain.meal.model.MealModel;
import com.ssafy.kkugi.domain.meal.presentation.MealPresentation;
import com.ssafy.kkugi.global.fixture.CommonRuleFixtures;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

class FixedRuleBehaviorTest {
    @Test
    void applicationOwnsTransactionAndEventPublisher() {
        assertAllowed(
                CleanArchitectureRulesTest.TRANSACTIONAL_IN_APPLICATION,
                MealApplication.TransactionalUseCase.class);
        assertAllowed(
                CleanArchitectureRulesTest.EVENT_PUBLISHER_IN_APPLICATION,
                MealApplication.Publisher.class);
        assertViolation(
                CleanArchitectureRulesTest.TRANSACTIONAL_IN_APPLICATION,
                MealPresentation.TransactionalController.class);
        assertViolation(
                CleanArchitectureRulesTest.EVENT_PUBLISHER_IN_APPLICATION,
                MealPresentation.PublishesEvent.class);
        assertViolation(
                CleanArchitectureRulesTest.TRANSACTIONAL_IN_APPLICATION,
                CommonRuleFixtures.TransactionalConfiguration.class);
        assertViolation(
                CleanArchitectureRulesTest.EVENT_PUBLISHER_IN_APPLICATION,
                CommonRuleFixtures.Publisher.class);
    }

    @Test
    void applicationCannotUseHttpTypesAndPresentationCannotReturnEntity() {
        assertViolation(
                CleanArchitectureRulesTest.CORE_NO_HTTP_TYPES, MealApplication.UsesServlet.class);
        assertViolation(
                CleanArchitectureRulesTest.CORE_NO_HTTP_TYPES,
                MealApplication.UsesResponseEntity.class);
        assertViolation(
                CleanArchitectureRulesTest.CORE_NO_HTTP_TYPES,
                MealApplication.UsesApiResponse.class);
        assertViolation(
                CleanArchitectureRulesTest.CORE_NO_HTTP_TYPES, MealModel.UsesApiResponse.class);
        assertViolation(
                CleanArchitectureRulesTest.PRESENTATION_NO_ENTITY_RETURN,
                MealPresentation.ReturnsEntity.class);
    }

    @Test
    void applicationCannotUseCommonInfrastructure() {
        assertViolation(
                CleanArchitectureRulesTest.APPLICATION_NO_COMMON_INFRASTRUCTURE,
                MealApplication.UsesCommonInfrastructure.class);
    }

    private static void assertAllowed(com.tngtech.archunit.lang.ArchRule rule, Class<?> type) {
        assertThat(rule.evaluate(new ClassFileImporter().importClasses(type)).hasViolation())
                .isFalse();
    }

    private static void assertViolation(com.tngtech.archunit.lang.ArchRule rule, Class<?> type) {
        assertThat(rule.evaluate(new ClassFileImporter().importClasses(type)).hasViolation())
                .isTrue();
    }
}
