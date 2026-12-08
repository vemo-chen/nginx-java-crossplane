/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.lexer;

import io.github.vemochen.crossplane.model.CrossplaneParseException;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A single lexical token emitted by {@link NgxLexer}.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class NgxToken {

    private String value;
    private int line;
    private boolean quoted;
    private CrossplaneParseException error;

    public NgxToken(String value, int line, boolean quoted) {
        this(value, line, quoted, null);
    }

    public static NgxToken error(CrossplaneParseException error, int line) {
        return new NgxToken("", line, false, error);
    }
}
