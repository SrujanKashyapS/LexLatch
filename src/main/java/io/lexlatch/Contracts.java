package io.lexlatch;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class Contracts {
    private Contracts() {}

    public enum Outcome { ELIGIBLE_FOR_REVIEW, EXCEPTION_REVIEW, NEEDS_INFORMATION, MANUAL_REVIEW }
    public enum ReviewState { PENDING, CONFIRMED, OVERRIDDEN }
    public enum ReviewAction { CONFIRM, OVERRIDE }
    public enum PlannerMode { LOCAL, GROQ, NOT_RUN }

    public record Submission(
        @NotBlank @Size(max = 1000) String request,
        @Min(1) @Max(365) Integer days,
        @Min(0) @Max(365) Integer noticeDays
    ) {}

    public record ReviewInput(
        @NotNull ReviewAction action,
        @NotBlank @Size(max = 500) String reason
    ) {}

    public record Trace(Instant time, String stage, String detail) {}

    public record Evidence(String id, String version, String title, String text) {}

    public record Assessment(Outcome outcome, String reason, Evidence evidence,
                             PlannerMode mode, List<Trace> trace) {}

    public record CaseView(UUID id, Instant createdAt, String request, Integer days,
                           Integer noticeDays, Outcome outcome, String reason,
                           Evidence evidence, PlannerMode plannerMode,
                           ReviewState reviewState, String reviewReason,
                           List<Trace> trace) {}
}
