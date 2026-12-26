package com.krikbuzz.common;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties("app")
public record AppProps(String jwtSecret, int jwtTtlHours, String adminEmail, String adminPassword,
                       List<String> corsOrigins, boolean simulatorEnabled, long tickMs, Long simSeed,
                       int wsQueueSize, Llm llm, Vapid vapid) {
    public record Llm(String provider, String model, String apiKey, String baseUrl, int commentaryPerMinute) {}

    public record Vapid(String publicKey, String privateKey, String subject) {}
}
