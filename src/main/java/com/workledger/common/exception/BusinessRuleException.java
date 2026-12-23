package com.workledger.common.exception;

/** A business invariant was violated (validation of domain rules, not input format). */
public class BusinessRuleException extends RuntimeException {

    public BusinessRuleException(String message) {
        super(message);
    }
}
