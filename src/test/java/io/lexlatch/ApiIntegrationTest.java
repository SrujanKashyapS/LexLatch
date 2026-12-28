package io.lexlatch;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    @Test void persistsAssessmentAndSingleHumanReview() throws Exception {
        String payload = """
            {"request":"Can I take annual leave?","days":4,"noticeDays":7}
            """;
        String body = mvc.perform(post("/api/cases").contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.outcome").value("ELIGIBLE_FOR_REVIEW"))
            .andExpect(jsonPath("$.plannerMode").value("LOCAL"))
            .andExpect(jsonPath("$.reviewState").value("PENDING"))
            .andExpect(jsonPath("$.evidence.id").value("AL-02"))
            .andReturn().getResponse().getContentAsString();
        String id = json.readTree(body).get("id").asText();
        mvc.perform(get("/api/cases/" + id))
            .andExpect(status().isOk()).andExpect(jsonPath("$.evidence.version").value("2026.1"));
        String review = """
            {"action":"CONFIRM","reason":"Synthetic demo: verified structured facts."}
            """;
        mvc.perform(post("/api/cases/" + id + "/review").contentType(MediaType.APPLICATION_JSON).content(review))
            .andExpect(status().isOk()).andExpect(jsonPath("$.reviewState").value("CONFIRMED"));
        mvc.perform(get("/api/cases/" + id))
            .andExpect(status().isOk()).andExpect(jsonPath("$.trace[6].stage").value("REVIEW_RECORDED"))
            .andExpect(jsonPath("$.outcome").value("ELIGIBLE_FOR_REVIEW"));
        mvc.perform(post("/api/cases/" + id + "/review").contentType(MediaType.APPLICATION_JSON).content(review))
            .andExpect(status().isConflict());
    }

    @Test void concurrentReviewHasExactlyOneWinner() throws Exception {
        String body = mvc.perform(post("/api/cases").contentType(MediaType.APPLICATION_JSON)
            .content("{\"request\":\"WFH\",\"days\":1,\"noticeDays\":3}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = json.readTree(body).get("id").asText();
        var barrier = new java.util.concurrent.CountDownLatch(1);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Integer> confirm = () -> {
                barrier.await();
                return mvc.perform(post("/api/cases/" + id + "/review")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"action\":\"CONFIRM\",\"reason\":\"Confirmed test case\"}"))
                    .andReturn().getResponse().getStatus();
            };
            java.util.concurrent.Callable<Integer> override = () -> {
                barrier.await();
                return mvc.perform(post("/api/cases/" + id + "/review")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"action\":\"OVERRIDE\",\"reason\":\"Overridden test case\"}"))
                    .andReturn().getResponse().getStatus();
            };
            var first = pool.submit(confirm);
            var second = pool.submit(override);
            barrier.countDown();
            var statuses = java.util.stream.Stream.of(first.get(10, java.util.concurrent.TimeUnit.SECONDS),
                second.get(10, java.util.concurrent.TimeUnit.SECONDS)).sorted().toList();
            org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(200, 409), statuses);
        }
        mvc.perform(get("/api/cases/" + id))
            .andExpect(status().isOk()).andExpect(jsonPath("$.trace.length()").value(7));
    }

    @Test void rejectsInvalidFacts() throws Exception {
        mvc.perform(post("/api/cases").contentType(MediaType.APPLICATION_JSON)
            .content("{\"request\":\"wfh\",\"days\":0,\"noticeDays\":-1}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.days").exists());
    }

    @Test void rejectsUnknownFields() throws Exception {
        mvc.perform(post("/api/cases").contentType(MediaType.APPLICATION_JSON)
            .content("{\"request\":\"wfh\",\"days\":1,\"noticeDays\":1,\"admin\":true}"))
            .andExpect(status().isBadRequest());
    }

    @Test void missingCaseReturnsNotFound() throws Exception {
        mvc.perform(get("/api/cases/00000000-0000-0000-0000-000000000000")).andExpect(status().isNotFound());
    }

    @Test void policyListHealthAndRecentCasesAreAvailable() throws Exception {
        mvc.perform(get("/api/policies")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3));
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/api/cases?limit=3")).andExpect(status().isOk());
    }
}
