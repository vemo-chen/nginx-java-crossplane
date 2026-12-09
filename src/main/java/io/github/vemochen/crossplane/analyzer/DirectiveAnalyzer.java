/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.analyzer;

import io.github.vemochen.crossplane.model.CrossplaneParseException;
import io.github.vemochen.crossplane.model.Directive;
import io.github.vemochen.crossplane.parser.ParseOptions;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static io.github.vemochen.crossplane.analyzer.DirectiveBitmasks.*;

/**
 * Validates NGINX directive contexts, argument counts, block terminators, and map-like block bodies.
 */
public final class DirectiveAnalyzer {

    private static final Map<String, Long> CONTEXTS;
    private static final Map<String, MapBodySpec> MAP_BODIES;

    private static final class MapBodySpec {
        final Map<String, Long> specialMasks;
        final long defaultMask;

        MapBodySpec(Map<String, Long> specialMasks, long defaultMask) {
            this.specialMasks = specialMasks;
            this.defaultMask = defaultMask;
        }
    }

    static {
        Map<String, Long> ctx = new HashMap<>();
        ctx.put("", NGX_MAIN_CONF);
        ctx.put("events", NGX_EVENT_CONF);
        ctx.put("mail", NGX_MAIL_MAIN_CONF);
        ctx.put("mail>server", NGX_MAIL_SRV_CONF);
        ctx.put("stream", NGX_STREAM_MAIN_CONF);
        ctx.put("stream>server", NGX_STREAM_SRV_CONF);
        ctx.put("stream>upstream", NGX_STREAM_UPS_CONF);
        ctx.put("http", NGX_HTTP_MAIN_CONF);
        ctx.put("http>server", NGX_HTTP_SRV_CONF);
        ctx.put("http>location", NGX_HTTP_LOC_CONF);
        ctx.put("http>upstream", NGX_HTTP_UPS_CONF);
        ctx.put("http>server>if", NGX_HTTP_SIF_CONF);
        ctx.put("http>location>if", NGX_HTTP_LIF_CONF);
        ctx.put("http>location>limit_except", NGX_HTTP_LMT_CONF);
        ctx.put("mgmt", NGX_MGMT_MAIN_CONF);
        ctx.put("http>oidc_provider", NGX_HTTP_OIDC_CONF);
        CONTEXTS = Collections.unmodifiableMap(ctx);

        Map<String, MapBodySpec> maps = new HashMap<>();
        maps.put("charset_map", new MapBodySpec(Collections.emptyMap(), NGX_CONF_TAKE1));

        Map<String, Long> geoSpecial = new HashMap<>();
        geoSpecial.put("ranges", NGX_CONF_NOARGS);
        geoSpecial.put("proxy_recursive", NGX_CONF_NOARGS);
        maps.put("geo", new MapBodySpec(geoSpecial, NGX_CONF_TAKE1));

        Map<String, Long> mapSpecial = new HashMap<>();
        mapSpecial.put("volatile", NGX_CONF_NOARGS);
        mapSpecial.put("hostnames", NGX_CONF_NOARGS);
        maps.put("map", new MapBodySpec(mapSpecial, NGX_CONF_TAKE1));

        maps.put("match", new MapBodySpec(Collections.emptyMap(), NGX_CONF_1MORE));
        maps.put("types", new MapBodySpec(Collections.emptyMap(), NGX_CONF_1MORE));
        maps.put("split_clients", new MapBodySpec(Collections.emptyMap(), NGX_CONF_TAKE1));

        Map<String, Long> geoip2Special = new HashMap<>();
        geoip2Special.put("auto_reload", NGX_CONF_TAKE1);
        maps.put("geoip2", new MapBodySpec(geoip2Special, NGX_CONF_1MORE));

        maps.put("otel_exporter", new MapBodySpec(Collections.emptyMap(), NGX_CONF_TAKE1));
        MAP_BODIES = Collections.unmodifiableMap(maps);
    }

    private DirectiveAnalyzer() {
    }

    public static boolean isMapLikeBlock(String directiveName) {
        return MAP_BODIES.containsKey(directiveName);
    }

    public static List<String> enterBlockCtx(Directive stmt, List<String> ctx) {
        if (!ctx.isEmpty() && "http".equals(ctx.get(0)) && "location".equals(stmt.getDirective())) {
            return Arrays.asList("http", "location");
        }
        List<String> next = new ArrayList<>(ctx.size() + 1);
        next.addAll(ctx);
        next.add(stmt.getDirective());
        return next;
    }

    public static String lastBlockName(List<String> ctx) {
        return (ctx == null || ctx.isEmpty()) ? "main" : ctx.get(ctx.size() - 1);
    }

    /**
     * Validates a directive against allowed contexts, terminators, and argument counts.
     *
     * @return {@code null} if valid, otherwise a {@link CrossplaneParseException} describing the violation.
     */
    public static CrossplaneParseException analyze(
            String fileName,
            Directive stmt,
            String terminator,
            List<String> ctx,
            ParseOptions options) {

        String ctxKey = String.join(">", ctx);
        Long currCtxObj = CONTEXTS.get(ctxKey);
        boolean knownContext = currCtxObj != null;
        long currCtx = knownContext ? currCtxObj : 0L;

        List<Long> masks = new ArrayList<>();
        boolean knownDirective = false;
        String directiveName = stmt.getDirective();

        List<DirectiveMatcher> sources = options.getDirectiveSources();
        if (sources != null && !sources.isEmpty()) {
            for (DirectiveMatcher matcher : sources) {
                long[] found = matcher.match(directiveName);
                if (found != null) {
                    for (long m : found) {
                        masks.add(m);
                    }
                    knownDirective = true;
                }
            }
        } else {
            long[] found = DirectiveMasks.defaultMatcher().match(directiveName);
            if (found != null) {
                for (long m : found) {
                    masks.add(m);
                }
                knownDirective = true;
            }
        }

        if (options.isErrorOnUnknownDirectives() && !knownDirective) {
            return new CrossplaneParseException(
                    "unknown directive \"" + directiveName + "\"",
                    fileName,
                    stmt.getLine(),
                    stmt.toSummaryString(),
                    lastBlockName(ctx));
        }

        if (!knownContext || !knownDirective) {
            return null;
        }

        List<Long> ctxMasks;
        if (options.isSkipDirectiveContextCheck()) {
            ctxMasks = masks;
        } else {
            ctxMasks = new ArrayList<>();
            for (long mask : masks) {
                if ((mask & currCtx) != 0L) {
                    ctxMasks.add(mask);
                }
            }
            if (ctxMasks.isEmpty()) {
                return new CrossplaneParseException(
                        "\"" + directiveName + "\" directive is not allowed here",
                        fileName,
                        stmt.getLine(),
                        stmt.toSummaryString(),
                        lastBlockName(ctx));
            }
        }

        if (options.isSkipDirectiveArgsCheck()) {
            return null;
        }

        String what = "";
        List<String> args = stmt.getArgs() != null ? stmt.getArgs() : Collections.emptyList();
        for (long mask : ctxMasks) {
            if ((mask & NGX_CONF_EXPR) != 0L && !validExpr(stmt)) {
                what = "directive \"" + directiveName + "\"'s is not enclosed in parentheses";
                continue;
            }
            if ((mask & NGX_CONF_BLOCK) != 0L && !"{".equals(terminator)) {
                what = "directive \"" + directiveName + "\" has no opening \"{\"";
                continue;
            }
            if ((mask & NGX_CONF_BLOCK) == 0L && !";".equals(terminator)) {
                what = "directive \"" + directiveName + "\" is not terminated by \";\"";
                continue;
            }

            if (hasValidArguments(mask, args)) {
                return null;
            } else if ((mask & NGX_CONF_FLAG) != 0L && args.size() == 1 && !validFlag(args.get(0))) {
                what = "invalid value \"" + args.get(0) + "\" in \"" + directiveName
                        + "\" directive, it must be \"on\" or \"off\"";
            } else {
                what = "invalid number of arguments in \"" + directiveName + "\" directive";
            }
        }

        return new CrossplaneParseException(
                what,
                fileName,
                stmt.getLine(),
                stmt.toSummaryString(),
                lastBlockName(ctx));
    }

    /**
     * Validates an entry inside a map-like block ({@code map}, {@code geo}, {@code types}, etc.).
     */
    public static CrossplaneParseException analyzeMapBody(
            String fileName,
            Directive parameter,
            String terminator,
            String mapCtx) {

        MapBodySpec spec = MAP_BODIES.get(mapCtx);
        if (spec == null) {
            return null;
        }
        if (!";".equals(terminator)) {
            return new CrossplaneParseException(
                    "unexpected \"" + terminator + "\"",
                    fileName,
                    parameter.getLine(),
                    parameter.toSummaryString(),
                    mapCtx);
        }

        List<String> args = parameter.getArgs() != null ? parameter.getArgs() : Collections.emptyList();
        Long specialMask = spec.specialMasks.get(parameter.getDirective());
        long mask = specialMask != null ? specialMask : spec.defaultMask;
        if (hasValidArguments(mask, args)) {
            return null;
        }

        return new CrossplaneParseException(
                "invalid number of parameters",
                fileName,
                parameter.getLine(),
                parameter.toSummaryString(),
                mapCtx);
    }

    public static boolean hasValidArguments(long mask, List<String> args) {
        int n = args.size();
        return (n <= 7 && ((mask >>> n) & 1L) != 0L)
                || ((mask & NGX_CONF_FLAG) != 0L && n == 1 && validFlag(args.get(0)))
                || ((mask & NGX_CONF_ANY) != 0L)
                || ((mask & NGX_CONF_1MORE) != 0L && n >= 1)
                || ((mask & NGX_CONF_2MORE) != 0L && n >= 2);
    }

    public static boolean validFlag(String s) {
        if (s == null) {
            return false;
        }
        String lower = s.toLowerCase(Locale.ROOT);
        return "on".equals(lower) || "off".equals(lower);
    }

    /**
     * Ensures an {@code if} expression is enclosed in {@code (} and {@code )} and is not empty.
     */
    public static boolean validExpr(Directive d) {
        List<String> args = d.getArgs();
        if (args == null || args.isEmpty()) {
            return false;
        }
        int len = args.size();
        String first = args.get(0);
        String last = args.get(len - 1);
        return first.startsWith("(")
                && last.endsWith(")")
                && ((len == 1 && first.length() > 2)
                || (len == 2 && (first.length() > 1 || last.length() > 1))
                || len > 2);
    }

    /**
     * Strips surrounding parentheses from an {@code if} directive's arguments.
     */
    public static void prepareIfArgs(Directive d) {
        List<String> args = d.getArgs();
        if (args == null || args.isEmpty()) {
            return;
        }
        int b = 0;
        int e = args.size() - 1;
        if (args.get(0).startsWith("(") && args.get(e).endsWith(")")) {
            String first = trimLeftWhitespace(args.get(0).substring(1));
            args.set(0, first);
            String last = trimRightWhitespace(args.get(e).substring(0, args.get(e).length() - 1));
            args.set(e, last);
            if (args.get(0).isEmpty()) {
                b++;
            }
            if (args.get(e).isEmpty()) {
                e--;
            }
            if (b > e) {
                d.setArgs(new ArrayList<>());
                d.setArgQuoteChars(new ArrayList<>());
            } else {
                d.setArgs(new ArrayList<>(args.subList(b, e + 1)));
                List<Character> quotes = d.getArgQuoteChars();
                if (quotes != null && quotes.size() == args.size()) {
                    d.setArgQuoteChars(new ArrayList<>(quotes.subList(b, e + 1)));
                } else {
                    d.setArgQuoteChars(null);
                }
            }
        }
    }

    private static String trimLeftWhitespace(String s) {
        int i = 0;
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
        return s.substring(i);
    }

    private static String trimRightWhitespace(String s) {
        int i = s.length();
        while (i > 0 && Character.isWhitespace(s.charAt(i - 1))) {
            i--;
        }
        return s.substring(0, i);
    }
}
