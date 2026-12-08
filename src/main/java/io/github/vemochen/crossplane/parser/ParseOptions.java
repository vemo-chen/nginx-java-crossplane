/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.parser;

import io.github.vemochen.crossplane.analyzer.DirectiveMasks;
import io.github.vemochen.crossplane.analyzer.DirectiveMatcher;
import io.github.vemochen.crossplane.lexer.LexOptions;
import lombok.Getter;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * Configuration options controlling how {@link NgxParser} parses NGINX configuration files.
 */
@Getter
public class ParseOptions {

    private final List<String> ignoreDirectives = new ArrayList<>();
    private Function<Throwable, Object> errorCallback;
    private FileOpener fileOpener;
    private FileGlobber fileGlobber;
    private boolean stopParsingOnError;
    private boolean combineConfigs;
    private boolean singleFile;
    private boolean parseComments;
    private boolean errorOnUnknownDirectives;
    private boolean skipDirectiveContextCheck;
    private boolean skipDirectiveArgsCheck;
    private final List<DirectiveMatcher> directiveSources = new ArrayList<>();
    private LexOptions lexOptions = LexOptions.defaults();
    private Charset charset = StandardCharsets.UTF_8;

    public static ParseOptions defaults() {
        return new ParseOptions();
    }

    /**
     * Preset for preserving comments, parsing a single file without following includes,
     * and failing fast on errors.
     */
    public static ParseOptions singleFileWithComments() {
        return new ParseOptions()
                .singleFile(true)
                .parseComments(true)
                .stopParsingOnError(true);
    }

    public ParseOptions ignoreDirectives(String... directives) {
        if (directives != null) {
            this.ignoreDirectives.addAll(Arrays.asList(directives));
        }
        return this;
    }

    public ParseOptions errorCallback(Function<Throwable, Object> errorCallback) {
        this.errorCallback = errorCallback;
        return this;
    }

    public ParseOptions fileOpener(FileOpener fileOpener) {
        this.fileOpener = fileOpener;
        return this;
    }

    public ParseOptions fileGlobber(FileGlobber fileGlobber) {
        this.fileGlobber = fileGlobber;
        return this;
    }

    public ParseOptions stopParsingOnError(boolean stopParsingOnError) {
        this.stopParsingOnError = stopParsingOnError;
        return this;
    }

    public ParseOptions combineConfigs(boolean combineConfigs) {
        this.combineConfigs = combineConfigs;
        return this;
    }

    public ParseOptions singleFile(boolean singleFile) {
        this.singleFile = singleFile;
        return this;
    }

    public ParseOptions parseComments(boolean parseComments) {
        this.parseComments = parseComments;
        return this;
    }

    public ParseOptions errorOnUnknownDirectives(boolean errorOnUnknownDirectives) {
        this.errorOnUnknownDirectives = errorOnUnknownDirectives;
        return this;
    }

    public ParseOptions skipDirectiveContextCheck(boolean skip) {
        this.skipDirectiveContextCheck = skip;
        return this;
    }

    public ParseOptions skipDirectiveArgsCheck(boolean skip) {
        this.skipDirectiveArgsCheck = skip;
        return this;
    }

    public ParseOptions addDirectiveSource(DirectiveMatcher matcher) {
        if (matcher != null) {
            this.directiveSources.add(matcher);
        }
        return this;
    }

    public ParseOptions lexOptions(LexOptions lexOptions) {
        this.lexOptions = lexOptions != null ? lexOptions : LexOptions.defaults();
        return this;
    }

    public ParseOptions charset(Charset charset) {
        this.charset = charset != null ? charset : StandardCharsets.UTF_8;
        return this;
    }

    /**
     * Enables {@code *_by_lua_block} lexing and registers Lua directive validation rules.
     */
    public ParseOptions withLua() {
        this.lexOptions.withLua();
        if (this.directiveSources.isEmpty()) {
            this.directiveSources.add(DirectiveMasks.defaultMatcher());
        }
        this.directiveSources.add(DirectiveMasks.lua());
        return this;
    }

    public List<String> getIgnoreDirectives() {
        return Collections.unmodifiableList(ignoreDirectives);
    }

    public List<DirectiveMatcher> getDirectiveSources() {
        return Collections.unmodifiableList(directiveSources);
    }
}
