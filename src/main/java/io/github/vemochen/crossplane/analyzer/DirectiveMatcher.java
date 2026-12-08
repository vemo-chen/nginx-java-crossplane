/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.analyzer;

/**
 * Resolves valid context/arity bitmasks for a directive name.
 */
@FunctionalInterface
public interface DirectiveMatcher {

    /**
     * Returns an array of valid bitmasks for {@code directive}, or {@code null} if unknown.
     */
    long[] match(String directive);
}
