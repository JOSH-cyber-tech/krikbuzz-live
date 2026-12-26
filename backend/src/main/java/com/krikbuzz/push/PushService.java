package com.krikbuzz.push;

import com.krikbuzz.common.AppProps;
import com.krikbuzz.match.BallBowled;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import jakarta.annotation.PreDestroy;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.interfaces.ECPrivateKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPrivateKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Opt-in wicket alerts by Web Push. The push carries no payload, so nothing needs encrypting: the service worker
 * fetches the wicket from the public balls API. Off unless VAPID keys are set.
 */
@Service
public class PushService {
    /** We POST to whatever a browser hands us, so only real push services are accepted. */
    private static final List<String> HOSTS = List.of("fcm.googleapis.com", "updates.push.services.mozilla.com",
            "web.push.apple.com", ".notify.windows.com");

    private final JdbcClient db;
    private final AppProps.Vapid vapid;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final ExecutorService sender = new ThreadPoolExecutor(1, 4, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(100), Thread.ofPlatform().name("push-", 0).daemon().factory(),
            new ThreadPoolExecutor.DiscardOldestPolicy());

    PushService(JdbcClient db, AppProps props) {
        this.db = db;
        this.vapid = props.vapid();
    }

    public boolean enabled() {
        return vapid.publicKey() != null && !vapid.publicKey().isBlank()
                && vapid.privateKey() != null && !vapid.privateKey().isBlank();
    }

    public String publicKey() {
        return vapid.publicKey();
    }

    public static boolean allowed(String endpoint) {
        try {
            URI uri = URI.create(endpoint);
            String host = uri.getHost();
            return "https".equals(uri.getScheme()) && host != null && uri.getUserInfo() == null && uri.getPort() == -1
                    && HOSTS.stream().anyMatch(h -> h.startsWith(".") ? host.endsWith(h) : host.equals(h));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    @EventListener
    void onBall(BallBowled event) {
        if (!enabled() || event.ball().wicketType() == null) return;
        sender.execute(() -> {
            try {
                for (String endpoint : db.sql("select endpoint from push_subscriptions where match_id = ?")
                        .param(event.matchId()).query(String.class).list()) {
                    send(endpoint);
                }
            } catch (Exception e) {
                LoggerFactory.getLogger(PushService.class).warn("Wicket alert failed: {}", e.toString());
            }
        });
    }

    private void send(String endpoint) throws Exception {
        var res = http.send(HttpRequest.newBuilder(URI.create(endpoint)).timeout(Duration.ofSeconds(5))
                .header("TTL", "60").header("Urgency", "high")
                .header("Authorization", authorization(endpoint))
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.discarding());
        if (res.statusCode() == 404 || res.statusCode() == 410) {
            db.sql("delete from push_subscriptions where endpoint = ?").param(endpoint).update();
        }
    }

    /** The VAPID header of RFC 8292. */
    String authorization(String endpoint) throws Exception {
        URI uri = URI.create(endpoint);
        var claims = new JWTClaimsSet.Builder()
                .audience(uri.getScheme() + "://" + uri.getHost())
                .subject(vapid.subject())
                .expirationTime(new Date(System.currentTimeMillis() + Duration.ofHours(1).toMillis()))
                .build();
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).type(JOSEObjectType.JWT).build(), claims);
        jwt.sign(new ECDSASigner(privateKey(), Curve.P_256));
        return "vapid t=" + jwt.serialize() + ", k=" + vapid.publicKey();
    }

    private ECPrivateKey privateKey() throws Exception {
        var params = AlgorithmParameters.getInstance("EC");
        params.init(new ECGenParameterSpec("secp256r1"));
        var spec = new ECPrivateKeySpec(new BigInteger(1, Base64.getUrlDecoder().decode(vapid.privateKey())),
                params.getParameterSpec(ECParameterSpec.class));
        return (ECPrivateKey) KeyFactory.getInstance("EC").generatePrivate(spec);
    }

    @PreDestroy
    void stop() {
        sender.shutdownNow();
    }
}
