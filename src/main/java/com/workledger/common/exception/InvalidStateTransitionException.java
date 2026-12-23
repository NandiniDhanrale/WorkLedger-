package com.workledger.common.exception;

/** The requested workflow transition is not allowed from the entity's current state. */
public class InvalidStateTransitionException extends RuntimeException {

    public InvalidStateTransitionException(String message) {
        super(message);
    }
}
