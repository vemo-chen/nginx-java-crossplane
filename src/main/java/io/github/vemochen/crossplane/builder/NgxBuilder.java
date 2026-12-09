/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.builder;

import io.github.vemochen.crossplane.model.Config;
import io.github.vemochen.crossplane.model.Directive;
import io.github.vemochen.crossplane.model.Payload;

import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

/**
 * Renders crossplane {@link Config} / {@link Directive} trees back into valid NGINX configuration text.
 */
public final class NgxBuilder {

    private static final String HEADER =
            "# This config was built from JSON using nginx-java-crossplane.\n"
                    + "# Derived from NGINX crossplane (https://github.com/nginxinc/crossplane)\n\n";

    private NgxBuilder() {
    }

    public static String build(Config config) {
        return build(config, BuildOptions.defaults());
    }

    public static String build(Config config, BuildOptions options) {
        List<Directive> parsed = config != null ? config.getParsed() : null;
        return build(parsed, options);
    }

    public static String build(List<Directive> directives, BuildOptions options) {
        BuildOptions opts = options != null ? options : BuildOptions.defaults();
        int indent = opts.getIndent() <= 0 ? 4 : opts.getIndent();
        String eol = opts.getLineEnding();

        StringBuilder out = new StringBuilder();
        if (opts.isHeader()) {
            out.append("\n".equals(eol) ? HEADER : HEADER.replace("\n", eol));
        }

        if (directives != null && !directives.isEmpty()) {
            StringBuilder body = new StringBuilder();
            buildBlock(body, null, directives, 0, 0, indent, opts, eol);
            String bodyStr = body.toString();
            if (bodyStr.endsWith(eol)) {
                bodyStr = bodyStr.substring(0, bodyStr.length() - eol.length());
            }
            out.append(bodyStr);
        }
        return out.toString();
    }

    public static void build(Writer writer, Config config, BuildOptions options) throws IOException {
        writer.write(build(config, options));
        writer.flush();
    }

    /**
     * Builds all configuration files in {@code payload} and writes them to disk under {@code dir}.
     */
    public static void buildFiles(Payload payload, Path dir, BuildOptions options) throws IOException {
        BuildOptions opts = options != null ? options : BuildOptions.defaults();
        Path baseDir = dir != null ? dir : Paths.get("").toAbsolutePath();
        String eol = opts.getLineEnding();

        for (Config config : payload.getConfig()) {
            Path target = Paths.get(config.getFile());
            if (!target.isAbsolute()) {
                target = baseDir.resolve(target);
            }
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            String built = rtrimWhitespace(build(config, opts)) + eol;
            Files.write(target, built.getBytes(opts.getCharset()));
        }
    }

    private static void buildBlock(
            StringBuilder sb,
            Directive parent,
            List<Directive> block,
            int depth,
            int lastLine,
            int indent,
            BuildOptions options,
            String eol) {

        Map<String, ExternalBuilder> extBuilders = options.getExternalBuilders();
        boolean preserveQuotes = options.isPreserveOriginalQuotes();

        for (int i = 0; i < block.size(); i++) {
            Directive stmt = block.get(i);

            // Inline comment on the same line as the previous statement
            if (stmt.isComment() && stmt.getLine() > 0 && stmt.getLine() == lastLine) {
                sb.append(" #").append(stmt.getComment());
                continue;
            }

            if (i != 0 || parent != null) {
                sb.append(eol);
            }

            appendMargin(sb, options.isTabs(), indent, depth);

            if (stmt.isComment()) {
                sb.append('#').append(stmt.getComment());
                lastLine = stmt.getLine();
                continue;
            }

            String directive = formatToken(stmt.getDirective(), stmt.getDirectiveQuoteChar(), preserveQuotes);

            ExternalBuilder ext = extBuilders.get(stmt.getDirective());
            if (ext != null) {
                sb.append(ext.build(stmt));
                lastLine = stmt.getLine();
                continue;
            }

            sb.append(directive);
            List<String> args = stmt.getArgs();
            List<Character> argQuotes = stmt.getArgQuoteChars();

            if ("if".equals(stmt.getDirective())) {
                sb.append(" (");
                if (args != null) {
                    for (int a = 0; a < args.size(); a++) {
                        if (a > 0) {
                            sb.append(' ');
                        }
                        char q = (argQuotes != null && a < argQuotes.size() && argQuotes.get(a) != null)
                                ? argQuotes.get(a) : '\0';
                        sb.append(formatToken(args.get(a), q, preserveQuotes));
                    }
                }
                sb.append(')');
            } else if (args != null) {
                for (int a = 0; a < args.size(); a++) {
                    char q = (argQuotes != null && a < argQuotes.size() && argQuotes.get(a) != null)
                            ? argQuotes.get(a) : '\0';
                    sb.append(' ').append(formatToken(args.get(a), q, preserveQuotes));
                }
            }

            if (!stmt.isBlock()) {
                sb.append(';');
            } else {
                sb.append(" {");
                buildBlock(sb, stmt, stmt.getBlock(), depth + 1, stmt.getLine(), indent, options, eol);
                sb.append(eol);
                appendMargin(sb, options.isTabs(), indent, depth);
                sb.append('}');
            }

            lastLine = stmt.getLine();
        }
    }

    private static void appendMargin(StringBuilder sb, boolean tabs, int indent, int depth) {
        if (tabs) {
            for (int i = 0; i < depth; i++) {
                sb.append('\t');
            }
        } else {
            int spaces = depth * indent;
            for (int i = 0; i < spaces; i++) {
                sb.append(' ');
            }
        }
    }

    /**
     * Quotes an NGINX token when required so that it round-trips unambiguously through the lexer.
     */
    public static String enquote(String arg) {
        if (arg == null) {
            return "";
        }
        if (!needsQuote(arg)) {
            return arg;
        }
        return repr(arg).replace("\\\\", "\\");
    }

    private static String formatToken(String arg, char origQuote, boolean preserveOriginalQuotes) {
        if (arg == null) {
            return "";
        }
        if (preserveOriginalQuotes && (origQuote == '\'' || origQuote == '"')) {
            String preserved = tryFormatWithQuote(arg, origQuote);
            if (preserved != null) {
                return preserved;
            }
        }
        return enquote(arg);
    }

    private static String tryFormatWithQuote(String arg, char quoteChar) {
        if (arg.indexOf('\n') >= 0 || arg.indexOf('\r') >= 0) {
            return null;
        }
        int trailingBackslashes = 0;
        for (int i = arg.length() - 1; i >= 0 && arg.charAt(i) == '\\'; i--) {
            trailingBackslashes++;
        }
        if ((trailingBackslashes & 1) == 1) {
            return null;
        }
        StringBuilder sb = new StringBuilder(arg.length() + 2);
        sb.append(quoteChar);
        for (int i = 0; i < arg.length(); i++) {
            char c = arg.charAt(i);
            if (c == quoteChar) {
                sb.append('\\').append(quoteChar);
            } else {
                sb.append(c);
            }
        }
        sb.append(quoteChar);
        return sb.toString();
    }

    static boolean needsQuote(String s) {
        if (s.isEmpty()) {
            return true;
        }

        String chars = escape(s);
        if (chars.isEmpty()) {
            return true;
        }

        int firstCp = chars.codePointAt(0);
        if (Character.isWhitespace(firstCp)
                || isQuoteTriggerFirst(firstCp)
                || chars.startsWith("${")) {
            return true;
        }

        boolean expanding = false;
        int prev = 0;
        int last = firstCp;

        int i = Character.charCount(firstCp);
        while (i < chars.length()) {
            int c = chars.codePointAt(i);
            i += Character.charCount(c);
            last = c;

            if (prev == '\\') {
                prev = 0;
                continue;
            }
            if (Character.isWhitespace(c) || isQuoteTriggerInner(c)) {
                return true;
            }
            if ((expanding && prev == '$' && c == '{') || (!expanding && c == '}')) {
                return true;
            }
            if ((expanding && c == '}') || (!expanding && prev == '$' && c == '{')) {
                expanding = !expanding;
            }
            prev = c;
        }

        return expanding || last == '\\' || last == '$';
    }

    private static boolean isQuoteTriggerFirst(int cp) {
        return cp == '{' || cp == '}' || cp == ';' || cp == '"' || cp == '\'' || cp == '#';
    }

    private static boolean isQuoteTriggerInner(int cp) {
        return cp == '{' || cp == ';' || cp == '"' || cp == '\'';
    }

    private static String escape(String s) {
        boolean interesting = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{' || c == '}' || c == '$' || c == ';' || c == '\\') {
                interesting = true;
                break;
            }
        }
        if (!interesting) {
            return s;
        }

        StringBuilder sb = new StringBuilder(s.length());
        int pc = 0;
        int cc = 0;
        for (int i = 0; i < s.length(); ) {
            cc = s.codePointAt(i);
            i += Character.charCount(cc);

            if (pc == '\\' || (pc == '$' && cc == '{')) {
                sb.appendCodePoint(pc);
                sb.appendCodePoint(cc);
                pc = 0;
                continue;
            }
            if (pc == '$') {
                sb.appendCodePoint(pc);
            }
            if (cc != '\\' && cc != '$') {
                sb.appendCodePoint(cc);
            }
            pc = cc;
        }
        if (cc == '\\' || cc == '$') {
            sb.appendCodePoint(cc);
        }
        return sb.toString();
    }

    /**
     * Port of Go's {@code repr(s)} using {@code strconv.Quote} semantics while preserving printable UTF-8.
     */
    static String repr(String s) {
        String quoted = goQuote(s);
        if (s.indexOf('"') >= 0) {
            String inner = quoted.substring(1, quoted.length() - 1)
                    .replace("\\\"", "\"")
                    .replace("'", "\\'");
            return "'" + inner + "'";
        }
        return quoted;
    }

    private static String goQuote(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 2);
        sb.append('"');
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            switch (cp) {
                case '\\':
                    sb.append("\\\\");
                    break;
                case '"':
                    sb.append("\\\"");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                case '\b':
                    sb.append("\\b");
                    break;
                case '\f':
                    sb.append("\\f");
                    break;
                case 0x07:
                    sb.append("\\a");
                    break;
                case 0x0B:
                    sb.append("\\v");
                    break;
                default:
                    if (isPrintableUnicode(cp)) {
                        sb.appendCodePoint(cp);
                    } else if (cp < 0x100) {
                        sb.append(String.format("\\x%02x", cp));
                    } else if (cp < 0x10000) {
                        sb.append(String.format("\\u%04x", cp));
                    } else {
                        sb.append(String.format("\\U%08x", cp));
                    }
                    break;
            }
        }
        sb.append('"');
        return sb.toString();
    }

    private static boolean isPrintableUnicode(int cp) {
        if (cp == ' ') {
            return true;
        }
        if (cp < 0x20 || cp == 0x7F) {
            return false;
        }
        int type = Character.getType(cp);
        return type != Character.CONTROL
                && type != Character.FORMAT
                && type != Character.SURROGATE
                && type != Character.PRIVATE_USE
                && type != Character.UNASSIGNED
                && type != Character.LINE_SEPARATOR
                && type != Character.PARAGRAPH_SEPARATOR;
    }

    private static String rtrimWhitespace(String s) {
        int end = s.length();
        while (end > 0 && Character.isWhitespace(s.charAt(end - 1))) {
            end--;
        }
        return s.substring(0, end);
    }
}
