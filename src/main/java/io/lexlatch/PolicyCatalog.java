package io.lexlatch;

import org.springframework.stereotype.Component;
import java.util.*;
import java.util.regex.Pattern;
import static io.lexlatch.Contracts.*;

@Component
public class PolicyCatalog {
    // Synthetic demonstration policies, never real employment or legal guidance.
    public record Policy(Evidence evidence, List<String> keywords, int maxDays, int minNotice) {
        public boolean matches(String query) {
            return keywords.stream().anyMatch(k -> containsPhrase(query, k));
        }
    }

    private final List<Policy> policies = List.of(
        new Policy(new Evidence("RW-01", "2026.1", "Remote work",
            "Up to 2 requested remote-work days with at least 1 day of advance notice are eligible for routine manager review. Other requests need exception review."),
            List.of("remote work", "work from home", "wfh", "working remotely", "work remotely"), 2, 1),
        new Policy(new Evidence("AL-02", "2026.1", "Annual leave",
            "Up to 5 annual-leave days with at least 3 days of advance notice are eligible for routine manager review. Other requests need exception review."),
            List.of("annual leave", "vacation", "paid time off", "pto"), 5, 3),
        new Policy(new Evidence("TR-03", "2026.1", "Training leave",
            "Up to 3 training-leave days with at least 7 days of advance notice are eligible for routine manager review. Other requests need exception review."),
            List.of("training leave", "conference leave", "workshop leave", "study leave"), 3, 7)
    );

    public List<Policy> retrieve(String query) {
        return policies.stream().filter(p -> p.matches(query)).toList();
    }

    public List<Evidence> list() {
        return policies.stream().map(Policy::evidence).toList();
    }

    static boolean containsPhrase(String query, String phrase) {
        return Pattern.compile("(?<![a-z0-9])" + Pattern.quote(phrase) + "(?![a-z0-9])")
            .matcher(query.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ")).find();
    }
}
