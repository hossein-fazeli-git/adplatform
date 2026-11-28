package com.example.ads.support;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Starts the real application on a random port with in-memory H2. Tests talk to it over HTTP and
 * read the tables with JdbcTemplate. No production classes are used for assertions.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class AbstractApiTest {

    @LocalServerPort
    private int port;

    @Autowired
    protected JdbcTemplate jdbc;

    protected ApiClient api;

    @BeforeEach
    void resetState() {
        api = new ApiClient(port);
        jdbc.update("DELETE FROM campaign");
    }

    // ---- request builders -------------------------------------------------------------------

    protected static LocalDate today() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    /** A valid create body. Tests change single fields to build invalid variants. */
    protected static Map<String, Object> validCampaign() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("advertiserId", 1);
        m.put("name", "Summer Sale");
        m.put("objective", "TRAFFIC");
        m.put("totalBudget", new BigDecimal("1000.00"));
        m.put("dailyBudget", new BigDecimal("50"));
        m.put("currency", "USD");
        m.put("startDate", today().plusDays(1).toString());
        m.put("endDate", today().plusDays(30).toString());
        return m;
    }

    /** A valid update body (no advertiserId, it cannot change). */
    protected static Map<String, Object> validUpdate() {
        Map<String, Object> m = validCampaign();
        m.remove("advertiserId");
        return m;
    }

    // ---- helpers that go through the API -----------------------------------------------------

    protected long createCampaign(Map<String, Object> body) {
        ApiClient.Resp r = api.post("/api/campaigns", body);
        if (r.status() != 201) {
            throw new AssertionError("Setup failed, expected 201 but got " + r.status() + ": " + r.raw());
        }
        return r.body().get("id").asLong();
    }

    protected long createCampaign() {
        return createCampaign(validCampaign());
    }

    protected void setStatus(long id, String status) {
        ApiClient.Resp r = api.patch("/api/campaigns/" + id + "/status", Map.of("status", status));
        if (r.status() != 200) {
            throw new AssertionError("Setup failed, expected 200 but got " + r.status() + ": " + r.raw());
        }
    }

    // ---- table readers ----------------------------------------------------------------------

    protected Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT * FROM campaign WHERE id = ?", id);
    }

    protected int rowCount() {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM campaign", Integer.class);
        return n == null ? 0 : n;
    }

    protected List<Map<String, Object>> allRows() {
        return jdbc.queryForList("SELECT * FROM campaign ORDER BY id");
    }
}
