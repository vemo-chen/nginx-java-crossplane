/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.lexer;

/**
 * Character-by-character (Unicode code point) scanner handed to {@link ExternalLexer}
 * implementations so they can consume custom embedded grammars (such as Lua blocks)
 * while keeping line numbers synchronized with the main lexer.
 */
public final class SubScanner {

    private final String input;
    private int index;
    private int line;
    private String current;

    public SubScanner(String input, int startIndex, int startLine) {
        this.input = input;
        this.index = startIndex;
        this.line = startLine;
    }

    /**
     * Advances to the next Unicode code point. Returns {@code false} at EOF.
     */
    public boolean scan() {
        if (index >= input.length()) {
            current = null;
            return false;
        }
        int cp = input.codePointAt(index);
        index += Character.charCount(cp);
        current = new String(Character.toChars(cp));
        if ("\n".equals(current)) {
            line++;
        }
        return true;
    }

    public String text() {
        return current;
    }

    public int line() {
        return line;
    }

    int index() {
        return index;
    }
}
