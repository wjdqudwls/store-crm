package com.crmpos.common.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.crmpos.common.domain.PushSubscription;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** 웹 푸시 전송 (ADR-041): 진짜 암호화·서명을 하고, 가짜 푸시 서버의 응답 코드로 결과를 정한다. 키는 테스트마다 새로 만든다. */
class WebPushSenderTest {

    private final AtomicInteger status = new AtomicInteger(201);
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private final AtomicReference<String> encoding = new AtomicReference<>();
    private final AtomicInteger bodyLength = new AtomicInteger();
    private HttpServer server;
    private WebPushSender sender;
    private PushSubscription subscription;

    private static String b64(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static KeyPair keyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"), new SecureRandom());
        return generator.generateKeyPair();
    }

    /** 압축하지 않은 점(04 || x || y): 브라우저가 알려 주는 p256dh와 VAPID 공개키의 모양. */
    private static String publicPoint(KeyPair pair) {
        ECPublicKey key = (ECPublicKey) pair.getPublic();
        byte[] point = new byte[65];
        point[0] = 4;
        System.arraycopy(fixed(key.getW().getAffineX()), 0, point, 1, 32);
        System.arraycopy(fixed(key.getW().getAffineY()), 0, point, 33, 32);
        return b64(point);
    }

    private static byte[] fixed(BigInteger value) {
        byte[] raw = value.toByteArray();
        byte[] out = new byte[32];
        int copy = Math.min(raw.length, 32);
        System.arraycopy(raw, raw.length - copy, out, 32 - copy, copy);
        return out;
    }

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            encoding.set(exchange.getRequestHeaders().getFirst("Content-Encoding"));
            bodyLength.set(exchange.getRequestBody().readAllBytes().length);
            exchange.sendResponseHeaders(status.get(), -1);
            exchange.close();
        });
        server.start();
        KeyPair vapid = keyPair();
        sender = new WebPushSender(publicPoint(vapid), b64(fixed(((ECPrivateKey) vapid.getPrivate()).getS())),
                "mailto:test@example.com");
        subscription = mock(PushSubscription.class);
        byte[] auth = new byte[16];
        new SecureRandom().nextBytes(auth);
        Mockito.when(subscription.getEndpoint()).thenReturn("http://127.0.0.1:" + server.getAddress().getPort() + "/s");
        Mockito.when(subscription.getP256dh()).thenReturn(publicPoint(keyPair()));
        Mockito.when(subscription.getAuth()).thenReturn(b64(auth));
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    @DisplayName("201이면 SENT이고 VAPID 서명 헤더와 aes128gcm 암호문(평문이 아닌 본문)이 간다")
    void should_sendEncrypted_when_accepted() {
        assertThat(sender.send(subscription, "내일 방문 예정이에요.")).isEqualTo(PushSender.Result.SENT);

        assertThat(authorization.get()).startsWith("vapid ");
        assertThat(encoding.get()).isEqualTo("aes128gcm");
        assertThat(bodyLength.get()).isGreaterThan(80);
    }

    @Test
    @DisplayName("410·404는 GONE(구독 삭제 대상), 그 밖의 오류는 FAILED")
    void should_mapStatus() {
        status.set(410);
        assertThat(sender.send(subscription, "x")).isEqualTo(PushSender.Result.GONE);
        status.set(404);
        assertThat(sender.send(subscription, "x")).isEqualTo(PushSender.Result.GONE);
        status.set(500);
        assertThat(sender.send(subscription, "x")).isEqualTo(PushSender.Result.FAILED);
    }

    @Test
    @DisplayName("닿지 않는 주소·깨진 키는 FAILED이고 예외를 던지지 않는다")
    void should_returnFailed_when_unreachableOrBadKey() {
        server.stop(0);
        assertThat(sender.send(subscription, "x")).isEqualTo(PushSender.Result.FAILED);
        Mockito.when(subscription.getP256dh()).thenReturn("not-a-key");
        assertThat(sender.send(subscription, "x")).isEqualTo(PushSender.Result.FAILED);
    }

    @Test
    @DisplayName("VAPID 키가 틀리면 만들 때 실패한다. 키가 없으면 PushConfig는 보내지 않는 구현을 고른다")
    void should_failFast_onBadVapidKey_andNoPushWithoutKeys() {
        assertThatThrownBy(() -> new WebPushSender("bad", "bad", "mailto:a@example.com"))
                .isInstanceOf(RuntimeException.class);
        assertThat(new PushConfig().pushSender("", "", "mailto:a@example.com")).isInstanceOf(NoPushSender.class);
    }
}
