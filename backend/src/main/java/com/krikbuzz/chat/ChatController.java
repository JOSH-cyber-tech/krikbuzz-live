package com.krikbuzz.chat;

import com.krikbuzz.common.ApiException;
import com.krikbuzz.match.MatchService;
import com.krikbuzz.stream.EventBus;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/matches/{id}/chat")
public class ChatController {
    record Post(String text) {}

    public record Message(String type, long id, String userId, String name, String text, long createdAt) {}

    private final MatchService matches;
    private final RateLimiter limiter;
    private final Blocklist blocklist;
    private final Moderator moderator;
    private final JdbcClient db;
    private final EventBus bus;

    ChatController(MatchService matches, RateLimiter limiter, Blocklist blocklist, Moderator moderator, JdbcClient db,
                   EventBus bus) {
        this.matches = matches;
        this.limiter = limiter;
        this.blocklist = blocklist;
        this.moderator = moderator;
        this.db = db;
        this.bus = bus;
    }

    // Checks run in a fixed order: sign-in (by Spring Security), length, rate, blocklist, model.
    @PostMapping
    Map<String, Message> send(@PathVariable String id, @RequestBody Post body, @AuthenticationPrincipal Jwt user) {
        matches.require(id);
        String text = body.text() == null ? "" : body.text().strip();
        int length = text.codePointCount(0, text.length());
        if (length < 1 || length > 300 || text.indexOf('\0') >= 0) {
            throw ApiException.badRequest("Messages are 1 to 300 characters");
        }
        if (!limiter.allow("chat:" + id + ":" + user.getSubject(), 5, 10_000)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many messages. Wait a few seconds.");
        }
        if (blocklist.isAbusive(text) || moderator.flags(text)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "That message looks abusive and was not sent");
        }
        String name = user.getClaimAsString("name");
        var message = db.sql("insert into chat_messages (match_id, user_id, text) values (?,?,?) returning id, created_at")
                .params(id, user.getSubject(), text)
                .query((rs, i) -> new Message("chat", rs.getLong("id"), user.getSubject(), name, text,
                        rs.getTimestamp("created_at").getTime()))
                .single();
        bus.event(id, message);
        return Map.of("message", message);
    }

    @GetMapping
    Map<String, List<Message>> recent(@PathVariable String id) {
        matches.require(id);
        return Map.of("messages", db.sql("""
                        select * from (
                          select c.id, c.user_id, u.name, c.text, c.created_at from chat_messages c
                          join users u on u.id = c.user_id where c.match_id = ? order by c.id desc limit 50
                        ) t order by id""")
                .param(id)
                .query((rs, i) -> new Message("chat", rs.getLong("id"), rs.getString("user_id"), rs.getString("name"),
                        rs.getString("text"), rs.getTimestamp("created_at").getTime()))
                .list());
    }
}
