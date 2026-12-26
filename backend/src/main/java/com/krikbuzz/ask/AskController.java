package com.krikbuzz.ask;

import com.krikbuzz.chat.RateLimiter;
import com.krikbuzz.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import com.krikbuzz.match.MatchService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class AskController {
    record Ask(String question) {}

    private final RateLimiter limiter;
    private final AnswerService answers;
    private final MatchService matches;

    AskController(AnswerService answers, MatchService matches, RateLimiter limiter) {
        this.limiter = limiter;
        this.answers = answers;
        this.matches = matches;
    }

    @PostMapping("/api/matches/{id}/ask")
    Map<String, String> ask(@PathVariable String id, @RequestBody Ask body,
                            @AuthenticationPrincipal Jwt user) {
        matches.require(id);
        String q = body.question() == null ? "" : body.question().strip();
        if (q.isEmpty() || q.length() > 300 || q.indexOf('\0') >= 0) {
            throw ApiException.badRequest("Questions are 1 to 300 characters");
        }
        // Protects the shared model quota.
        if (!limiter.allow("ask:" + user.getSubject(), 20, 60_000)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many questions. Wait a moment.");
        }
        return Map.of("answer", answers.answer(id, q));
    }
}
