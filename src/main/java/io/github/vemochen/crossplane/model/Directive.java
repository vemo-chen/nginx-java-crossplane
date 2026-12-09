/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Represents a single NGINX directive, comment, include statement, map entry, or block.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(exclude = {"directiveQuoteChar", "argQuoteChars"})
public class Directive {

    private String directive;
    private int line;
    private List<String> args = new ArrayList<>();
    private String file;
    private List<Integer> includes;
    private List<Directive> block;
    private String comment;
    private boolean mapBlockParameter;
    private transient char directiveQuoteChar;
    private transient List<Character> argQuoteChars;

    public Directive(
            String directive,
            int line,
            List<String> args,
            String file,
            List<Integer> includes,
            List<Directive> block,
            String comment,
            boolean mapBlockParameter) {
        this(directive, line, args, file, includes, block, comment, mapBlockParameter, '\0', null);
    }

    /**
     * Creates a simple non-block directive.
     */
    public static Directive of(String name, String... args) {
        Directive d = new Directive();
        d.setDirective(name);
        d.setArgs(new ArrayList<>(Arrays.asList(args)));
        return d;
    }

    /**
     * Creates a block directive with the given arguments and child directives.
     */
    public static Directive block(String name, List<String> args, List<Directive> children) {
        Directive d = new Directive();
        d.setDirective(name);
        d.setArgs(args != null ? new ArrayList<>(args) : new ArrayList<>());
        d.setBlock(children != null ? new ArrayList<>(children) : new ArrayList<>());
        return d;
    }

    /**
     * Creates a comment node (text should not include the leading '#').
     */
    public static Directive comment(String text) {
        return comment(text, 0);
    }

    /**
     * Creates a comment node with a line number (text should not include the leading '#').
     */
    public static Directive comment(String text, int line) {
        Directive d = new Directive();
        d.setDirective("#");
        d.setLine(line);
        d.setArgs(new ArrayList<>());
        d.setComment(text != null ? text : "");
        return d;
    }

    public boolean isBlock() {
        return block != null;
    }

    public boolean isInclude() {
        return "include".equals(directive) && includes != null;
    }

    public boolean isComment() {
        return "#".equals(directive) && comment != null;
    }

    /**
     * Returns a deep copy of this directive and its entire subtree.
     */
    public Directive deepCopy() {
        Directive copy = new Directive();
        copy.directive = this.directive;
        copy.line = this.line;
        copy.args = this.args != null ? new ArrayList<>(this.args) : new ArrayList<>();
        copy.file = this.file;
        copy.includes = this.includes != null ? new ArrayList<>(this.includes) : null;
        copy.comment = this.comment;
        copy.mapBlockParameter = this.mapBlockParameter;
        copy.directiveQuoteChar = this.directiveQuoteChar;
        copy.argQuoteChars = this.argQuoteChars != null ? new ArrayList<>(this.argQuoteChars) : null;
        if (this.block != null) {
            List<Directive> blockCopy = new ArrayList<>(this.block.size());
            for (Directive child : this.block) {
                blockCopy.add(child != null ? child.deepCopy() : null);
            }
            copy.block = blockCopy;
        }
        return copy;
    }

    /**
     * Structural equality check ignoring line numbers (useful for round-trip verification).
     */
    public boolean equalsIgnoringLine(Directive other) {
        if (this == other) {
            return true;
        }
        if (other == null) {
            return false;
        }
        if (!Objects.equals(directive, other.directive)
                || !Objects.equals(nonNullList(args), nonNullList(other.args))
                || !Objects.equals(file, other.file)
                || !Objects.equals(includes, other.includes)
                || !Objects.equals(comment, other.comment)
                || mapBlockParameter != other.mapBlockParameter) {
            return false;
        }
        if (block == null && other.block == null) {
            return true;
        }
        if (block == null || other.block == null || block.size() != other.block.size()) {
            return false;
        }
        for (int i = 0; i < block.size(); i++) {
            Directive a = block.get(i);
            Directive b = other.block.get(i);
            if (a == null ? b != null : !a.equalsIgnoringLine(b)) {
                return false;
            }
        }
        return true;
    }

    private static List<String> nonNullList(List<String> list) {
        return list != null ? list : Collections.emptyList();
    }

    /**
     * Short human-readable summary (does not render full valid NGINX config).
     */
    public String toSummaryString() {
        String joined = args != null ? String.join(" ", args) : "";
        if (block == null || block.isEmpty()) {
            return joined.isEmpty() ? String.valueOf(directive) : directive + " " + joined;
        }
        return joined.isEmpty() ? directive + " {...}" : directive + " " + joined + " {...}";
    }
}
