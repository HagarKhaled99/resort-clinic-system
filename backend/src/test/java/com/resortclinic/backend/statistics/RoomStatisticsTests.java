package com.resortclinic.backend.statistics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.YearMonth;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.support.TestTokens;

/** Figures per hotel room: each visit / emergency / appointment counts for the room the guest was in that day. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class RoomStatisticsTests {

    private static final YearMonth MONTH = YearMonth.of(2031, 3); // no demo data in this month

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private RoomStatistics statistics;

    private long anna;
    private long hans;
}
