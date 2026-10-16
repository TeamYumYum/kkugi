package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.workout.application.PublicWorkoutLookup;
import com.ssafy.kkugi.domain.workout.entity.LegacyWorkoutEntity;
import com.ssafy.kkugi.domain.workout.infrastructure.WorkoutInfrastructure;
import com.ssafy.kkugi.domain.workout.model.WorkoutModel;
import com.ssafy.kkugi.domain.workout.repository.LegacyWorkoutRepository;

public class CrossContextReferences {
    public static class PublicLookup {
        PublicWorkoutLookup lookup;
    }

    public static class OtherModel {
        WorkoutModel model;
    }

    public static class OtherInfrastructure {
        WorkoutInfrastructure adapter;
    }

    public static class OtherLegacyEntity {
        LegacyWorkoutEntity entity;
    }

    public static class OtherLegacyRepository {
        LegacyWorkoutRepository repository;
    }
}
