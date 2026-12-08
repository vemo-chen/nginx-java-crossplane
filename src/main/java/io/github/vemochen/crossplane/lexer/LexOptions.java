/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.lexer;

import io.github.vemochen.crossplane.ext.LuaExtension;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Options for customizing lexical analysis via {@link ExternalLexer} registrations.
 */
public class LexOptions {

    private final Map<String, ExternalLexer> externalLexers = new LinkedHashMap<>();

    public static LexOptions defaults() {
        return new LexOptions();
    }

    public static LexOptions withLuaSupport() {
        return new LexOptions().withLua();
    }

    public LexOptions register(ExternalLexer lexer, String... directiveNames) {
        if (lexer != null && directiveNames != null) {
            for (String name : directiveNames) {
                externalLexers.put(name, lexer);
            }
        }
        return this;
    }

    public LexOptions withLua() {
        LuaExtension lua = new LuaExtension();
        return register(lua, LuaExtension.DIRECTIVE_NAMES);
    }

    public Map<String, ExternalLexer> getExternalLexers() {
        return Collections.unmodifiableMap(externalLexers);
    }
}
