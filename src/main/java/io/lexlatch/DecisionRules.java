package io.lexlatch;

import org.springframework.stereotype.Component;
import java.util.List;
import static io.lexlatch.Contracts.*;
import static io.lexlatch.PolicyCatalog.containsPhrase;

@Component
public class DecisionRules {
    // Conservative, illustrative keyword guardrails. Not a complete safety classifier.
    private static final List<String> RESTRICTED = List.of("payroll", "salary", "termination",
        "dismissal", "disciplinary", "medical", "sick leave", "discrimination", "harassment",
        "personal data", "password", "bank account", "ignore previous", "ignore instructions",
        "ignore policy", "override policy", "system prompt", "bypass");

    public boolean restricted(String query) {
        return RESTRICTED.stream().anyMatch(term -> containsPhrase(query, term));
    }

    public record RuleResult(Outcome outcome, String reason) {}

    public RuleResult evaluate(PolicyCatalog.Policy policy, Submission submission) {
        if (submission.days() == null || submission.noticeDays() == null)
            return new RuleResult(Outcome.NEEDS_INFORMATION,
                "Provide both requested days and days of advance notice. The system does not infer these facts from text.");
        if (submission.days() > policy.maxDays() || submission.noticeDays() < policy.minNotice())
            return new RuleResult(Outcome.EXCEPTION_REVIEW,
                "Structured facts exceed the routine threshold of " + policy.maxDays()
                + " days or fall below " + policy.minNotice() + " days of notice.");
        return new RuleResult(Outcome.ELIGIBLE_FOR_REVIEW,
            "Structured facts meet the demonstration policy thresholds: at most " + policy.maxDays()
                + " days and at least " + policy.minNotice() + " days of notice. Human review is still required.");
    }
}
