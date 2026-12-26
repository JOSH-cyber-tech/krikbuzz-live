package com.krikbuzz;

import com.krikbuzz.llm.LlmClient;
import com.krikbuzz.match.MatchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.when;

/** A stand-in model, to check what we do with its replies. */
class LlmTest extends IntegrationTest {
    @MockitoBean
    LlmClient llm;
    @Autowired
    MatchService matches;

    @BeforeEach
    void enable() {
        when(llm.enabled()).thenReturn(true);
        when(llm.complete(anyString(), anyString(), any(), any())).thenReturn(Optional.empty());
    }

    @Test
    void theModelOnlyPicksTheIntentAndItsNumbersAreIgnored() {
        String m = newMatch();
        for (int i = 0; i < 12; i++) matches.bowl(m);
        when(llm.complete(contains("Classify"), anyString(), any(), any()))
                .thenReturn(Optional.of("{\"intent\":\"current_score\",\"player\":null,\"answer\":\"999/0\"}"));
        String answer = call("POST", "/api/matches/" + m + "/ask", Map.of("question", "how goes it"), newFan())
                .body().get("answer").asString();
        assertThat(answer).contains("after").doesNotContain("999");
    }

    @Test
    void moderationFlagsAreHonouredAndFailuresFallBackToTheBlocklist() {
        String fan = newFan();
        assertThat(call("POST", "/api/matches/demo/chat", Map.of("text", "fine words"), fan).status()).isEqualTo(200);
        when(llm.complete(contains("moderate"), anyString(), any(), any()))
                .thenReturn(Optional.of("{\"abusive\":true}"));
        assertThat(call("POST", "/api/matches/demo/chat", Map.of("text", "subtle insult"), fan).status()).isEqualTo(422);
    }
}
