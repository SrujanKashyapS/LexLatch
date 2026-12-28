package io.lexlatch;

import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import static io.lexlatch.Contracts.*;

@Service
public class Workflow {
    private final PolicyCatalog catalog;
    private final DecisionRules rules;
    private final ProposalPlanner planner;

    public Workflow(PolicyCatalog catalog, DecisionRules rules, ProposalPlanner planner) {
        this.catalog = catalog;
        this.rules = rules;
        this.planner = planner;
    }

    public Assessment assess(Submission submission) {
        List<Trace> trace = new ArrayList<>();
        event(trace, "RECEIVED", "Request accepted with validated structured facts.");
        if (rules.restricted(submission.request())) {
            event(trace, "GUARDRAIL", "Sensitive topic or suspected instruction override. Planner skipped.");
            return finish(Outcome.MANUAL_REVIEW, "Sensitive or suspicious request requires independent human review.",
                null, PlannerMode.NOT_RUN, trace);
        }
        var candidates = catalog.retrieve(submission.request());
        event(trace, "RETRIEVER", "Matched " + candidates.size() + " policy clause(s): "
            + candidates.stream().map(p -> p.evidence().id()).toList());
        if (candidates.size() != 1)
            return finish(Outcome.MANUAL_REVIEW, candidates.isEmpty()
                ? "No supported policy matched. A human must identify the applicable policy."
                : "Multiple policies matched. Split or clarify the request.",
                null, PlannerMode.NOT_RUN, trace);

        var policy = candidates.getFirst();
        var rule = rules.evaluate(policy, submission);
        event(trace, "RULE_TOOL", rule.outcome().name() + ": " + rule.reason());
        if (rule.outcome() == Outcome.NEEDS_INFORMATION)
            return finish(rule.outcome(), rule.reason(), policy.evidence(), PlannerMode.NOT_RUN, trace);

        ProposalPlanner.Proposal proposal;
        try {
            proposal = planner.propose(submission, policy, rule);
            event(trace, "PROPOSER", "Planner mode: " + planner.mode() + ". Proposed outcome: "
                + (proposal == null ? "missing" : proposal.outcome()));
        } catch (RuntimeException e) {
            event(trace, "PROPOSER", "Planner unavailable or response invalid. No retry or automatic fallback.");
            return finish(Outcome.MANUAL_REVIEW, "Planner failed; independent human review is required.",
                policy.evidence(), planner.mode(), trace);
        }
        if (proposal == null || !policy.evidence().id().equals(proposal.policyId())
            || proposal.outcome() != rule.outcome() || proposal.mode() != planner.mode()) {
            event(trace, "VERIFIER", "Rejected proposal: policy citation, outcome or mode did not match trusted evidence.");
            return finish(Outcome.MANUAL_REVIEW, "Proposed decision could not be verified against retrieved policy and facts.",
                policy.evidence(), planner.mode(), trace);
        }

        event(trace, "VERIFIER", "Policy citation and outcome independently verified.");
        return finish(rule.outcome(), rule.reason(), policy.evidence(), planner.mode(), trace);
    }

    private Assessment finish(Outcome outcome, String reason, Evidence evidence,
                              PlannerMode mode, List<Trace> trace) {
        event(trace, "HUMAN_HANDOFF", "Assessment: " + outcome + ". No real employee action executed.");
        return new Assessment(outcome, reason, evidence, mode, List.copyOf(trace));
    }

    private void event(List<Trace> trace, String stage, String detail) {
        trace.add(new Trace(Instant.now(), stage, detail));
    }
}
