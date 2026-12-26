package com.krikbuzz;

import com.krikbuzz.chat.Blocklist;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ChatTest extends IntegrationTest {
    private Reply say(String match, String text, String token) {
        return call("POST", "/api/matches/" + match + "/chat", Map.of("text", text), token);
    }

    @Test
    void theSixthMessageInTenSecondsIsRefused() {
        String m = newMatch(), fan = newFan();
        for (int i = 0; i < 5; i++) assertThat(say(m, "what a shot " + i, fan).status()).isEqualTo(200);
        var sixth = say(m, "one more", fan);
        assertThat(sixth.status()).isEqualTo(429);
        assertThat(sixth.body().has("error")).isTrue();
        assertThat(say(m, "me too", newFan()).status()).isEqualTo(200);
        assertThat(say(newMatch(), "other match", fan).status()).isEqualTo(200);
    }

    @Test
    void abuseIsRefusedAndNeverStored() {
        String m = newMatch(), fan = newFan();
        assertThat(say(m, "you chutiya", fan).status()).isEqualTo(422);
        assertThat(say(m, "F.U.C.K off", fan).status()).isEqualTo(422);
        assertThat(call("GET", "/api/matches/" + m + "/chat", null, null).body().get("messages").size()).isZero();
    }

    @Test
    void lengthAndSignInComeFirst() {
        String fan = newFan();
        assertThat(say("demo", "   ", fan).status()).isEqualTo(400);
        assertThat(say("demo", "x".repeat(301), fan).status()).isEqualTo(400);
        assertThat(say("demo", "hi", null).status()).isEqualTo(401);
        assertThat(say("nope", "hi", fan).status()).isEqualTo(404);
    }

    @ParameterizedTest
    @ValueSource(strings = {"fuck", "FUUUUCK", "sh1t", "b!tch", "f u c k", "bhenchod", "bsdk", "teri maa ki", "गांडू",
            "what a chutiya call", "bastards", "kill yourself"})
    void blocksAbuse(String text) {
        assertThat(new Blocklist().isAbusive(text)).as(text).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"what a shot!", "455 runs in the series", "as good as it gets", "class assassin pass",
            "Scunthorpe fans", "need 6 off 1", "bowled him, brilliant", "kya shot tha yaar", "lunch break"})
    void leavesNormalChatAlone(String text) {
        assertThat(new Blocklist().isAbusive(text)).as(text).isFalse();
    }
}
