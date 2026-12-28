package com.resortclinic.backend.updates;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.support.TestTokens;

/** Medical Updates: reading the source formats, filters, honest source states, doctor only. No test calls a source. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class MedicalUpdateTests {

    @Autowired private MockMvc mvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void feedsAreReadAndOfTheEventsOnlyConferencesAreKept() throws Exception {
        var events = MedicalUpdateService.SOURCES.stream().filter(s -> s.key().equals("EMA_EVENTS")).findFirst().orElseThrow();
        var items = MedicalUpdateService.rss(events, """
                <?xml version="1.0"?><rss><channel><item><title>Annual conference, Online, from 18 March 2027, 14:00 (CET) to 19 March 2027</title>
                <link>http://example.org/a</link><pubDate>Fri, 18 Dec 2026 13:40:00 +0100</pubDate></item>
                <item><title>Q&amp;A clinic on Substance Management Services, Online, from 10 March 2027</title><link>https://example.org/b</link></item></channel></rss>""");
        assertThat(items).hasSize(1);
        assertThat(items.toString()).contains("CONFERENCE", "https://example.org/a", "2027-03-18");
        assertThat(MedicalUpdateService.rssDay("Tue, 22 Dec 2026 00:00:00 EST")).isEqualTo(LocalDate.of(2026, 12, 22));
        assertThat(MedicalUpdateService.rssDay("soon")).isNull();
    }

    @Test
    void outbreaksAndMedicineSafetyComeFirstAndStoredWorkshopsAreNotShown() throws Exception {
        String[][] rows = {{"RESEARCH", "Travel medicine", "0"}, {"NEWS", "Medicines safety", "5"}, {"NEWS", "Infectious diseases", "20"},
                {"NEWS", "Infectious diseases", "200"}, {"EVENT", "Medicines safety", "-90"}, {"CONFERENCE", "Infectious diseases", "-80"}};
        for (int i = 0; i < rows.length; i++) {
            jdbc.update("INSERT INTO medical_updates (source_key, content_type, title, url, published_on, source_name, specialty) VALUES ('X', ?, ?, ?, ?, 'X', ?)",
                    rows[i][0], "Item " + i, "https://example.org/o" + i, java.sql.Date.valueOf(LocalDate.now().minusDays(Long.parseLong(rows[i][2]))), rows[i][1]);
        }
        mvc.perform(get("/api/medical-updates").header("Authorization", tokens.doctor())).andExpect(jsonPath("$.updates[*].title")
                .value(org.hamcrest.Matchers.contains("Item 2", "Item 1", "Item 0", "Item 3", "Item 5")));
    }

    @Test
    void onlyTheDoctorReadsThemAndTheFiltersWork() throws Exception {
        jdbc.update("INSERT INTO medical_updates (source_key, content_type, title, url, published_on, source_name, specialty) VALUES "
                + "('PUBMED_TRAVEL', 'STUDY', 'Test study about 50% oral rehydration', 'https://example.org/1', DATE '2026-12-01', 'PubMed', 'Travel medicine'),"
                + "('WHO_NEWS', 'NEWS', 'Test news', 'https://example.org/2', DATE '2026-11-01', 'WHO', 'Public health')");
        mvc.perform(get("/api/medical-updates").header("Authorization", tokens.doctor())).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.updates[0].url").value("https://example.org/1"))
                .andExpect(jsonPath("$.sources[0].state").value("NEVER"));
        mvc.perform(get("/api/medical-updates").param("q", "50% ORAL").param("type", "STUDY").param("specialty", "Travel medicine")
                .param("from", "2026-11-15").header("Authorization", tokens.doctor())).andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("/api/medical-updates").param("q", "50_ oral").header("Authorization", tokens.doctor())).andExpect(jsonPath("$.total").value(0));
        for (String other : new String[] {tokens.nurse(), tokens.hotel()}) {
            mvc.perform(get("/api/medical-updates").header("Authorization", other)).andExpect(status().isForbidden());
            mvc.perform(post("/api/medical-updates/refresh").header("Authorization", other)).andExpect(status().isForbidden());
        }
    }
}
