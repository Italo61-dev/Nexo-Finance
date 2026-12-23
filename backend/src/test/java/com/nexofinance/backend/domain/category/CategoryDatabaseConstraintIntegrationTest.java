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
 * Direct PostgreSQL constraint and unique index integration tests.
 * <p>
 * Intentionally avoids class-level @Transactional so outer transactions are not held open.
 * Each test prepares its fixture and triggers the constraint violation inside a single isolated
 * REQUIRES_NEW transaction that always rolls back.
 */
@SpringBootTest
@ActiveProfiles("test")
class CategoryDatabaseConstraintIntegrationTest {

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
                .as("Expected a database constraint violation exception, but none was thrown")
                .isNotNull();

        List<Throwable> chain = getThrowableChain(throwable);

        boolean isExpectedType = throwable instanceof jakarta.persistence.PersistenceException
                || throwable instanceof org.hibernate.exception.ConstraintViolationException
                || throwable instanceof org.springframework.dao.DataIntegrityViolationException;
        assertThat(isExpectedType)
                .as("Thrown exception must be a persistence or data integrity exception, but was: %s", throwable.getClass().getName())
                .isTrue();

        SQLException sqlEx = chain.stream()
                .filter(SQLException.class::isInstance)
                .map(SQLException.class::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("SQLException not found in persistence failure cause chain"));

        assertThat(sqlEx.getSQLState())
                .as("SQLState must strictly be '23505' (PostgreSQL unique_violation). Actual SQLState: %s, Message: %s",
                        sqlEx.getSQLState(), sqlEx.getMessage())
                .isEqualTo("23505");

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
                .as("Expected violation of index '%s', but detected constraint was '%s'. Error chain: %s",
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
    @DisplayName("1. PostgreSQL constraint: Unique index UK_CATEGORY_USER_NAME_TYPE must block duplicate category ignoring case")
    void shouldEnforcePostgresUniqueIndexOnDuplicateCategoryIgnoringCase() {
        Throwable thrown = executeInIsolatedTransaction(em -> {
            User user = createTestUser(em, "cat-dup-case");
            Category c1 = Category.builder()
                    .user(user)
                    .name("Groceries")
                    .type(CategoryType.EXPENSE)
                    .active(true)
                    .build();
            em.persist(c1);
            em.flush();

            Category c2 = Category.builder()
                    .user(user)
                    .name("GROCERIES")
                    .type(CategoryType.EXPENSE)
                    .active(true)
                    .build();
            em.persist(c2);
            em.flush();
        });

        assertConstraintViolation(thrown, "uk_category_user_name_type");
    }

    @Test
    @DisplayName("2. PostgreSQL constraint: Unique index UK_CATEGORY_USER_NAME_TYPE must block duplicate even when existing category is inactive")
    void shouldEnforcePostgresUniqueIndexOnDuplicateCategoryEvenWhenInactive() {
        Throwable thrown = executeInIsolatedTransaction(em -> {
            User user = createTestUser(em, "cat-dup-inact");
            Category c1 = Category.builder()
                    .user(user)
                    .name("Electricity")
                    .type(CategoryType.EXPENSE)
                    .active(false)
                    .build();
            em.persist(c1);
            em.flush();

            Category c2 = Category.builder()
                    .user(user)
                    .name("electricity")
                    .type(CategoryType.EXPENSE)
                    .active(true)
                    .build();
            em.persist(c2);
            em.flush();
        });

        assertConstraintViolation(thrown, "uk_category_user_name_type");
    }

    @Test
    @DisplayName("3. PostgreSQL constraint: Unique index UK_SUBCATEGORY_CATEGORY_NAME must block duplicate subcategory within same category")
    void shouldEnforcePostgresUniqueIndexOnDuplicateSubcategoryInSameCategory() {
        Throwable thrown = executeInIsolatedTransaction(em -> {
            User user = createTestUser(em, "sub-dup-case");
            Category cat = Category.builder()
                    .user(user)
                    .name("Vehicle")
                    .type(CategoryType.EXPENSE)
                    .active(true)
                    .build();
            em.persist(cat);
            em.flush();

            Subcategory s1 = Subcategory.builder()
                    .category(cat)
                    .name("Fuel")
                    .active(true)
                    .build();
            em.persist(s1);
            em.flush();

            Subcategory s2 = Subcategory.builder()
                    .category(cat)
                    .name("FUEL")
                    .active(true)
                    .build();
            em.persist(s2);
            em.flush();
        });

        assertConstraintViolation(thrown, "uk_subcategory_category_name");
    }

    @Test
    @DisplayName("4. PostgreSQL constraint: Unique index UK_SUBCATEGORY_CATEGORY_NAME must block duplicate even when existing subcategory is inactive")
    void shouldEnforcePostgresUniqueIndexOnDuplicateSubcategoryEvenWhenInactive() {
        Throwable thrown = executeInIsolatedTransaction(em -> {
            User user = createTestUser(em, "sub-dup-inact");
            Category cat = Category.builder()
                    .user(user)
                    .name("Maintenance")
                    .type(CategoryType.EXPENSE)
                    .active(true)
                    .build();
            em.persist(cat);
            em.flush();

            Subcategory s1 = Subcategory.builder()
                    .category(cat)
                    .name("Parts")
                    .active(false)
                    .build();
            em.persist(s1);
            em.flush();

            Subcategory s2 = Subcategory.builder()
                    .category(cat)
                    .name("parts")
                    .active(true)
                    .build();
            em.persist(s2);
            em.flush();
        });

        assertConstraintViolation(thrown, "uk_subcategory_category_name");
    }

    @Test
    @DisplayName("5. PostgreSQL constraint: Same names must be allowed across distinct valid contexts")
    void shouldAllowSameNamesInDistinctContextsAtDatabaseLevel() {
        Throwable thrown = executeInIsolatedTransaction(em -> {
            User u1 = createTestUser(em, "ctx-u1");
            User u2 = createTestUser(em, "ctx-u2");

            // 1. Same name with distinct types for the same user (EXPENSE vs INCOME)
            Category expenseCat = Category.builder()
                    .user(u1)
                    .name("Investments")
                    .type(CategoryType.EXPENSE)
                    .active(true)
                    .build();
            em.persist(expenseCat);

            Category incomeCat = Category.builder()
                    .user(u1)
                    .name("Investments")
                    .type(CategoryType.INCOME)
                    .active(true)
                    .build();
            em.persist(incomeCat);

            // 2. Same name for distinct users
            Category user2Cat = Category.builder()
                    .user(u2)
                    .name("Investments")
                    .type(CategoryType.EXPENSE)
                    .active(true)
                    .build();
            em.persist(user2Cat);

            // 3. Same subcategory name under distinct parent categories
            Subcategory sub1 = Subcategory.builder()
                    .category(expenseCat)
                    .name("General")
                    .active(true)
                    .build();
            em.persist(sub1);

            Subcategory sub2 = Subcategory.builder()
                    .category(user2Cat)
                    .name("General")
                    .active(true)
                    .build();
            em.persist(sub2);

            em.flush();
        });

        assertThat(thrown)
                .as("Should not throw exception for identical names in distinct allowed contexts")
                .isNull();
    }
}
