package com.example.ads.campaign;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.ads.support.AbstractApiTest;
import com.example.ads.support.ApiClient.Resp;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Scenario IDs (C-xx) match the runbook. */
class CampaignApiTest extends AbstractApiTest {

    // ===== C-01 create ===========================================================================

    @Test
    @DisplayName("C-01 create returns 201, a Location header, and stores exactly one DRAFT row")
    void c01_create() {
        Resp r = api.post("/api/campaigns", validCampaign());

        assertThat(r.status()).isEqualTo(201);
        long id = r.body().get("id").asLong();
        assertThat(r.header("Location")).isEqualTo("/api/campaigns/" + id);
        assertThat(r.body().get("status").asText()).isEqualTo("DRAFT");
        assertThat(r.body().get("version").asLong()).isZero();

        assertThat(rowCount()).isEqualTo(1);
        Map<String, Object> row = row(id);
        assertThat(row.get("ADVERTISER_ID")).isEqualTo(1L);
        assertThat(row.get("NAME")).isEqualTo("Summer Sale");
        assertThat(row.get("OBJECTIVE")).hasToString("TRAFFIC");
        assertThat(row.get("STATUS")).hasToString("DRAFT");
        assertThat(row.get("TOTAL_BUDGET")).isEqualTo(new BigDecimal("1000.0000"));
        assertThat(row.get("DAILY_BUDGET")).isEqualTo(new BigDecimal("50.0000"));
        assertThat(row.get("CURRENCY")).isEqualTo("USD");
        assertThat(row.get("START_DATE").toString()).isEqualTo(today().plusDays(1).toString());
        assertThat(row.get("END_DATE").toString()).isEqualTo(today().plusDays(30).toString());
        assertThat(row.get("VERSION")).isEqualTo(0L);
        assertThat(row.get("CREATED_AT")).isNotNull();
        assertThat(row.get("UPDATED_AT")).isEqualTo(row.get("CREATED_AT"));
    }

    @Test
    @DisplayName("C-01b create without a daily budget stores NULL and trims the name")
    void c01b_createWithoutDailyBudget() {
        Map<String, Object> body = validCampaign();
        body.remove("dailyBudget");
        body.put("name", "  Padded Name  ");

        Resp r = api.post("/api/campaigns", body);

        assertThat(r.status()).isEqualTo(201);
        Map<String, Object> row = row(r.body().get("id").asLong());
        assertThat(row.get("DAILY_BUDGET")).isNull();
        assertThat(row.get("NAME")).isEqualTo("Padded Name");
    }

    @Test
    @DisplayName("C-01c client-supplied id, status and version are ignored on create")
    void c01c_serverControlledFieldsIgnored() {
        Map<String, Object> body = validCampaign();
        body.put("id", 999);
        body.put("status", "ACTIVE");
        body.put("version", 7);

        Resp r = api.post("/api/campaigns", body);

        assertThat(r.status()).isEqualTo(201);
        long id = r.body().get("id").asLong();
        assertThat(id).isNotEqualTo(999L);
        assertThat(row(id).get("STATUS")).hasToString("DRAFT");
        assertThat(row(id).get("VERSION")).isEqualTo(0L);
    }

    // ===== C-02 / C-03 read ======================================================================

    @Test
    @DisplayName("C-02 get returns the same data that is stored in the table")
    void c02_get() {
        long id = createCampaign();

        Resp r = api.get("/api/campaigns/" + id);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.body().get("id").asLong()).isEqualTo(id);
        assertThat(r.body().get("name").asText()).isEqualTo(row(id).get("NAME"));
        assertThat(r.body().get("totalBudget").decimalValue()).isEqualByComparingTo("1000.0000");
        assertThat(r.raw()).contains("\"totalBudget\":1000.0000");
    }

    @Test
    @DisplayName("C-03 get on an unknown id returns 404 with the standard error body")
    void c03_getUnknown() {
        Resp r = api.get("/api/campaigns/424242");

        assertThat(r.status()).isEqualTo(404);
        assertThat(r.body().get("status").asInt()).isEqualTo(404);
        assertThat(r.body().get("error").asText()).isEqualTo("Not Found");
        assertThat(r.body().get("message").asText()).contains("424242");
        assertThat(r.body().get("timestamp").asText()).isNotBlank();
        assertThat(r.body().get("fieldErrors").isArray()).isTrue();
    }

    @Test
    @DisplayName("C-03b a non-numeric id returns 400")
    void c03b_getBadId() {
        assertThat(api.get("/api/campaigns/abc").status()).isEqualTo(400);
    }

    // ===== C-04 list =============================================================================

    @Test
    @DisplayName("C-04 list filters by status and advertiser, pages results, and hides deleted rows")
    void c04_list() {
        Map<String, Object> a1 = validCampaign();
        a1.put("name", "A1");
        Map<String, Object> a2 = validCampaign();
        a2.put("name", "A2");
        Map<String, Object> b1 = validCampaign();
        b1.put("name", "B1");
        b1.put("advertiserId", 2);
        long id1 = createCampaign(a1);
        long id2 = createCampaign(a2);
        long id3 = createCampaign(b1);
        setStatus(id2, "ACTIVE");
        long deletedId = createCampaign(Map.of(
                "advertiserId", 1, "name", "Gone", "objective", "AWARENESS", "totalBudget", 10,
                "currency", "USD", "startDate", today().toString(), "endDate", today().plusDays(1).toString()));
        assertThat(api.delete("/api/campaigns/" + deletedId).status()).isEqualTo(204);

        Resp all = api.get("/api/campaigns");
        assertThat(all.status()).isEqualTo(200);
        assertThat(all.body().get("totalElements").asLong()).isEqualTo(3);
        assertThat(all.body().get("content")).hasSize(3);
        assertThat(all.body().get("content").get(0).get("id").asLong()).isEqualTo(id1);
        assertThat(all.body().get("page").asInt()).isZero();
        assertThat(all.body().get("size").asInt()).isEqualTo(20);

        Resp active = api.get("/api/campaigns?status=ACTIVE");
        assertThat(active.body().get("totalElements").asLong()).isEqualTo(1);
        assertThat(active.body().get("content").get(0).get("id").asLong()).isEqualTo(id2);

        Resp byAdvertiser = api.get("/api/campaigns?advertiserId=2");
        assertThat(byAdvertiser.body().get("totalElements").asLong()).isEqualTo(1);
        assertThat(byAdvertiser.body().get("content").get(0).get("id").asLong()).isEqualTo(id3);

        Resp pageOne = api.get("/api/campaigns?page=1&size=2");
        assertThat(pageOne.body().get("content")).hasSize(1);
        assertThat(pageOne.body().get("totalPages").asInt()).isEqualTo(2);
        assertThat(pageOne.body().get("totalElements").asLong()).isEqualTo(3);

        Resp deletedFilter = api.get("/api/campaigns?status=DELETED");
        assertThat(deletedFilter.status()).isEqualTo(200);
        assertThat(deletedFilter.body().get("totalElements").asLong()).isZero();
    }

    @ParameterizedTest(name = "C-04b list rejects {0}")
    @MethodSource("badListQueries")
    void c04b_listValidation(String query) {
        Resp r = api.get("/api/campaigns" + query);
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.body().get("status").asInt()).isEqualTo(400);
    }

    static Stream<String> badListQueries() {
        return Stream.of("?page=-1", "?size=0", "?size=101", "?size=abc", "?status=BOGUS", "?advertiserId=x");
    }

    // ===== C-05 .. C-08 update ===================================================================

    @Test
    @DisplayName("C-05 update replaces the fields, bumps version and updated_at, keeps advertiser and status")
    void c05_update() throws InterruptedException {
        long id = createCampaign();
        Map<String, Object> before = row(id);
        Thread.sleep(20);

        Map<String, Object> body = validUpdate();
        body.put("name", "Winter Sale");
        body.put("objective", "CONVERSIONS");
        body.put("totalBudget", new BigDecimal("2500.5"));
        body.remove("dailyBudget");
        body.put("currency", "EUR");
        body.put("version", 0);
        Resp r = api.put("/api/campaigns/" + id, body);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.body().get("version").asLong()).isEqualTo(1);
        Map<String, Object> after = row(id);
        assertThat(after.get("NAME")).isEqualTo("Winter Sale");
        assertThat(after.get("OBJECTIVE")).hasToString("CONVERSIONS");
        assertThat(after.get("TOTAL_BUDGET")).isEqualTo(new BigDecimal("2500.5000"));
        assertThat(after.get("DAILY_BUDGET")).isNull();
        assertThat(after.get("CURRENCY")).isEqualTo("EUR");
        assertThat(after.get("VERSION")).isEqualTo(1L);
        assertThat(after.get("ADVERTISER_ID")).isEqualTo(1L);
        assertThat(after.get("STATUS")).hasToString("DRAFT");
        assertThat(after.get("CREATED_AT")).isEqualTo(before.get("CREATED_AT"));
        assertThat(((Timestamp) after.get("UPDATED_AT")).toLocalDateTime())
                .isAfter(((Timestamp) before.get("UPDATED_AT")).toLocalDateTime());
        assertThat(rowCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("C-05b update on an unknown id returns 404 and writes nothing")
    void c05b_updateUnknown() {
        Resp r = api.put("/api/campaigns/424242", validUpdate());
        assertThat(r.status()).isEqualTo(404);
        assertThat(rowCount()).isZero();
    }

    @ParameterizedTest(name = "C-06 update rejects {0}")
    @MethodSource("invalidUpdates")
    void c06_updateValidation(String label, Consumer<Map<String, Object>> breaker) {
        long id = createCampaign();
        Map<String, Object> before = row(id);
        Map<String, Object> body = validUpdate();
        breaker.accept(body);

        Resp r = api.put("/api/campaigns/" + id, body);

        assertThat(r.status()).isEqualTo(400);
        assertThat(row(id)).isEqualTo(before);
    }

    static Stream<Arguments> invalidUpdates() {
        return Stream.of(
                Arguments.of("blank name", (Consumer<Map<String, Object>>) m -> m.put("name", " ")),
                Arguments.of("negative budget", (Consumer<Map<String, Object>>) m -> m.put("totalBudget", -5)),
                Arguments.of("daily above total", (Consumer<Map<String, Object>>) m -> m.put("dailyBudget", 5000)),
                Arguments.of("end before start", (Consumer<Map<String, Object>>) m -> m.put("endDate", today().toString())));
    }

    @Test
    @DisplayName("C-07 update with a stale version returns 409 and leaves the row unchanged")
    void c07_staleVersion() {
        long id = createCampaign();
        Map<String, Object> first = validUpdate();
        first.put("name", "First edit");
        assertThat(api.put("/api/campaigns/" + id, first).status()).isEqualTo(200);
        Map<String, Object> before = row(id);

        Map<String, Object> stale = validUpdate();
        stale.put("name", "Second edit");
        stale.put("version", 0);
        Resp r = api.put("/api/campaigns/" + id, stale);

        assertThat(r.status()).isEqualTo(409);
        assertThat(row(id)).isEqualTo(before);
    }

    @Test
    @DisplayName("C-08 an ENDED campaign cannot be edited")
    void c08_updateEnded() {
        long id = createCampaign();
        setStatus(id, "ACTIVE");
        setStatus(id, "ENDED");
        Map<String, Object> before = row(id);

        Resp r = api.put("/api/campaigns/" + id, validUpdate());

        assertThat(r.status()).isEqualTo(409);
        assertThat(row(id)).isEqualTo(before);
    }

    // ===== C-09 .. C-11 status ===================================================================

    @Test
    @DisplayName("C-09 walks DRAFT -> ACTIVE -> PAUSED -> ACTIVE -> ENDED and records each step")
    void c09_statusFlow() {
        long id = createCampaign();
        String[] steps = {"ACTIVE", "PAUSED", "ACTIVE", "ENDED"};
        long expectedVersion = 0;
        for (String step : steps) {
            Resp r = api.patch("/api/campaigns/" + id + "/status", Map.of("status", step));
            expectedVersion++;
            assertThat(r.status()).isEqualTo(200);
            assertThat(r.body().get("status").asText()).isEqualTo(step);
            assertThat(row(id).get("STATUS")).hasToString(step);
            assertThat(row(id).get("VERSION")).isEqualTo(expectedVersion);
        }
    }

    @ParameterizedTest(name = "C-10 {0} -> {1} is rejected with 409")
    @MethodSource("illegalTransitions")
    void c10_illegalTransition(String from, String to) {
        long id = createCampaign();
        walkTo(id, from);
        Map<String, Object> before = row(id);

        Resp r = api.patch("/api/campaigns/" + id + "/status", Map.of("status", to));

        assertThat(r.status()).isEqualTo(409);
        assertThat(row(id)).isEqualTo(before);
    }

    static Stream<Arguments> illegalTransitions() {
        return Stream.of(
                Arguments.of("DRAFT", "PAUSED"),
                Arguments.of("DRAFT", "ENDED"),
                Arguments.of("DRAFT", "DRAFT"),
                Arguments.of("ACTIVE", "DRAFT"),
                Arguments.of("ACTIVE", "ACTIVE"),
                Arguments.of("PAUSED", "DRAFT"),
                Arguments.of("PAUSED", "PAUSED"),
                Arguments.of("ENDED", "ACTIVE"),
                Arguments.of("ENDED", "PAUSED"),
                Arguments.of("DRAFT", "DELETED"),
                Arguments.of("ACTIVE", "DELETED"));
    }

    private void walkTo(long id, String target) {
        switch (target) {
            case "DRAFT" -> { }
            case "ACTIVE" -> setStatus(id, "ACTIVE");
            case "PAUSED" -> { setStatus(id, "ACTIVE"); setStatus(id, "PAUSED"); }
            case "ENDED" -> { setStatus(id, "ACTIVE"); setStatus(id, "ENDED"); }
            default -> throw new IllegalArgumentException(target);
        }
    }

    @Test
    @DisplayName("C-10b status request with a missing or unknown status returns 400")
    void c10b_statusBadBody() {
        long id = createCampaign();
        assertThat(api.patch("/api/campaigns/" + id + "/status", Map.of()).status()).isEqualTo(400);
        assertThat(api.patch("/api/campaigns/" + id + "/status", Map.of("status", "BOGUS")).status()).isEqualTo(400);
        assertThat(row(id).get("STATUS")).hasToString("DRAFT");
    }

    @Test
    @DisplayName("C-10c status change on an unknown id returns 404")
    void c10c_statusUnknown() {
        assertThat(api.patch("/api/campaigns/424242/status", Map.of("status", "ACTIVE")).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("C-11 activating a campaign whose end date has passed returns 409")
    void c11_activatePastEndDate() {
        Map<String, Object> body = validCampaign();
        body.put("startDate", today().minusDays(10).toString());
        body.put("endDate", today().minusDays(2).toString());
        long id = createCampaign(body);

        Resp r = api.patch("/api/campaigns/" + id + "/status", Map.of("status", "ACTIVE"));

        assertThat(r.status()).isEqualTo(409);
        assertThat(row(id).get("STATUS")).hasToString("DRAFT");
    }

    // ===== C-12 / C-13 delete ====================================================================

    @Test
    @DisplayName("C-12 delete is soft: 204, row stays as DELETED, then 404 and hidden from the list")
    void c12_softDelete() {
        long id = createCampaign();

        Resp r = api.delete("/api/campaigns/" + id);

        assertThat(r.status()).isEqualTo(204);
        assertThat(r.raw()).isEmpty();
        assertThat(rowCount()).isEqualTo(1);
        assertThat(row(id).get("STATUS")).hasToString("DELETED");
        assertThat(row(id).get("VERSION")).isEqualTo(1L);
        assertThat(api.get("/api/campaigns/" + id).status()).isEqualTo(404);
        assertThat(api.get("/api/campaigns").body().get("totalElements").asLong()).isZero();
        assertThat(api.delete("/api/campaigns/" + id).status()).isEqualTo(404);
        assertThat(api.put("/api/campaigns/" + id, validUpdate()).status()).isEqualTo(404);
        assertThat(api.patch("/api/campaigns/" + id + "/status", Map.of("status", "ACTIVE")).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("C-13 an ENDED campaign can be deleted")
    void c13_deleteEnded() {
        long id = createCampaign();
        setStatus(id, "ACTIVE");
        setStatus(id, "ENDED");

        assertThat(api.delete("/api/campaigns/" + id).status()).isEqualTo(204);
        assertThat(row(id).get("STATUS")).hasToString("DELETED");
    }

    @Test
    @DisplayName("C-13b delete on an unknown id returns 404")
    void c13b_deleteUnknown() {
        assertThat(api.delete("/api/campaigns/424242").status()).isEqualTo(404);
    }

    // ===== C-14 create validation ================================================================

    @ParameterizedTest(name = "C-14 create rejects {0}")
    @MethodSource("invalidCreates")
    void c14_createValidation(String label, String expectedField, Consumer<Map<String, Object>> breaker) {
        Map<String, Object> body = validCampaign();
        breaker.accept(body);

        Resp r = api.post("/api/campaigns", body);

        assertThat(r.status()).isEqualTo(400);
        assertThat(r.body().get("fieldErrors").toString()).contains("\"" + expectedField + "\"");
        assertThat(rowCount()).isZero();
    }

    static Stream<Arguments> invalidCreates() {
        return Stream.of(
                create("missing name", "name", m -> m.remove("name")),
                create("blank name", "name", m -> m.put("name", "   ")),
                create("name over 120 chars", "name", m -> m.put("name", "x".repeat(121))),
                create("missing advertiser", "advertiserId", m -> m.remove("advertiserId")),
                create("advertiser zero", "advertiserId", m -> m.put("advertiserId", 0)),
                create("missing objective", "objective", m -> m.remove("objective")),
                create("missing total budget", "totalBudget", m -> m.remove("totalBudget")),
                create("zero total budget", "totalBudget", m -> m.put("totalBudget", 0)),
                create("negative total budget", "totalBudget", m -> m.put("totalBudget", -1)),
                create("budget with 5 decimals", "totalBudget", m -> m.put("totalBudget", new BigDecimal("1.12345"))),
                create("zero daily budget", "dailyBudget", m -> m.put("dailyBudget", 0)),
                create("daily budget above total", "dailyBudget", m -> m.put("dailyBudget", 1000.01)),
                create("lowercase currency", "currency", m -> m.put("currency", "usd")),
                create("long currency", "currency", m -> m.put("currency", "USDD")),
                create("missing currency", "currency", m -> m.remove("currency")),
                create("missing start date", "startDate", m -> m.remove("startDate")),
                create("missing end date", "endDate", m -> m.remove("endDate")),
                create("end date equal to start", "endDate", m -> m.put("endDate", m.get("startDate"))),
                create("end date before start", "endDate", m -> m.put("endDate", today().minusDays(5).toString())));
    }

    private static Arguments create(String label, String field, Consumer<Map<String, Object>> breaker) {
        return Arguments.of(label, field, breaker);
    }

    @Test
    @DisplayName("C-14b unknown objective, bad date text, and malformed JSON return 400 and store nothing")
    void c14b_malformedBodies() {
        Map<String, Object> badObjective = validCampaign();
        badObjective.put("objective", "GROWTH");
        Resp r1 = api.post("/api/campaigns", badObjective);
        assertThat(r1.status()).isEqualTo(400);
        assertThat(r1.body().get("fieldErrors").toString()).contains("objective");

        Map<String, Object> badDate = new LinkedHashMap<>(validCampaign());
        badDate.put("startDate", "not-a-date");
        assertThat(api.post("/api/campaigns", badDate).status()).isEqualTo(400);

        assertThat(api.postRaw("/api/campaigns", "{ this is not json").status()).isEqualTo(400);
        assertThat(api.postRaw("/api/campaigns", "").status()).isEqualTo(400);
        assertThat(rowCount()).isZero();
    }

    @Test
    @DisplayName("C-14c several problems are all reported in fieldErrors")
    void c14c_multipleErrors() {
        Map<String, Object> body = validCampaign();
        body.put("name", "");
        body.put("totalBudget", -1);
        body.put("currency", "x");

        Resp r = api.post("/api/campaigns", body);

        assertThat(r.status()).isEqualTo(400);
        assertThat(r.body().get("fieldErrors").size()).isGreaterThanOrEqualTo(3);
    }

    // ===== C-15 duplicate names ==================================================================

    @Test
    @DisplayName("C-15 duplicate name per advertiser is rejected (case-insensitive), other advertisers may reuse it")
    void c15_duplicateName() {
        createCampaign();

        Map<String, Object> same = validCampaign();
        assertThat(api.post("/api/campaigns", same).status()).isEqualTo(409);

        Map<String, Object> differentCase = validCampaign();
        differentCase.put("name", "SUMMER SALE");
        assertThat(api.post("/api/campaigns", differentCase).status()).isEqualTo(409);
        assertThat(rowCount()).isEqualTo(1);

        Map<String, Object> otherAdvertiser = validCampaign();
        otherAdvertiser.put("advertiserId", 2);
        assertThat(api.post("/api/campaigns", otherAdvertiser).status()).isEqualTo(201);
        assertThat(rowCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("C-15b a deleted campaign's name can be reused")
    void c15b_nameReusableAfterDelete() {
        long id = createCampaign();
        assertThat(api.delete("/api/campaigns/" + id).status()).isEqualTo(204);

        assertThat(api.post("/api/campaigns", validCampaign()).status()).isEqualTo(201);
        assertThat(rowCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("C-15c renaming onto another campaign's name returns 409, keeping its own name is fine")
    void c15c_updateDuplicate() {
        Map<String, Object> other = validCampaign();
        other.put("name", "Other");
        createCampaign(other);
        long id = createCampaign();

        Map<String, Object> clash = validUpdate();
        clash.put("name", "other");
        assertThat(api.put("/api/campaigns/" + id, clash).status()).isEqualTo(409);
        assertThat(row(id).get("NAME")).isEqualTo("Summer Sale");

        assertThat(api.put("/api/campaigns/" + id, validUpdate()).status()).isEqualTo(200);
    }

    // ===== C-16 framework errors =================================================================

    @Test
    @DisplayName("C-16 unsupported method returns 405 and an unknown path returns 404 in the standard body")
    void c16_frameworkErrors() {
        Resp r405 = api.delete("/api/campaigns");
        assertThat(r405.status()).isEqualTo(405);
        assertThat(r405.body().get("status").asInt()).isEqualTo(405);

        Resp r404 = api.get("/api/nothing-here");
        assertThat(r404.status()).isEqualTo(404);
        assertThat(r404.body().get("status").asInt()).isEqualTo(404);
    }
}
