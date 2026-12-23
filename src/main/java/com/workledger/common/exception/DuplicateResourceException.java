package com.workledger.common.exception;

/** The operation would create a duplicate of a resource that must be unique. */
public class DuplicateResourceException extends RuntimeException {

    public DuplicateResourceException(String message) {
        super(message);
    }
}
