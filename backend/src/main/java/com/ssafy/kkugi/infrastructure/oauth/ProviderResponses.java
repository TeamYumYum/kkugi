package com.ssafy.kkugi.infrastructure.oauth;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/** provider 응답을 읽는 공통 도우미. provider의 오류 본문은 밖으로 내보내지 않는다(API 규약 12장과 같은 원칙). */
final class ProviderResponses {

    private ProviderResponses() {}

    /** 스칼라 노드를 문자열로. 카카오 회원 번호처럼 숫자로 오는 ID도 문자열로 저장한다. */
    static String requiredText(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || value.isNull()) {
            throw new BusinessException(ErrorCode.AUTH_SOCIAL_TOKEN_INVALID);
        }
        return value.isNumber() ? value.numberValue().toString() : value.asString();
    }

    static String optionalText(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String text = node.asString();
        return text.isBlank() ? null : text;
    }

    /** 4xx는 토큰 문제, 그 밖의 HTTP·네트워크 실패는 서버 오류로 바꾼다. */
    static BusinessException translate(RestClientException e) {
        if (e instanceof RestClientResponseException response
                && response.getStatusCode().is4xxClientError()) {
            return new BusinessException(ErrorCode.AUTH_SOCIAL_TOKEN_INVALID);
        }
        return new BusinessException(ErrorCode.INTERNAL_ERROR, "소셜 로그인 확인에 실패했다");
    }
}
