package com.ssafy.kkugi.ddd;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.meal.application.CrossContextReferences;
import com.ssafy.kkugi.domain.meal.application.MealApplication;
import com.ssafy.kkugi.domain.meal.model.MealModel;
import com.ssafy.kkugi.domain.workout.application.PublicWorkoutLookup;
import com.ssafy.kkugi.domain.workout.entity.LegacyWorkoutEntity;
import com.ssafy.kkugi.domain.workout.infrastructure.WorkoutInfrastructure;
import com.ssafy.kkugi.domain.workout.model.WorkoutModel;
import com.ssafy.kkugi.domain.workout.repository.LegacyWorkoutRepository;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.Test;

class ContextDependencyTest {
    private static final String PREFIX = "com.ssafy.kkugi.domain.";
    private static final ArchRule NO_CROSS_CONTEXT_INTERNALS =
            classes()
                    .that()
                    .resideInAPackage(PREFIX + ".")
                    .should(notDependOnOtherContextInternals())
                    .because("다른 컨텍스트의 모델과 저장 구현은 공개 조회 서비스나 이벤트로 접근한다")
                    .allowEmptyShould(true);

    @Test
    void productionCodeRespectsContextBoundary() {
        NO_CROSS_CONTEXT_INTERNALS.check(
                new ClassFileImporter()
                        .withImportOption(new DoNotIncludeTests())
                        .importPackages("com.ssafy.kkugi"));
    }

    @Test
    void ownModelAndRepositoryAndOtherPublicServiceAreAllowed() {
        var imported =
                new ClassFileImporter()
                        .importClasses(
                                MealApplication.Allowed.class,
                                MealModel.class,
                                MealModel.Repository.class,
                                CrossContextReferences.PublicLookup.class,
                                PublicWorkoutLookup.class);
        assertThat(NO_CROSS_CONTEXT_INTERNALS.evaluate(imported).hasViolation()).isFalse();
    }

    @Test
    void otherModelAndInfrastructureAreRejected() {
        assertViolation(CrossContextReferences.OtherModel.class, WorkoutModel.class);
        assertViolation(
                CrossContextReferences.OtherInfrastructure.class, WorkoutInfrastructure.class);
    }

    @Test
    void otherLegacyEntityAndRepositoryAreRejected() {
        assertViolation(CrossContextReferences.OtherLegacyEntity.class, LegacyWorkoutEntity.class);
        assertViolation(
                CrossContextReferences.OtherLegacyRepository.class, LegacyWorkoutRepository.class);
    }

    private static void assertViolation(Class<?> origin, Class<?> target) {
        var imported = new ClassFileImporter().importClasses(origin, target);
        assertThat(NO_CROSS_CONTEXT_INTERNALS.evaluate(imported).hasViolation()).isTrue();
    }

    private static ArchCondition<JavaClass> notDependOnOtherContextInternals() {
        return new ArchCondition<>("not depend on another context's internal packages") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                String own = contextOf(origin.getPackageName());
                for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                    String targetPackage = dependency.getTargetClass().getPackageName();
                    String target = contextOf(targetPackage);
                    if (target != null && !target.equals(own) && isInternal(targetPackage)) {
                        events.add(
                                SimpleConditionEvent.violated(
                                        dependency, dependency.getDescription()));
                    }
                }
            }
        };
    }

    private static String contextOf(String packageName) {
        if (!packageName.startsWith(PREFIX)) {
            return null;
        }
        String rest = packageName.substring(PREFIX.length());
        int dot = rest.indexOf('.');
        return dot < 0 ? rest : rest.substring(0, dot);
    }

    private static boolean isInternal(String packageName) {
        String rest = packageName.substring(PREFIX.length());
        int dot = rest.indexOf('.');
        if (dot < 0) {
            return false;
        }
        String first = rest.substring(dot + 1).split("\\.", 2)[0];
        return first.equals("model")
                || first.equals("infrastructure")
                || first.equals("entity")
                || first.equals("repository");
    }
}
