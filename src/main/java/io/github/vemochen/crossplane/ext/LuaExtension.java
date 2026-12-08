/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.ext;

import io.github.vemochen.crossplane.builder.ExternalBuilder;
import io.github.vemochen.crossplane.lexer.ExternalLexer;
import io.github.vemochen.crossplane.lexer.NgxLexer;
import io.github.vemochen.crossplane.lexer.NgxToken;
import io.github.vemochen.crossplane.lexer.SubScanner;
import io.github.vemochen.crossplane.model.CrossplaneParseException;
import io.github.vemochen.crossplane.model.Directive;

import java.util.ArrayList;
import java.util.List;

/**
 * Adds support for {@code ngx_http_lua_module} {@code *_by_lua_block} directives
 * during both lexing and building.
 */
public class LuaExtension implements ExternalLexer, ExternalBuilder {

    private static final String LEXER_FILE = "lexer";
    private static final String SET_BY_LUA_BLOCK = "set_by_lua_block";

    public static final String[] DIRECTIVE_NAMES = {
            "init_by_lua_block",
            "init_worker_by_lua_block",
            "exit_worker_by_lua_block",
            "set_by_lua_block",
            "content_by_lua_block",
            "server_rewrite_by_lua_block",
            "rewrite_by_lua_block",
            "access_by_lua_block",
            "header_filter_by_lua_block",
            "body_filter_by_lua_block",
            "log_by_lua_block",
            "balancer_by_lua_block",
            "ssl_client_hello_by_lua_block",
            "ssl_certificate_by_lua_block",
            "ssl_session_fetch_by_lua_block",
            "ssl_session_store_by_lua_block"
    };

    @Override
    public List<NgxToken> lex(SubScanner scanner, String matchedToken) {
        List<NgxToken> out = new ArrayList<>();
        int tokenDepth = 0;

        // Special handling for set_by_lua_block <var> { ... }
        if (SET_BY_LUA_BLOCK.equals(matchedToken)) {
            StringBuilder arg = new StringBuilder();
            while (scanner.scan()) {
                String next = scanner.text();
                if (NgxLexer.isSpace(next)) {
                    if (arg.length() > 0) {
                        out.add(new NgxToken(arg.toString(), scanner.line(), false));
                        break;
                    }
                    continue;
                }
                arg.append(next);
            }
            if (out.isEmpty()) {
                return out;
            }
        }

        // Expect opening '{' to start the Lua block
        while (scanner.scan()) {
            String next = scanner.text();
            if (!NgxLexer.isSpace(next)) {
                if (!"{".equals(next)) {
                    int line = scanner.line();
                    out.add(NgxToken.error(
                            new CrossplaneParseException("expected \"{\" to start lua block", LEXER_FILE, line),
                            line));
                    return out;
                }
                tokenDepth++;
                break;
            }
        }

        if (tokenDepth == 0) {
            return out;
        }

        StringBuilder body = new StringBuilder();
        boolean inQuotes = false;
        String quoteType = "";
        boolean escaped = false;

        while (scanner.scan()) {
            String next = scanner.text();

            if (escaped) {
                escaped = false;
                body.append(next);
                continue;
            }
            if (inQuotes && "\\".equals(next)) {
                escaped = true;
                body.append(next);
                continue;
            }

            if ("{".equals(next) && !inQuotes) {
                tokenDepth++;
                if (tokenDepth > 1) {
                    body.append(next);
                }
            } else if ("}".equals(next) && !inQuotes) {
                tokenDepth--;
                if (tokenDepth < 0) {
                    int line = scanner.line();
                    out.add(NgxToken.error(
                            new CrossplaneParseException("unexpected \"}\"", LEXER_FILE, line),
                            line));
                    return out;
                }
                if (tokenDepth > 0) {
                    body.append(next);
                } else {
                    int line = scanner.line();
                    out.add(new NgxToken(body.toString(), line, true));
                    // Emit synthetic ';' terminator matching crossplane's parser contract
                    out.add(new NgxToken(";", line, false));
                    return out;
                }
            } else if ("\"".equals(next) || "'".equals(next)) {
                if (!inQuotes) {
                    inQuotes = true;
                    quoteType = next;
                } else if (next.equals(quoteType)) {
                    inQuotes = false;
                }
                body.append(next);
            } else {
                body.append(next);
            }
        }

        return out;
    }

    @Override
    public String build(Directive directive) {
        List<String> args = directive.getArgs();
        if (SET_BY_LUA_BLOCK.equals(directive.getDirective())) {
            if (args == null || args.size() < 2) {
                return directive.getDirective();
            }
            return directive.getDirective() + " " + args.get(0) + " {" + args.get(1) + "}";
        }
        if (args == null || args.isEmpty()) {
            return directive.getDirective();
        }
        return directive.getDirective() + " {" + args.get(0) + "}";
    }
}
