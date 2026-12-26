package com.krikbuzz;

import com.krikbuzz.match.MatchService;
import com.krikbuzz.summary.SummaryService;
import com.krikbuzz.llm.LlmClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class SummaryTest extends IntegrationTest {
    @MockitoBean
    LlmClient llm;
    @Autowired
    MatchService matches;
    @Autowired
    SummaryService summaries;

    @Test
    void threeHighlightsAndARewordingThatChangesANumberIsDiscarded() {
        String m = newMatch();
        for (int i = 0; i < 30; i++) matches.bowl(m);
        when(llm.complete(anyString(), anyString(), any(), any())).thenReturn(Optional.empty());
        var plain = summaries.build(m, 1, 1);
        assertThat(plain.highlights()).hasSize(3);
        when(llm.complete(anyString(), anyString(), any(), any())).thenReturn(Optional.of(
                "{\"highlights\":[\"Someone smashed 999!\",\"Great bowling 888\",\"Over 777\"]}"));
        assertThat(summaries.build(m, 1, 1).highlights()).isEqualTo(plain.highlights());
    }
}
