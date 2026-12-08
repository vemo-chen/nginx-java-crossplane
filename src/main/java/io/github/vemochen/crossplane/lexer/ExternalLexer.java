/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.lexer;

import java.util.List;

/**
 * Extension point for tokenizing non-standard NGINX directives (such as {@code *_by_lua_block}).
 */
@FunctionalInterface
public interface ExternalLexer {

    /**
     * Consumes the remainder of the matched directive from {@code scanner} and returns emitted tokens.
     */
    List<NgxToken> lex(SubScanner scanner, String matchedToken);
}
