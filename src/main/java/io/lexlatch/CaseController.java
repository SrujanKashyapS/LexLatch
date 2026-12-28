package io.lexlatch;

import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import static io.lexlatch.Contracts.*;

@RestController
@RequestMapping("/api")
public class CaseController {
    private static final Logger log = LoggerFactory.getLogger(CaseController.class);
    private final CaseStore store;
    private final Workflow workflow;
    private final PolicyCatalog catalog;

    public CaseController(CaseStore store, Workflow workflow, PolicyCatalog catalog) {
        this.store = store; this.workflow = workflow; this.catalog = catalog;
    }

    @PostMapping("/cases")
    public ResponseEntity<CaseView> submit(@Valid @RequestBody Submission submission) {
        // Perform external inference outside the database transaction.
        var result = store.create(submission, workflow.assess(submission));
        log.info("Case {} assessed: {} (mode {})", result.id(), result.outcome(), result.plannerMode());
        return ResponseEntity.created(URI.create("/api/cases/" + result.id())).body(result);
    }

    @GetMapping("/cases")
    public List<CaseView> list(@RequestParam(defaultValue = "20") int limit) {
        return store.list(limit);
    }

    @GetMapping("/cases/{id}")
    public CaseView get(@PathVariable UUID id) { return store.get(id); }

    @PostMapping("/cases/{id}/review")
    public CaseView review(@PathVariable UUID id, @Valid @RequestBody ReviewInput review) {
        var result = store.review(id, review);
        log.info("Case {} review recorded: {}", result.id(), result.reviewState());
        return result;
    }

    @GetMapping("/policies")
    public List<Evidence> policies() { return catalog.list(); }
}
