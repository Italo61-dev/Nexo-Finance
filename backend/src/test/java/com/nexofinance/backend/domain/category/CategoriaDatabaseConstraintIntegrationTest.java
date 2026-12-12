package com.nexofinance.backend.domain.category;

import com.nexofinance.backend.domain.user.AuthProvider;
import com.nexofinance.backend.domain.user.Role;
import com.nexofinance.backend.domain.user.User;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Testes integrados diretos de constraints e índices do PostgreSQL.
 * <p>
 * Não utiliza @Transactional no nível da classe para não manter transações externas suspensas.
 * Toda a preparação da fixture e a tentativa de duplicidade ocorrem na mesma transação isolada,
 * encerrada por rollback garantido ao final de cada execução.
 */
@SpringBootTest
@ActiveProfiles("test")
class CategoriaDatabaseConstraintIntegrationTest {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Throwable executeInIsolatedTransaction(Consumer<EntityManager> action) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        try {
            template.execute(status -> {
                action.accept(entityManager);
                status.setRollbackOnly();
                return null;
            });
            return null;
        } catch (Throwable ex) {
            return ex;
        }
    }

    private User createTestUser(EntityManager em, String prefix) {
        User user = User.builder()
                .name("User " + prefix)
                .email(prefix + "." + System.nanoTime() + "@constraint-test.com")
                .passwordHash("secret123")
                .authProvider(AuthProvider.LOCAL)
                .role(Role.ROLE_USER)
                .active(true)
                .build();
        em.persist(user);
        em.flush();
        return user;
    }

    private void assertConstraintViolation(Throwable throwable, String expectedConstraintName) {
        assertThat(throwable)
                .as("Esperava uma exceção de violação de constraint do banco, mas nenhuma foi lançada")
                .isNotNull();

        List<Throwable> chain = getThrowableChain(throwable);

        // 1. Confirmar que é uma exceção de persistência/integridade
        boolean isExpectedType = throwable instanceof jakarta.persistence.PersistenceException
                || throwable instanceof org.hibernate.exception.ConstraintViolationException
                || throwable instanceof org.springframework.dao.DataIntegrityViolationException;
        assertThat(isExpectedType)
                .as("Exceção lançada deve ser de persistência ou integridade de dados, mas foi: %s", throwable.getClass().getName())
                .isTrue();

        // 2. Tornar OBRIGATÓRIA a presença de SQLException e exigir estritamente SQLState 23505
        SQLException sqlEx = chain.stream()
                .filter(SQLException.class::isInstance)
                .map(SQLException.class::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Exceção SQLException não encontrada na cadeia de causas da falha de persistência"));

        assertThat(sqlEx.getSQLState())
                .as("O código SQLState é obrigatório e deve ser estritamente '23505' (unique_violation no PostgreSQL). " +
                        "Um código '23503' (FK) ou '23514' (CHECK) indica que o teste falhou pelo motivo errado! SQLState real: %s, Mensagem: %s",
                        sqlEx.getSQLState(), sqlEx.getMessage())
                .isEqualTo("23505");

        // 3. Confirmar que o índice/constraint específico foi violado
        Optional<org.hibernate.exception.ConstraintViolationException> hibernateExOpt = chain.stream()
                .filter(org.hibernate.exception.ConstraintViolationException.class::isInstance)
                .map(org.hibernate.exception.ConstraintViolationException.class::cast)
                .findFirst();

        String constraintName = hibernateExOpt
                .map(org.hibernate.exception.ConstraintViolationException::getConstraintName)
                .orElse("");

        String concatenatedMessages = chain.stream()
                .map(Throwable::getMessage)
                .filter(Objects::nonNull)
                .collect(Collectors.joining(" | "))
                .toLowerCase();

        boolean matched = constraintName.equalsIgnoreCase(expectedConstraintName)
                || concatenatedMessages.contains(expectedConstraintName.toLowerCase());

        assertThat(matched)
                .as("Esperava violação do índice '%s', mas o constraint detectado foi '%s'. Detalhes da cadeia de erros: %s",
                        expectedConstraintName, constraintName, concatenatedMessages)
                .isTrue();
    }

    private List<Throwable> getThrowableChain(Throwable throwable) {
        List<Throwable> chain = new ArrayList<>();
        Throwable current = throwable;
        while (current != null && !chain.contains(current)) {
            chain.add(current);
            current = current.getCause();
        }
        return chain;
    }

    @Test
    @DisplayName("1. Constraint PostgreSQL: Índice único UK_CATEGORIA_USUARIO_NOME_TIPO deve barrar categoria duplicada ignorando caixa para mesmo usuário e tipo")
    void shouldEnforcePostgresUniqueIndexOnDuplicateCategoryIgnoringCase() {
        Throwable thrown = executeInIsolatedTransaction(em -> {
            User user = createTestUser(em, "cat-dup-case");
            Categoria c1 = Categoria.builder()
                    .usuario(user)
                    .nome("Mercado")
                    .tipo(CategoriaTipo.DESPESA)
                    .ativo(true)
                    .build();
            em.persist(c1);
            em.flush();

            Categoria c2 = Categoria.builder()
                    .usuario(user)
                    .nome("MERCADO")
                    .tipo(CategoriaTipo.DESPESA)
                    .ativo(true)
                    .build();
            em.persist(c2);
            em.flush();
        });

        assertConstraintViolation(thrown, "uk_categoria_usuario_nome_tipo");
    }

    @Test
    @DisplayName("2. Constraint PostgreSQL: Índice único UK_CATEGORIA_USUARIO_NOME_TIPO deve barrar duplicidade mesmo quando categoria existente estiver inativa")
    void shouldEnforcePostgresUniqueIndexOnDuplicateCategoryEvenWhenInactive() {
        Throwable thrown = executeInIsolatedTransaction(em -> {
            User user = createTestUser(em, "cat-dup-inact");
            Categoria c1 = Categoria.builder()
                    .usuario(user)
                    .nome("Energia Eletrica")
                    .tipo(CategoriaTipo.DESPESA)
                    .ativo(false) // Inativo
                    .build();
            em.persist(c1);
            em.flush();

            Categoria c2 = Categoria.builder()
                    .usuario(user)
                    .nome("energia eletrica")
                    .tipo(CategoriaTipo.DESPESA)
                    .ativo(true)
                    .build();
            em.persist(c2);
            em.flush();
        });

        assertConstraintViolation(thrown, "uk_categoria_usuario_nome_tipo");
    }

    @Test
    @DisplayName("3. Constraint PostgreSQL: Índice único UK_SUBCATEGORIA_CATEGORIA_NOME deve barrar subcategoria duplicada na mesma categoria")
    void shouldEnforcePostgresUniqueIndexOnDuplicateSubcategoryInSameCategory() {
        Throwable thrown = executeInIsolatedTransaction(em -> {
            User user = createTestUser(em, "sub-dup-case");
            Categoria cat = Categoria.builder()
                    .usuario(user)
                    .nome("Veiculo")
                    .tipo(CategoriaTipo.DESPESA)
                    .ativo(true)
                    .build();
            em.persist(cat);
            em.flush();

            Subcategoria s1 = Subcategoria.builder()
                    .categoria(cat)
                    .nome("Combustivel")
                    .ativo(true)
                    .build();
            em.persist(s1);
            em.flush();

            Subcategoria s2 = Subcategoria.builder()
                    .categoria(cat)
                    .nome("COMBUSTIVEL")
                    .ativo(true)
                    .build();
            em.persist(s2);
            em.flush();
        });

        assertConstraintViolation(thrown, "uk_subcategoria_categoria_nome");
    }

    @Test
    @DisplayName("4. Constraint PostgreSQL: Índice único UK_SUBCATEGORIA_CATEGORIA_NOME deve barrar duplicidade mesmo quando subcategoria existente estiver inativa")
    void shouldEnforcePostgresUniqueIndexOnDuplicateSubcategoryEvenWhenInactive() {
        Throwable thrown = executeInIsolatedTransaction(em -> {
            User user = createTestUser(em, "sub-dup-inact");
            Categoria cat = Categoria.builder()
                    .usuario(user)
                    .nome("Manutencao")
                    .tipo(CategoriaTipo.DESPESA)
                    .ativo(true)
                    .build();
            em.persist(cat);
            em.flush();

            Subcategoria s1 = Subcategoria.builder()
                    .categoria(cat)
                    .nome("Pecas")
                    .ativo(false) // Inativo
                    .build();
            em.persist(s1);
            em.flush();

            Subcategoria s2 = Subcategoria.builder()
                    .categoria(cat)
                    .nome("pecas")
                    .ativo(true)
                    .build();
            em.persist(s2);
            em.flush();
        });

        assertConstraintViolation(thrown, "uk_subcategoria_categoria_nome");
    }

    @Test
    @DisplayName("5. Constraint PostgreSQL: Nomes iguais devem ser permitidos em contextos distintos previstos no banco")
    void shouldAllowSameNamesInDistinctContextsAtDatabaseLevel() {
        Throwable thrown = executeInIsolatedTransaction(em -> {
            User u1 = createTestUser(em, "ctx-u1");
            User u2 = createTestUser(em, "ctx-u2");

            // 1. Mesmo nome com tipos distintos para o mesmo usuário (DESPESA vs RECEITA)
            Categoria catDespesa = Categoria.builder()
                    .usuario(u1)
                    .nome("Investimentos")
                    .tipo(CategoriaTipo.DESPESA)
                    .ativo(true)
                    .build();
            em.persist(catDespesa);

            Categoria catReceita = Categoria.builder()
                    .usuario(u1)
                    .nome("Investimentos")
                    .tipo(CategoriaTipo.RECEITA)
                    .ativo(true)
                    .build();
            em.persist(catReceita);

            // 2. Mesmo nome para usuários distintos
            Categoria catUser2 = Categoria.builder()
                    .usuario(u2)
                    .nome("Investimentos")
                    .tipo(CategoriaTipo.DESPESA)
                    .ativo(true)
                    .build();
            em.persist(catUser2);

            // 3. Mesma subcategoria em categorias mães distintas
            Subcategoria sub1 = Subcategoria.builder()
                    .categoria(catDespesa)
                    .nome("Geral")
                    .ativo(true)
                    .build();
            em.persist(sub1);

            Subcategoria sub2 = Subcategoria.builder()
                    .categoria(catUser2)
                    .nome("Geral")
                    .ativo(true)
                    .build();
            em.persist(sub2);

            em.flush();
        });

        assertThat(thrown)
                .as("Não deveria lançar exceção para nomes iguais em contextos distintos permitidos")
                .isNull();
    }
}
