package com.stockpilot.app.common.concurrency;

import com.stockpilot.app.common.exception.ConcurrencyConflictException;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;

/**
 * Executes a transactional action, retrying it when an optimistic-lock conflict
 * ({@link OptimisticLockingFailureException}, which Hibernate's {@code @Version}
 * failures translate to) occurs.
 *
 * <p>The supplied action MUST create its own transaction on each invocation
 * (i.e. it should call a {@code @Transactional} method on a different bean), so
 * that each retry re-reads the current version and re-applies the change. When
 * the retry budget is exhausted the conflict is surfaced as a
 * {@link ConcurrencyConflictException} (HTTP 409).
 */
public final class OptimisticLockingRetry {

    private static final Logger log = LoggerFactory.getLogger(OptimisticLockingRetry.class);

    private OptimisticLockingRetry() {
    }

    public static <T> T execute(int maxAttempts, String operation, Supplier<T> action) {
        int attempts = Math.max(1, maxAttempts);
        OptimisticLockingFailureException lastError = null;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                return action.get();
            } catch (OptimisticLockingFailureException ex) {
                lastError = ex;
                log.warn("Optimistic lock conflict on '{}' (attempt {}/{}); retrying", operation, attempt, attempts);
                Thread.onSpinWait();
            }
        }
        log.error("Optimistic lock conflict on '{}' persisted after {} attempts", operation, attempts, lastError);
        throw new ConcurrencyConflictException(
                "Could not complete '%s' after %d attempts due to concurrent updates; please retry"
                        .formatted(operation, attempts));
    }
}
