package io.lexlatch;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;
import static io.lexlatch.Contracts.*;

@Entity
@Table(name = "employee_cases")
public class CaseRecord {
    @Id private UUID id;
    @Version private Long version;
    @Column(nullable = false) private Instant createdAt;
    @Column(nullable = false, length = 1000) private String requestText;
    private Integer requestedDays;
    private Integer noticeDays;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private Outcome outcome;
    @Column(nullable = false, length = 1000) private String assessmentReason;
    private String policyId;
    private String policyVersion;
    private String policyTitle;
    @Column(length = 2000) private String policyText;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private PlannerMode plannerMode;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private ReviewState reviewState;
    @Column(length = 500) private String reviewReason;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "case_audit_events", joinColumns = @JoinColumn(name = "case_id"))
    @OrderColumn(name = "event_index")
    private List<AuditEntry> auditEvents = new ArrayList<>();

    protected CaseRecord() {}

    public CaseRecord(Submission submission, Assessment assessment) {
        id = UUID.randomUUID();
        createdAt = Instant.now();
        requestText = submission.request();
        requestedDays = submission.days();
        noticeDays = submission.noticeDays();
        outcome = assessment.outcome();
        assessmentReason = assessment.reason();
        plannerMode = assessment.mode();
        reviewState = ReviewState.PENDING;
        if (assessment.evidence() != null) {
            policyId = assessment.evidence().id();
            policyVersion = assessment.evidence().version();
            policyTitle = assessment.evidence().title();
            policyText = assessment.evidence().text();
        }
        assessment.trace().forEach(t -> auditEvents.add(new AuditEntry(t.time(), t.stage(), t.detail())));
    }

    public UUID getId() { return id; }

    public void review(ReviewInput input) {
        if (reviewState != ReviewState.PENDING) throw new CaseAlreadyReviewed();
        reviewState = input.action() == ReviewAction.CONFIRM ? ReviewState.CONFIRMED : ReviewState.OVERRIDDEN;
        reviewReason = input.reason().trim();
        auditEvents.add(new AuditEntry(Instant.now(), "REVIEW_RECORDED",
            reviewState + ": " + reviewReason));
    }

    public CaseView view() {
        Evidence evidence = policyId == null ? null : new Evidence(policyId, policyVersion, policyTitle, policyText);
        return new CaseView(id, createdAt, requestText, requestedDays, noticeDays, outcome,
            assessmentReason, evidence, plannerMode, reviewState, reviewReason,
            auditEvents.stream().map(AuditEntry::view).toList());
    }

    @Embeddable
    public static class AuditEntry {
        @Column(nullable = false) private Instant eventTime;
        @Column(nullable = false, length = 40) private String stage;
        @Column(nullable = false, length = 1200) private String detail;

        protected AuditEntry() {}
        AuditEntry(Instant time, String stage, String detail) {
            this.eventTime = time; this.stage = stage; this.detail = detail;
        }
        Trace view() { return new Trace(eventTime, stage, detail); }
    }
}
