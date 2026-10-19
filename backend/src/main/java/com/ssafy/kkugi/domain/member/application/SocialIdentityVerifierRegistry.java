package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * provider별 {@link SocialIdentityVerifier}를 찾아 준다. 개발용 {@code EMAIL_DEV}는 확인할 provider가 없어 여기 없다.
 */
@Component
public class SocialIdentityVerifierRegistry {

    private final Map<SocialProvider, SocialIdentityVerifier> verifiers =
            new EnumMap<>(SocialProvider.class);

    public SocialIdentityVerifierRegistry(List<SocialIdentityVerifier> verifiers) {
        for (SocialIdentityVerifier verifier : verifiers) {
            this.verifiers.put(verifier.provider(), verifier);
        }
    }

    public SocialIdentityVerifier get(SocialProvider provider) {
        SocialIdentityVerifier verifier = verifiers.get(provider);
        if (verifier == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "지원하지 않는 로그인 방식이다");
        }
        return verifier;
    }
}
