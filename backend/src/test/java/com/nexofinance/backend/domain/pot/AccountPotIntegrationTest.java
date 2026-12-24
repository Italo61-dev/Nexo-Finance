package com.nexofinance.backend.domain.pot;

import com.nexofinance.backend.domain.auth.TokenService;
import com.nexofinance.backend.domain.card.InvoiceService;
import com.nexofinance.backend.domain.user.AuthProvider;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Cofrinhos dentro de uma conta (Issue #177). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccountPotIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private InvoiceService invoiceService;
    @Autowired
    private JdbcTemplate jdbc;

    private User user1;
    private User user2;
    private String token1;
    private String token2;
    private LocalDate today;
    private long account;

    @BeforeEach
    void setUp() throws Exception {
        user1 = createUser("pot1");
        user2 = createUser("pot2");
        token1 = "Bearer " + tokenService.generateToken(user1);
        token2 = "Bearer " + tokenService.generateToken(user2);
        today = invoiceService.billingToday();
        account = account(token1, "Mercado Pago", "CHECKING", "1000.00");
    }

    @AfterEach
    void cleanUp() {
        for (User user : List.of(user1, user2)) {
            Long id = user.getId();
            jdbc.update("DELETE FROM account_transfers WHERE user_id = ?", id);
            jdbc.update("DELETE FROM invoice_payments WHERE user_id = ?", id);
            jdbc.update("DELETE FROM card_invoices WHERE user_id = ?", id);
            jdbc.update("DELETE FROM category_alerts WHERE user_id = ?", id);
            jdbc.update("DELETE FROM category_budgets WHERE user_id = ?", id);
            jdbc.update("DELETE FROM budget_months WHERE user_id = ?", id);
            jdbc.update("DELETE FROM transactions WHERE user_id = ?", id);
            jdbc.update("DELETE FROM credit_cards WHERE financial_account_id IN (SELECT id FROM financial_accounts WHERE user_id = ?)", id);
            jdbc.update("DELETE FROM financial_accounts WHERE user_id = ?", id);
            jdbc.update("DELETE FROM categories WHERE user_id = ?", id);
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    @Test
    @DisplayName("Vários cofrinhos na conta: guardar e resgatar não mudam o saldo da conta nem os totais do mês")
    void depositAndWithdraw() throws Exception {
        String month = YearMonth.from(today).toString();
        String summaryBefore = summary(month);
        long trip = pot("Viagem", null, null);
        long tax = pot("IPVA", "200.00", null);

        move(token1, trip, "DEPOSIT", "300.00", today).andExpect(status().isCreated())
                .andExpect(jsonPath("$.balance").value(1000.00))
                .andExpect(jsonPath("$.pots[*].name").value(contains("IPVA", "Viagem")))
                .andExpect(jsonPath("$.pots[*].balance").value(contains(200.00, 300.00)));
        move(token1, trip, "WITHDRAW", "50.00", today.minusDays(1)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.balance").value(1000.00))
                .andExpect(jsonPath("$.pots[1].balance").value(250.00));

        assertThat(summary(month)).isEqualTo(summaryBefore);
        mockMvc.perform(auth(get(url() + "/" + trip + "/movements"), token1))
                .andExpect(jsonPath("$[*].type").value(contains("DEPOSIT", "WITHDRAW")))
                .andExpect(jsonPath("$[0].amount").value(300.00));
        mockMvc.perform(auth(get("/api/v1/accounts"), token1))
                .andExpect(jsonPath("$[0].pots", hasSize(2)));

        // Excluir devolve o dinheiro ao disponível; o saldo da conta continua igual.
        mockMvc.perform(auth(delete(url() + "/" + trip), token1)).andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(1000.00))
                .andExpect(jsonPath("$.pots[*].id").value(contains((int) tax)));
        move(token1, tax, "DEPOSIT", "800.00", today).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Valor já guardado: sai do disponível, ou soma ao saldo quando ainda não estava nele")
    void initialAmount() throws Exception {
        pot("Reserva", "400.00", true);
        mockMvc.perform(auth(get("/api/v1/accounts/" + account), token1)).andExpect(jsonPath("$.balance").value(1000.00));
        pot("Presente", "150.00", false);
        mockMvc.perform(auth(get("/api/v1/accounts/" + account), token1)).andExpect(jsonPath("$.balance").value(1150.00));
        create(token1, "Grande", "600.01", true).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Regras: não resgata nem guarda além do que há, sem data futura, nome repetido, cartão ou conta arquivada")
    void rules() throws Exception {
        long trip = pot("Viagem", "100.00", null);
        move(token1, trip, "WITHDRAW", "100.01", today).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("não tem esse valor")));
        move(token1, trip, "DEPOSIT", "900.01", today).andExpect(status().isBadRequest());
        move(token1, trip, "DEPOSIT", "0", today).andExpect(status().isBadRequest());
        move(token1, trip, "DEPOSIT", "10.00", today.plusDays(1)).andExpect(status().isBadRequest());
        create(token1, " viagem ", null, null).andExpect(status().isBadRequest());
        create(token1, " ", null, null).andExpect(status().isBadRequest());
        mockMvc.perform(json(put(url() + "/" + trip), token1, "{\"name\":\"Férias\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.pots[0].name").value("Férias"))
                .andExpect(jsonPath("$.pots[0].balance").value(100.00));

        String card = mockMvc.perform(json(post("/api/v1/credit-cards"), token1,
                        "{\"name\":\"Cartão pot\",\"bank\":\"NUBANK\",\"lastFourDigits\":\"1357\",\"creditLimit\":3000.00,\"dueDay\":10,\"closingDaysBeforeDue\":7}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String cardId = card.replaceAll("(?s).*\"accountId\":(\\d+).*", "$1");
        mockMvc.perform(json(post("/api/v1/accounts/" + cardId + "/pots"), token1, "{\"name\":\"X\"}")).andExpect(status().isBadRequest());

        mockMvc.perform(auth(delete("/api/v1/accounts/" + account + "/permanent"), token1)).andExpect(status().isConflict());
        mockMvc.perform(auth(delete("/api/v1/accounts/" + account), token1)).andExpect(status().isNoContent());
        move(token1, trip, "DEPOSIT", "10.00", today).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Um usuário não vê nem mexe nos cofrinhos de outro")
    void isolation() throws Exception {
        long trip = pot("Viagem", "100.00", null);
        create(token2, "Invasor", null, null).andExpect(status().isNotFound());
        move(token2, trip, "WITHDRAW", "10.00", today).andExpect(status().isNotFound());
        mockMvc.perform(json(put(url() + "/" + trip), token2, "{\"name\":\"Meu\"}")).andExpect(status().isNotFound());
        mockMvc.perform(auth(delete(url() + "/" + trip), token2)).andExpect(status().isNotFound());
        mockMvc.perform(auth(get(url() + "/" + trip + "/movements"), token2)).andExpect(status().isNotFound());
        // Conta própria com o cofrinho de outro também não passa.
        long other = account(token2, "Conta do 2", "CHECKING", "50.00");
        mockMvc.perform(auth(delete("/api/v1/accounts/" + other + "/pots/" + trip), token2)).andExpect(status().isNotFound());
        mockMvc.perform(auth(get("/api/v1/accounts/" + account), token1)).andExpect(jsonPath("$.pots[0].balance").value(100.00));
    }

    private String url() {
        return "/api/v1/accounts/" + account + "/pots";
    }

    private ResultActions create(String token, String name, String amount, Boolean alreadyInBalance) throws Exception {
        return mockMvc.perform(json(post(url()), token, "{\"name\":\"" + name + "\""
                + (amount != null ? ",\"initialAmount\":" + amount : "")
                + (alreadyInBalance != null ? ",\"alreadyInBalance\":" + alreadyInBalance : "") + "}"));
    }

    private long pot(String name, String amount, Boolean alreadyInBalance) throws Exception {
        create(token1, name, amount, alreadyInBalance).andExpect(status().isCreated());
        return jdbc.queryForObject("SELECT id FROM account_pots WHERE account_id = ? AND name = ?", Long.class, account, name);
    }

    private ResultActions move(String token, long pot, String type, String amount, LocalDate date) throws Exception {
        return mockMvc.perform(json(post(url() + "/" + pot + "/movements"), token,
                "{\"type\":\"" + type + "\",\"amount\":" + amount + ",\"date\":\"" + date + "\"}"));
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder builder, String token) {
        return builder.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token);
    }

    private String summary(String month) throws Exception {
        return mockMvc.perform(auth(get("/api/v1/budgets/summary?month=" + month), token1))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private long account(String token, String name, String type, String currentBalance) throws Exception {
        String body = mockMvc.perform(json(post("/api/v1/accounts"), token, "{\"name\":\"" + name + "\",\"type\":\"" + type + "\""
                        + (currentBalance != null ? ",\"currentBalance\":" + currentBalance : "") + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll("(?s)^\\{\"id\":(\\d+).*", "$1"));
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String token, String body) {
        return builder.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private User createUser(String prefix) {
        return userRepository.saveAndFlush(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@transfer-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
