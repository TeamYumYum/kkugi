package com.ssafy.kkugi.domain.meal.model;

import com.ssafy.kkugi.domain.meal.application.MealApplication;
import com.ssafy.kkugi.domain.meal.infrastructure.MealInfrastructure;
import com.ssafy.kkugi.domain.meal.presentation.MealPresentation;
import com.ssafy.kkugi.global.response.ApiResponse;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class MealModel {
    @Id private Long id;

    public interface Repository {
        MealModel find();
    }

    public static class UsesApplication {
        MealApplication.Allowed value;
    }

    public static class UsesInfrastructure {
        MealInfrastructure.Allowed value;
    }

    public static class UsesPresentation {
        MealPresentation.Allowed value;
    }

    public static class UsesApiResponse {
        ApiResponse<?> response;
    }
}
