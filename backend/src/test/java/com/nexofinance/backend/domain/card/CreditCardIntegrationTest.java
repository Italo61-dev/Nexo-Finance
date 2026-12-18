package com.nexofinance.backend.domain.card;

import com.nexofinance.backend.domain.account.AccountType;
import com.nexofinance.backend.domain.account.FinancialAccount;
import com.nexofinance.backend.domain.account.FinancialAccountRepository;
import com.nexofinance.backend.domain.auth.TokenService;
import com.nexofinance.backend.domain.user.AuthProvider;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.user.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CreditCardIntegrationTest {

    private static final String NUBANK_CARD = """
            {"name":"Roxinho","bank":"NUBANK","lastFourDigits":"1234","creditLimit":5000.00,"dueDay":10,"closingDaysBeforeDue":7}
            """;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private FinancialAccountRepository accountRepository;
    @Autowired
    private CreditCardRepository creditCardRepository;
    @Autowired
    private EntityManager entityManager;

    private User user1;
    private String token1;
    private String token2;

    @BeforeEach
    void setUp() {
        user1 = createUser("card1");
        token1 = "Bearer " + tokenService.generateToken(user1);
        token2 = "Bearer " + tokenService.generateToken(createUser("card2"));
    }

    @Test
    @DisplayName("Cria o cartão junto com a conta, com o banco como instituição e a fatura aberta calculada")
    void shouldCreateCardWithAccount() throws Exception {
        String body = mockMvc.perform(json(post("/api/v1/credit-cards"), token1, NUBANK_CARD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Roxinho"))
                .andExpect(jsonPath("$.bank").value("NUBANK"))
                .andExpect(jsonPath("$.bankName").value("Nubank"))
                .andExpect(jsonPath("$.lastFourDigits").value("1234"))
                .andExpect(jsonPath("$.creditLimit").value(5000.00))
                .andExpect(jsonPath("$.color").isEmpty())
                .andExpect(jsonPath("$.openCycle.closingDate").exists())
                .andExpect(jsonPath("$.openCycle.planningMonth").exists())
                .andReturn().getResponse().getContentAsString();

        Long accountId = Long.valueOf(body.replaceAll(".*\"accountId\":(\\d+).*", "$1"));
        FinancialAccount account = accountRepository.findById(accountId).orElseThrow();
        assertThat(account.getType()).isEqualTo(AccountType.CREDIT_CARD);
        assertThat(account.getInstitution()).isEqualTo("Nubank");

        mockMvc.perform(get("/api/v1/accounts").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(jsonPath("$[0].name").value("Roxinho"));

        mockMvc.perform(get("/api/v1/credit-cards/" + accountId + "/cycles").param("count", "4").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4));
    }

    @Test
    @DisplayName("Outro banco exige nome e cor")
    void otherBankRequiresNameAndColor() throws Exception {
        mockMvc.perform(json(post("/api/v1/credit-cards"), token1, """
                        {"name":"Sicredi","bank":"OTHER","lastFourDigits":"9999","creditLimit":1000,"dueDay":5,"closingDaysBeforeDue":6}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Informe o nome do banco."));

        mockMvc.perform(json(post("/api/v1/credit-cards"), token1, """
                        {"name":"Sicredi","bank":"OTHER","otherBankName":"Sicredi","color":"WINE","lastFourDigits":"9999","creditLimit":1000,"dueDay":5,"closingDaysBeforeDue":6}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bankName").value("Sicredi"))
                .andExpect(jsonPath("$.color").value("WINE"));
    }

    @Test
    @DisplayName("Valida os 4 últimos números, o limite e os dias")
    void shouldValidateFields() throws Exception {
        mockMvc.perform(json(post("/api/v1/credit-cards"), token1, """
                        {"name":"X","bank":"NUBANK","lastFourDigits":"12a4","creditLimit":0,"dueDay":32,"closingDaysBeforeDue":0}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.length()").value(4));
    }

    @Test
    @DisplayName("Apelido repetido entre as contas é recusado")
    void shouldRejectDuplicateName() throws Exception {
        mockMvc.perform(json(post("/api/v1/credit-cards"), token1, NUBANK_CARD)).andExpect(status().isCreated());
        mockMvc.perform(json(post("/api/v1/credit-cards"), token1, NUBANK_CARD))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("Roxinho")));
    }

    @Test
    @DisplayName("Atualiza o cartão e completa uma conta de cartão criada sem dados (ex.: onboarding)")
    void shouldUpdateAndCompleteCard() throws Exception {
        FinancialAccount bare = accountRepository.save(FinancialAccount.builder()
                .user(user1).name("Cartão do onboarding").type(AccountType.CREDIT_CARD).active(true).build());

        mockMvc.perform(get("/api/v1/credit-cards/" + bare.getId()).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNotFound());

        mockMvc.perform(json(put("/api/v1/credit-cards/" + bare.getId()), token1, """
                        {"name":"Cartão Inter","bank":"INTER","lastFourDigits":"4321","creditLimit":2500.50,"dueDay":15,"closingDaysBeforeDue":10}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Cartão Inter"))
                .andExpect(jsonPath("$.bankName").value("Inter"))
                .andExpect(jsonPath("$.dueDay").value(15));

        assertThat(creditCardRepository.existsByAccount_Id(bare.getId())).isTrue();
    }

    @Test
    @DisplayName("Conta que não é cartão não recebe dados de cartão, e conta com cartão não muda de tipo")
    void shouldGuardAccountType() throws Exception {
        FinancialAccount checking = accountRepository.save(FinancialAccount.builder()
                .user(user1).name("Corrente").type(AccountType.CHECKING).active(true).build());
        mockMvc.perform(json(put("/api/v1/credit-cards/" + checking.getId()), token1, NUBANK_CARD))
                .andExpect(status().isBadRequest());

        String body = mockMvc.perform(json(post("/api/v1/credit-cards"), token1, NUBANK_CARD)).andReturn().getResponse().getContentAsString();
        String accountId = body.replaceAll(".*\"accountId\":(\\d+).*", "$1");
        mockMvc.perform(json(put("/api/v1/accounts/" + accountId), token1, """
                        {"name":"Roxinho","type":"CHECKING"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("não pode mudar de tipo")));
    }

    @Test
    @DisplayName("Um usuário não vê nem altera o cartão de outro")
    void shouldIsolateUsers() throws Exception {
        String body = mockMvc.perform(json(post("/api/v1/credit-cards"), token1, NUBANK_CARD)).andReturn().getResponse().getContentAsString();
        String accountId = body.replaceAll(".*\"accountId\":(\\d+).*", "$1");

        mockMvc.perform(get("/api/v1/credit-cards/" + accountId).contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/credit-cards/" + accountId + "/cycles").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(status().isNotFound());
        mockMvc.perform(json(put("/api/v1/credit-cards/" + accountId), token2, NUBANK_CARD))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/credit-cards").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token2))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("Prévia dos ciclos antes de salvar e exclusão do cartão junto com a conta")
    void shouldPreviewCyclesAndDeleteWithAccount() throws Exception {
        mockMvc.perform(get("/api/v1/credit-cards/cycles/preview").param("dueDay", "31").param("closingDaysBeforeDue", "7")
                        .contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].dueDate").exists());

        mockMvc.perform(get("/api/v1/credit-cards/cycles/preview").param("dueDay", "40").param("closingDaysBeforeDue", "7")
                        .contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/credit-cards/cycles/preview").param("dueDay", "10").param("closingDaysBeforeDue", "7").contextPath("/api/v1"))
                .andExpect(status().isUnauthorized());

        String body = mockMvc.perform(json(post("/api/v1/credit-cards"), token1, NUBANK_CARD)).andReturn().getResponse().getContentAsString();
        Long accountId = Long.valueOf(body.replaceAll(".*\"accountId\":(\\d+).*", "$1"));
        mockMvc.perform(delete("/api/v1/accounts/" + accountId + "/permanent").contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token1))
                .andExpect(status().isNoContent());
        entityManager.flush();
        entityManager.clear();
        assertThat(creditCardRepository.existsByAccount_Id(accountId)).isFalse();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String token, String body) {
        return builder.contextPath("/api/v1").header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private User createUser(String prefix) {
        return userRepository.save(User.builder()
                .name("Usuário " + prefix)
                .email(prefix + "." + System.nanoTime() + "@card-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build());
    }
}
