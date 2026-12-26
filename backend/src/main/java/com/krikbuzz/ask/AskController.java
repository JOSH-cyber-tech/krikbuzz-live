package com.krikbuzz.ask;

import com.krikbuzz.common.ApiException;
import com.krikbuzz.match.MatchService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class AskController {
    record Ask(String question) {}

    private final AnswerService answers;
    private final MatchService matches;

    AskController(AnswerService answers, MatchService matches) {
        this.answers = answers;
        this.matches = matches;
    }

    @PostMapping("/api/matches/{id}/ask")
    Map<String, String> ask(@PathVariable String id, @RequestBody Ask body) {
        matches.require(id);
        String q = body.question() == null ? "" : body.question().strip();
        if (q.isEmpty() || q.length() > 300 || q.indexOf('\0') >= 0) {
            throw ApiException.badRequest("Questions are 1 to 300 characters");
        }
        return Map.of("answer", answers.answer(id, q));
    }
}
