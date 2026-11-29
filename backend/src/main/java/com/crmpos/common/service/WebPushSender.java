package com.crmpos.common.service;

import com.crmpos.common.domain.PushSubscription;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Security;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.extern.slf4j.Slf4j;
import nl.martijndwars.webpush.Encoding;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import org.apache.http.HttpResponse;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import tools.jackson.databind.json.JsonMapper;

/**
 * 웹 푸시 전송 (CAL-08, ADR-035·041). VAPID로 서명하고 aes128gcm으로 암호화해 보낸다(아이폰도 받는 방식). 본문은
 * {@code {"message": ...}}이고 서비스 워커가 알림으로 띄운다. 구독이 만료(404·410)면 GONE. 알림을 쌓는 트랜잭션 안에서
 * 불리므로 한 건에 최대 {@value #TIMEOUT_SECONDS}초만 기다린다. 주소·키·본문은 로그에 남기지 않는다 (NFR-04b).
 */
@Slf4j
public class WebPushSender implements PushSender {

    static final int TIMEOUT_SECONDS = 10;

    private final PushService pushService;
    private final JsonMapper mapper = JsonMapper.builder().build();

    /** 키가 잘못됐으면 앱이 켜질 때 실패한다 (푸시가 조용히 꺼지지 않게). */
    public WebPushSender(String publicKey, String privateKey, String subject) {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
        try {
            this.pushService = new PushService(publicKey, privateKey, subject);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("VAPID 키(VAPID_PUBLIC_KEY·VAPID_PRIVATE_KEY)가 올바르지 않다");
        }
    }

    @Override
    public Result send(PushSubscription subscription, String message) {
        try {
            byte[] payload = mapper.writeValueAsString(java.util.Map.of("message", message))
                    .getBytes(StandardCharsets.UTF_8);
            Notification notification = new Notification(subscription.getEndpoint(), subscription.getP256dh(),
                    subscription.getAuth(), payload);
            Future<HttpResponse> future = pushService.sendAsync(notification, Encoding.AES128GCM);
            int status = future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS).getStatusLine().getStatusCode();
            if (status >= 200 && status < 300) {
                return Result.SENT;
            }
            if (status == 404 || status == 410) {
                return Result.GONE;
            }
            log.warn("push rejected status={}", status);
            return Result.FAILED;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.FAILED;
        } catch (GeneralSecurityException | java.io.IOException | org.jose4j.lang.JoseException | ExecutionException
                | TimeoutException | RuntimeException e) {
            log.warn("push failed type={}", e.getClass().getSimpleName());
            return Result.FAILED;
        }
    }
}
