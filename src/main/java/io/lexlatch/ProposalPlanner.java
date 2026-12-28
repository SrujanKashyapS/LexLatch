package io.lexlatch;

import static io.lexlatch.Contracts.*;

public interface ProposalPlanner {
    record Proposal(String policyId, Outcome outcome, PlannerMode mode) {}

    Proposal propose(Submission submission, PolicyCatalog.Policy policy,
                     DecisionRules.RuleResult rule);
    PlannerMode mode();
}
