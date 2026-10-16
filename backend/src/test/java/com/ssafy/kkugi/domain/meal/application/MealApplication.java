package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.infrastructure.MealInfrastructure;
import com.ssafy.kkugi.domain.meal.model.MealModel;
import com.ssafy.kkugi.domain.meal.presentation.MealPresentation;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.infrastructure.ai.CommonAiClient;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;

public class MealApplication {
    public static class Allowed {
        MealModel model;
        MealModel.Repository repository;
    }

    public static class UsesInfrastructure {
        MealInfrastructure.Allowed value;
    }

    public static class UsesPresentation {
        MealPresentation.Allowed value;
    }

    @Transactional
    public static class TransactionalUseCase {}

    public static class Publisher {
        ApplicationEventPublisher publisher;
    }

    public static class UsesServlet {
        HttpServletRequest request;
    }

    public static class UsesResponseEntity {
        ResponseEntity<String> response;
    }

    public static class UsesRequestDto {
        MealPresentation.RequestDto request;
    }

    public static class UsesApiResponse {
        ApiResponse<?> response;
    }

    public static class UsesCommonInfrastructure {
        CommonAiClient client;
    }
}
