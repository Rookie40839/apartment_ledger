package com.apartmentledger.accounting.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;

import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** An expense deleted twice at the same moment is reversed once. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class ExpenseDeleteIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void twoDeletesAtOnceReverseTheExpenseOnce() throws Exception {
        Tenant t = fixtures.tenant();
        String token = jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("ADMIN"), "ADMIN", null);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 10; round++) {
                String expense = asSystem(() -> {
                    String category = jdbc.queryForObject("INSERT INTO expense_categories (society_id, name) VALUES (?, ?) RETURNING id::text",
                            String.class, t.id(), "Race " + System.nanoTime());
                    return jdbc.queryForObject("INSERT INTO expenses (society_id, category_id, expense_date, amount_paise, description, created_by)"
                                    + " VALUES (?, ?::uuid, ?, 1000, 'x', ?) RETURNING id::text",
                            String.class, t.id(), category, AppTime.today(), t.admin().getId());
                });
                CyclicBarrier together = new CyclicBarrier(2);
                List<Future<Integer>> calls = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    calls.add(pool.submit(() -> {
                        together.await();
                        return mockMvc.perform(delete("/api/v1/admin/accounting/expenses/" + expense).param("reason", "twice")
                                .header("Authorization", "Bearer " + token)).andReturn().getResponse().getStatus();
                    }));
                }
                List<Integer> statuses = new ArrayList<>();
                for (Future<Integer> call : calls) statuses.add(call.get());
                statuses.sort(null);
                assertEquals(List.of(200, 409), statuses);
                assertEquals(2, asSystem(() -> jdbc.queryForObject("SELECT count(*)::int FROM ledger_entries"
                        + " WHERE reference_type = 'REVERSAL' AND reference_id = ?::uuid", Integer.class, expense)));
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
