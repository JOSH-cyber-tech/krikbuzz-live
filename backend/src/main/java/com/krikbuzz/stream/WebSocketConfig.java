package com.krikbuzz.stream;

import com.krikbuzz.match.MatchService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PongMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.adapter.NativeWebSocketSession;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Executors;

/** GET /ws?matchId=<id>&since=<seq>. Watching is public, so any origin may connect. */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {
    private final Hub hub;
    private final MatchService matches;

    WebSocketConfig(Hub hub, MatchService matches) {
        this.hub = hub;
        this.matches = matches;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(new Handler(), "/ws").addInterceptors(new Params()).setAllowedOriginPatterns("*");
    }

    /** One thread delivers Redis messages, so they reach sockets in the order they were published. */
    @Bean
    RedisMessageListenerContainer eventListener(RedisConnectionFactory redis) {
        var container = new RedisMessageListenerContainer();
        container.setConnectionFactory(redis);
        container.setTaskExecutor(Executors.newSingleThreadExecutor(Thread.ofPlatform().name("fan-out").factory()));
        container.addMessageListener((message, pattern) -> {
            String channel = new String(message.getChannel(), StandardCharsets.UTF_8);
            hub.dispatch(channel.substring(EventBus.PREFIX.length()), new String(message.getBody(), StandardCharsets.UTF_8));
        }, new PatternTopic(EventBus.PREFIX + "*"));
        return container;
    }

    private class Params implements HandshakeInterceptor {
        @Override
        public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                                       Map<String, Object> attributes) {
            var query = UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams();
            String matchId = query.getFirst("matchId"), since = query.getFirst("since");
            try {
                if (matchId == null) throw new IllegalArgumentException();
                if (since != null) {
                    long n = Long.parseLong(since);
                    if (n < 0) throw new IllegalArgumentException();
                    attributes.put("since", n);
                }
            } catch (IllegalArgumentException e) {
                response.setStatusCode(HttpStatus.BAD_REQUEST);
                return false;
            }
            try {
                matches.require(matchId);
            } catch (RuntimeException e) {
                response.setStatusCode(HttpStatus.NOT_FOUND);
                return false;
            }
            attributes.put("matchId", matchId);
            return true;
        }

        @Override
        public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                                   Exception exception) {
        }
    }

    private class Handler extends TextWebSocketHandler {
        @Override
        public void afterConnectionEstablished(WebSocketSession session) {
            if (session instanceof NativeWebSocketSession n) {
                var raw = n.getNativeSession(jakarta.websocket.Session.class);
                // A send stuck on a dead phone gives up after ten seconds.
                if (raw != null) raw.getUserProperties().put("org.apache.tomcat.websocket.BLOCKING_SEND_TIMEOUT", 10_000L);
            }
            hub.connect(session, (String) session.getAttributes().get("matchId"), (Long) session.getAttributes().get("since"));
        }

        @Override
        protected void handleTextMessage(WebSocketSession session, TextMessage message) {
            hub.heard(session);
        }

        @Override
        protected void handlePongMessage(WebSocketSession session, PongMessage message) {
            hub.heard(session);
        }

        @Override
        public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
            hub.disconnect(session);
        }
    }
}
