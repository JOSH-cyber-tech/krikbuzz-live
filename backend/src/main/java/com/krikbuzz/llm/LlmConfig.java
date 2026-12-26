package com.krikbuzz.llm;

import com.krikbuzz.common.AppProps;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Configuration
public class LlmConfig {
    @Bean
    LlmClient llmClient(AppProps props, JsonMapper json) {
        var llm = props.llm();
        String provider = llm.provider() == null ? "none" : llm.provider().toLowerCase(Locale.ROOT);
        boolean keyed = llm.apiKey() != null && !llm.apiKey().isBlank();
        if (keyed && provider.equals("gemini")) {
            return new HttpLlmClient.Gemini(json, orElse(llm.baseUrl(), "https://generativelanguage.googleapis.com"),
                    orElse(llm.model(), "gemini-3.5-flash-lite"), llm.apiKey());
        }
        if (keyed && provider.equals("groq")) {
            return new HttpLlmClient.Groq(json, orElse(llm.baseUrl(), "https://api.groq.com"),
                    orElse(llm.model(), "openai/gpt-oss-20b"), llm.apiKey());
        }
        LoggerFactory.getLogger(LlmConfig.class).info("No LLM configured: templates, keyword matching and the blocklist only");
        return new LlmClient() {
            @Override
            public boolean enabled() {
                return false;
            }

            @Override
            public Optional<String> complete(String system, String data, Map<String, Object> schema, Duration timeout) {
                return Optional.empty();
            }
        };
    }

    private static String orElse(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
