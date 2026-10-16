package com.ssafy.kkugi.domain.meal.infrastructure;

import com.ssafy.kkugi.domain.meal.application.MealApplication;
import com.ssafy.kkugi.domain.meal.model.MealModel;
import com.ssafy.kkugi.domain.meal.presentation.MealPresentation;

public class MealInfrastructure {
    public static class Allowed {
        MealModel model;
        MealModel.Repository repository;
        MealApplication.Allowed useCase;
    }

    public static class UsesPresentation {
        MealPresentation.Allowed value;
    }
}
