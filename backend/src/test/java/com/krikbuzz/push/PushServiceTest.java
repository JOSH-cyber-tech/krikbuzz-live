package com.krikbuzz.push;

import com.krikbuzz.common.AppProps;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PushServiceTest {
    @Test
    void onlyRealPushServicesAreAccepted() {
        assertThat(PushService.allowed("https://fcm.googleapis.com/fcm/send/abc")).isTrue();
        assertThat(PushService.allowed("https://db5p.notify.windows.com/w/?token=1")).isTrue();
        for (String bad : new String[]{"http://fcm.googleapis.com/x", "https://localhost/x", "https://10.0.0.1/x",
                "https://fcm.googleapis.com.evil.test/x", "https://fcm.googleapis.com:8443/x", "nonsense"}) {
            assertThat(PushService.allowed(bad)).as(bad).isFalse();
        }
    }

    @Test
    void signsAVapidTokenForThePushService() throws Exception {
        var key = new ECKeyGenerator(Curve.P_256).generate();
        var props = new AppProps(null, 1, null, null, List.of(), false, 2500, null, 8, null,
                new AppProps.Vapid("public", Base64.getUrlEncoder().withoutPadding()
                        .encodeToString(key.getD().decode()), "mailto:a@b.test"));
        String header = new PushService(null, props).authorization("https://fcm.googleapis.com/fcm/send/abc");
        var jwt = SignedJWT.parse(header.substring("vapid t=".length(), header.indexOf(',')));
        assertThat(jwt.verify(new ECDSAVerifier(key.toPublicJWK()))).isTrue();
        assertThat(jwt.getJWTClaimsSet().getAudience()).containsExactly("https://fcm.googleapis.com");
    }
}
