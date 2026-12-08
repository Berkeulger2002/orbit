package com.bundle.orbit.infrastructure;

import com.mongodb.MongoException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.TransientDataAccessException;

public final class MongoRetry {
    public static final int MAX_ATTEMPTS = 3;

    private MongoRetry() {}

    public static boolean retryStartOrResult(RuntimeException exception) {
        return exception instanceof DuplicateKeyException
                || retryTransient(exception);
    }

    public static boolean retryTransient(RuntimeException exception) {
        if (exception instanceof TransientDataAccessException) return true;
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof MongoException mongo
                    && (mongo.hasErrorLabel("TransientTransactionError")
                    || mongo.hasErrorLabel("UnknownTransactionCommitResult"))) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }
}
