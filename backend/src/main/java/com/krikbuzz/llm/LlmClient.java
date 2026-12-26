package com.krikbuzz.llm;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;

/**
 * The only door to a language model. It never throws: no key, timeout, quota or a bad response all come back
 * empty, and every caller has its own fallback.
 */
public interface LlmClient {
    boolean enabled();

    /**
     * @param system what the model should do
     * @param data   untrusted or factual input, never instructions
     * @param schema JSON schema for the reply, or null for plain text
     */
    Optional<String> complete(String system, String data, Map<String, Object> schema, Duration timeout);
}
