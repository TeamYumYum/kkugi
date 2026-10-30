package com.ssafy.kkugi.infrastructure.fcm;

import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/** 테스트용 서비스 계정 키. 이 실행에서 만든 RSA 키라 실제 Google 계정과 관계가 없고 네트워크를 쓰지 않는다. */
final class FcmTestKeys {

    private FcmTestKeys() {}

    static String serviceAccountJsonBase64() {
        return Base64.getEncoder()
                .encodeToString(serviceAccountJson().getBytes(StandardCharsets.UTF_8));
    }

    static String serviceAccountJson() {
        String pem;
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            byte[] pkcs8 = generator.generateKeyPair().getPrivate().getEncoded();
            pem =
                    "-----BEGIN PRIVATE KEY-----\\n"
                            + Base64.getEncoder().encodeToString(pkcs8)
                            + "\\n-----END PRIVATE KEY-----\\n";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        return """
                {"type":"service_account","project_id":"kkugi-test","private_key_id":"test-key",\
                "private_key":"%s","client_email":"fcm-sender@kkugi-test.iam.gserviceaccount.com",\
                "client_id":"1","token_uri":"https://oauth2.googleapis.com/token"}"""
                .formatted(pem);
    }
}
