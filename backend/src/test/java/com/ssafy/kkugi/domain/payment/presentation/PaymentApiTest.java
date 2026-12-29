package com.ssafy.kkugi.domain.payment.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.payment.FakeTossServer.Fault;
import com.ssafy.kkugi.domain.payment.PaymentFixtures;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 결제 API와 웹훅을 HTTP로 본다. 플랜 T3(인가)과 T10(위조 웹훅)을 포함한다. */
@AutoConfigureMockMvc
class PaymentApiTest extends PaymentFixtures {
    private static final String WEBHOOK = "/api/v1/payments/webhooks/toss";

    @Autowired MockMvc mvc;
    @Autowired JwtTokenService jwt;
    @MockitoBean MemberOnboardingStatus onboarding;

    @BeforeEach
    void onboarded() {
        given(onboarding.isOnboarded(anyLong())).willReturn(true);
    }

    @Test
    void 주문부터_승인까지_HTTP로_결제한다() throws Exception {
        mvc.perform(get("/api/v1/payments/products").header("Authorization", bearer(A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.provider").value("TOSS"))
                .andExpect(jsonPath("$.data.clientKey").value("test_ck_unit"))
                .andExpect(jsonPath("$.data.products[0].amount").value(PRICE));

        String body =
                "{\"clientRequestId\":\"%s\",\"productCode\":\"AI_ROUTINE_5\"}"
                        .formatted(UUID.randomUUID());
        String created =
                mvc.perform(
                                post("/api/v1/payments/orders")
                                        .header("Authorization", bearer(A))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.status").value("READY"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String orderNo = JsonPath.read(created, "$.data.orderNo");
        String key = TOSS.authorize(orderNo, PRICE);

        confirm(A, orderNo, key, PRICE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.approvedAt").isNotEmpty());
        assertThat(passes(A)).isEqualTo(5);
    }

    @Test
    void 로그인하지_않았거나_내_주문이_아니면_막는다() throws Exception {
        String orderNo = order(A).orderNo();
        String key = TOSS.authorize(orderNo, PRICE);

        mvc.perform(get("/api/v1/payments/orders/{orderNo}", orderNo))
                .andExpect(status().isUnauthorized());
        confirm(B, orderNo, key, PRICE)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PAYMENT_ORDER_NOT_FOUND"));
        confirm(A, orderNo, key, 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("PAYMENT_AMOUNT_MISMATCH"));
        assertThat(TOSS.confirmRequests()).isZero();
    }

    @Test
    void 서명한_웹훅이_오면_복구를_기다리지_않고_확정한다() throws Exception {
        String orderNo = unknownOrder(Fault.APPROVE_THEN_DROP);

        webhook(orderNo, "DONE", SECURITY_KEY).andExpect(status().isOk());
        webhook(orderNo, "DONE", SECURITY_KEY).andExpect(status().isOk());

        assertThat(orderStatus(orderNo)).isEqualTo("PAID");
        assertThat(ledgerRows()).isEqualTo(1);
        assertThat(passes(A)).isEqualTo(5);
    }

    @Test
    void 서명이_틀린_웹훅은_거부한다() throws Exception {
        String orderNo = unknownOrder(Fault.APPROVE_THEN_DROP);

        webhook(orderNo, "DONE", "wrong-key")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("PAYMENT_WEBHOOK_REJECTED"));
        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());

        assertThat(orderStatus(orderNo)).isEqualTo("UNKNOWN");
    }

    @Test
    void 서명이_맞아도_본문의_상태를_믿지_않고_결제사_조회를_따른다() throws Exception {
        String orderNo = unknownOrder(Fault.DROP);

        // 결제사에는 승인 기록이 없다. 본문이 DONE이라고 해도 결제로 보지 않고, 웹훅이 승인을 다시 부르지도 않는다
        int requests = TOSS.confirmRequests();
        webhook(orderNo, "DONE", SECURITY_KEY).andExpect(status().isOk());

        assertThat(orderStatus(orderNo)).isEqualTo("UNKNOWN");
        assertThat(TOSS.confirmRequests()).isEqualTo(requests);
        assertThat(passes(A)).isZero();
    }

    @Test
    void 모르는_주문의_웹훅은_받고_아무것도_하지_않는다() throws Exception {
        webhook("KK-none", "DONE", SECURITY_KEY).andExpect(status().isOk());

        assertThat(ledgerRows()).isZero();
    }

    private String unknownOrder(Fault fault) {
        TOSS.faults(orderNo -> fault);
        String orderNo = order(A).orderNo();
        confirms.confirm(A, orderNo, TOSS.authorize(orderNo, PRICE), PRICE);
        assertThat(orderStatus(orderNo)).isEqualTo("UNKNOWN");
        return orderNo;
    }

    private ResultActions confirm(long member, String orderNo, String key, long amount)
            throws Exception {
        return mvc.perform(
                post("/api/v1/payments/orders/{orderNo}/confirm", orderNo)
                        .header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentKey\":\"%s\",\"amount\":%d}".formatted(key, amount)));
    }

    private ResultActions webhook(String orderNo, String state, String key) throws Exception {
        String body =
                "{\"eventType\":\"PAYMENT_STATUS_CHANGED\",\"data\":{\"orderId\":\"%s\",\"status\":\"%s\"}}"
                        .formatted(orderNo, state);
        String time = OffsetDateTime.now(ZoneOffset.ofHours(9)).toString();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature =
                Base64.getEncoder()
                        .encodeToString(
                                mac.doFinal((body + ":" + time).getBytes(StandardCharsets.UTF_8)));
        return mvc.perform(
                post(WEBHOOK)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("tosspayments-webhook-signature", "v1:" + signature)
                        .header("tosspayments-webhook-transmission-time", time)
                        .content(body));
    }

    private String bearer(long member) {
        return "Bearer "
                + jwt.createAccessToken(
                        new AuthenticatedMember(member, MemberRole.USER), "payment-test");
    }
}
