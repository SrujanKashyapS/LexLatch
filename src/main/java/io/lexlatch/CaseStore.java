package io.lexlatch;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.List;
import java.util.UUID;
import static io.lexlatch.Contracts.*;

@Service
public class CaseStore {
    private final CaseRepository repository;

    public CaseStore(CaseRepository repository) { this.repository = repository; }

    @Transactional
    public CaseView create(Submission submission, Assessment assessment) {
        return repository.saveAndFlush(new CaseRecord(submission, assessment)).view();
    }

    @Transactional(readOnly = true)
    public CaseView get(UUID id) { return find(id).view(); }

    @Transactional(readOnly = true)
    public List<CaseView> list(int limit) {
        return repository.findAll(PageRequest.of(0, Math.max(1, Math.min(limit, 50)),
            Sort.by(Sort.Direction.DESC, "createdAt"))).map(CaseRecord::view).getContent();
    }

    @Transactional
    public CaseView review(UUID id, ReviewInput input) {
        CaseRecord record = find(id);
        record.review(input);
        // @Version rejects concurrent conflicting updates at flush/commit.
        return repository.saveAndFlush(record).view();
    }

    private CaseRecord find(UUID id) {
        return repository.findById(id).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Case not found"));
    }
}
