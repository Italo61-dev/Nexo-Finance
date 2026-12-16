package com.nexofinance.backend.common.concurrency;

import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PessimisticLockException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * Executes a full business operation inside a clean transaction and retries the entire
 * operation on transient database concurrency failures (deadlocks / lock acquisition errors).
 * When called inside an already active outer transaction, joins it directly to preserve atomicity.
 */
@Slf4j
@Component
public class ConcurrencyRetryExecutor {

    private static final int DEFAULT_MAX_ATTEMPTS = 3;
    private static final long BASE_BACKOFF_MILLIS = 15L;
    private static final Set<String> RETRYABLE_SQL_STATES = Set.of(
            "40P01", // PostgreSQL deadlock_detected
            "40001", // serialization_failure
            "55P03"  // lock_not_available
    );

    private final TransactionTemplate transactionTemplate;

    public ConcurrencyRetryExecutor(PlatformTransactionManager transactionManager) {
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
    }

    public <T> T executeInTransactionWithRetry(Supplier<T> operation) {
        return executeInTransactionWithRetry(DEFAULT_MAX_ATTEMPTS, operation);
    }

    public void runInTransactionWithRetry(Runnable operation) {
        executeInTransactionWithRetry(DEFAULT_MAX_ATTEMPTS, () -> {
            operation.run();
            return null;
        });
    }

    <T> T executeInTransactionWithRetry(int maxAttempts, Supplier<T> operation) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("O número máximo de tentativas deve ser pelo menos 1");
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            return operation.get();
        }

        RuntimeException lastFailure = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return transactionTemplate.execute(status -> operation.get());
            } catch (RuntimeException ex) {
                if (!isTransientConcurrencyFailure(ex)) {
                    throw ex;
                }
                lastFailure = ex;
                if (attempt == maxAttempts) {
                    log.warn("Falha de concorrência persistiu após {} tentativas: {}", maxAttempts, ex.getMessage());
                    throw ex;
                }
                log.warn("Falha transitória de concorrência na tentativa {}/{}; iniciando nova transação limpa: {}",
                        attempt, maxAttempts, ex.getMessage());
                if (!sleepBackoff(attempt)) {
                    throw ex;
                }
            }
        }
        throw lastFailure;
    }

    private boolean isTransientConcurrencyFailure(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof ConcurrencyFailureException
                    || current instanceof PessimisticLockException
                    || current instanceof OptimisticLockException
                    || current instanceof LockTimeoutException) {
                return true;
            }
            if (current instanceof SQLException sqlEx
                    && sqlEx.getSQLState() != null
                    && RETRYABLE_SQL_STATES.contains(sqlEx.getSQLState())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private boolean sleepBackoff(int attempt) {
        long jitter = ThreadLocalRandom.current().nextLong(5L, 15L);
        long delayMs = BASE_BACKOFF_MILLIS * attempt + jitter;
        try {
            Thread.sleep(delayMs);
            return true;
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
