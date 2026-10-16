package com.ssafy.kkugi.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.meal.application.MealApplication;
import com.ssafy.kkugi.domain.meal.infrastructure.MealInfrastructure;
import com.ssafy.kkugi.domain.meal.model.MealModel;
import com.ssafy.kkugi.domain.meal.presentation.MealPresentation;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

class LayerRuleBehaviorTest {
    @Test
    void inwardDependenciesAreAllowed() {
        assertAllowed(
                MealPresentation.Allowed.class, MealApplication.Allowed.class, MealModel.class);
        assertAllowed(MealApplication.Allowed.class, MealModel.class, MealModel.Repository.class);
        assertAllowed(
                MealInfrastructure.Allowed.class, MealModel.class, MealApplication.Allowed.class);
    }

    @Test
    void outwardDependenciesAreRejected() {
        assertViolation(MealModel.UsesApplication.class, MealApplication.Allowed.class);
        assertViolation(MealModel.UsesPresentation.class, MealPresentation.Allowed.class);
        assertViolation(MealModel.UsesInfrastructure.class, MealInfrastructure.Allowed.class);
        assertViolation(MealApplication.UsesPresentation.class, MealPresentation.Allowed.class);
        assertViolation(MealApplication.UsesInfrastructure.class, MealInfrastructure.Allowed.class);
        assertViolation(
                MealPresentation.UsesInfrastructure.class, MealInfrastructure.Allowed.class);
        assertViolation(MealInfrastructure.UsesPresentation.class, MealPresentation.Allowed.class);
        assertViolation(MealApplication.UsesRequestDto.class, MealPresentation.RequestDto.class);
    }

    private static void assertAllowed(Class<?>... classes) {
        var imported = new ClassFileImporter().importClasses(classes);
        assertThat(LayerRulesArchitectureTest.CONFIGURED_LAYERS.evaluate(imported).hasViolation())
                .isFalse();
    }

    private static void assertViolation(Class<?>... classes) {
        var imported = new ClassFileImporter().importClasses(classes);
        assertThat(LayerRulesArchitectureTest.CONFIGURED_LAYERS.evaluate(imported).hasViolation())
                .isTrue();
    }
}
