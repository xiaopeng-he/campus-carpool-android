package com.hexp.campuscarpool.domain;

public final class RuleViolation extends RuntimeException {
    public RuleViolation(String message) {
        super(message);
    }
}
