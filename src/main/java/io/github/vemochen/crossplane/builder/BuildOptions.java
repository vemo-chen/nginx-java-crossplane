/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.builder;

import io.github.vemochen.crossplane.ext.LuaExtension;
import lombok.Getter;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Options controlling how {@link NgxBuilder} renders AST nodes back into NGINX configuration text.
 */
@Getter
public class BuildOptions {

    private int indent = 4;
    private boolean tabs;
    private boolean header;
    private boolean preserveOriginalQuotes;
    private String lineEnding = "\n";
    private Charset charset = StandardCharsets.UTF_8;
    private final Map<String, ExternalBuilder> externalBuilders = new LinkedHashMap<>();

    public static BuildOptions defaults() {
        return new BuildOptions();
    }

    public static BuildOptions withLuaSupport() {
        return new BuildOptions().withLua();
    }

    public BuildOptions indent(int indent) {
        this.indent = indent;
        return this;
    }

    public BuildOptions tabs(boolean tabs) {
        this.tabs = tabs;
        return this;
    }

    public BuildOptions header(boolean header) {
        this.header = header;
        return this;
    }

    /**
     * When {@code true}, tokens parsed from an NGINX file retain their original quote style
     * ({@code '...'} or {@code "..."}) when rebuilt, instead of normalizing/stripping optional quotes.
     */
    public BuildOptions preserveOriginalQuotes(boolean preserveOriginalQuotes) {
        this.preserveOriginalQuotes = preserveOriginalQuotes;
        return this;
    }

    public BuildOptions lineEnding(String lineEnding) {
        this.lineEnding = (lineEnding != null && !lineEnding.isEmpty()) ? lineEnding : "\n";
        return this;
    }

    public BuildOptions charset(Charset charset) {
        this.charset = charset != null ? charset : StandardCharsets.UTF_8;
        return this;
    }

    public BuildOptions register(ExternalBuilder builder, String... directiveNames) {
        if (builder != null && directiveNames != null) {
            for (String name : directiveNames) {
                externalBuilders.put(name, builder);
            }
        }
        return this;
    }

    public BuildOptions withLua() {
        LuaExtension lua = new LuaExtension();
        return register(lua, LuaExtension.DIRECTIVE_NAMES);
    }

    public Map<String, ExternalBuilder> getExternalBuilders() {
        return Collections.unmodifiableMap(externalBuilders);
    }
}
