/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane;

import io.github.vemochen.crossplane.builder.BuildOptions;
import io.github.vemochen.crossplane.builder.NgxBuilder;
import io.github.vemochen.crossplane.editor.NginxConfigEditor;
import io.github.vemochen.crossplane.lexer.LexOptions;
import io.github.vemochen.crossplane.lexer.NgxLexer;
import io.github.vemochen.crossplane.lexer.NgxToken;
import io.github.vemochen.crossplane.model.Config;
import io.github.vemochen.crossplane.model.Directive;
import io.github.vemochen.crossplane.model.Payload;
import io.github.vemochen.crossplane.parser.NgxParser;
import io.github.vemochen.crossplane.parser.ParseOptions;

import java.io.IOException;
import java.io.Writer;
import java.nio.file.Path;
import java.util.List;

/**
 * Main entry point for lexing, parsing, analyzing, editing, and building NGINX configurations.
 */
public final class Crossplane {

    private Crossplane() {
    }

    public static List<NgxToken> lex(String content) {
        return NgxLexer.lex(content);
    }

    public static List<NgxToken> lex(String content, LexOptions options) {
        return NgxLexer.lex(content, options);
    }

    public static Payload parse(String filename) throws IOException {
        return NgxParser.parse(filename, ParseOptions.defaults());
    }

    public static Payload parse(String filename, ParseOptions options) throws IOException {
        return NgxParser.parse(filename, options);
    }

    public static Payload parse(Path path) throws IOException {
        return NgxParser.parse(path, ParseOptions.defaults());
    }

    public static Payload parse(Path path, ParseOptions options) throws IOException {
        return NgxParser.parse(path, options);
    }

    public static Payload parseString(String content) throws IOException {
        return NgxParser.parseString(content, ParseOptions.defaults());
    }

    public static Payload parseString(String content, ParseOptions options) throws IOException {
        return NgxParser.parseString(content, options);
    }

    public static String build(Config config) {
        return NgxBuilder.build(config);
    }

    public static String build(Config config, BuildOptions options) {
        return NgxBuilder.build(config, options);
    }

    public static String build(List<Directive> directives, BuildOptions options) {
        return NgxBuilder.build(directives, options);
    }

    public static void build(Writer writer, Config config, BuildOptions options) throws IOException {
        NgxBuilder.build(writer, config, options);
    }

    public static void buildFiles(Payload payload, Path dir, BuildOptions options) throws IOException {
        NgxBuilder.buildFiles(payload, dir, options);
    }

    /**
     * Wraps the primary {@link Config} of {@code payload} in a convenient {@link NginxConfigEditor}.
     */
    public static NginxConfigEditor editor(Payload payload) {
        if (payload == null || payload.primaryConfig() == null) {
            throw new IllegalArgumentException("Payload does not contain a primary Config");
        }
        return new NginxConfigEditor(payload.primaryConfig());
    }

    /**
     * Wraps a {@link Config} in a convenient {@link NginxConfigEditor}.
     */
    public static NginxConfigEditor editor(Config config) {
        return new NginxConfigEditor(config);
    }
}
