/*
 * Copyright (c) 2026 vemo-chen
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane;

import io.github.vemochen.crossplane.lexer.NgxLexer;
import io.github.vemochen.crossplane.lexer.NgxToken;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class NgxLexerTest {

    @Test
    void lexSimpleConfigWithCommentsAndQuotes() {
        String conf =
                "events {\n" +
                "    worker_connections 1024;\n" +
                "}\n" +
                "# top comment\n" +
                "http {\n" +
                "    server {\n" +
                "        listen 127.0.0.1:8080; # inline\n" +
                "        return 200 \"foo bar baz\";\n" +
                "    }\n" +
                "}\n";

        List<NgxToken> tokens = NgxLexer.lex(conf);
        List<String> values = tokens.stream().map(NgxToken::getValue).collect(Collectors.toList());

        assertTrue(tokens.stream().allMatch(t -> t.getError() == null));
        assertTrue(values.contains("# top comment"));
        assertTrue(values.contains("# inline"));
        assertTrue(values.contains("foo bar baz"));
        NgxToken quoted = tokens.stream().filter(t -> "foo bar baz".equals(t.getValue())).findFirst().orElseThrow(AssertionError::new);
        assertTrue(quoted.isQuoted());
        assertEquals(8, quoted.getLine());
    }

    @Test
    void lexMessyEscapesAndVariableExpansion() {
        String conf =
                "http {\n" +
                "    server {\n" +
                "        return 200 \"Ser\\\" ' ' ver\\\\ \\ $server_addr:\\$server_port\\n\\n\";\n" +
                "        set $x ${var_name}suffix;\n" +
                "    }\n" +
                "}\n";

        List<NgxToken> tokens = NgxLexer.lex(conf);
        assertTrue(tokens.stream().allMatch(t -> t.getError() == null));

        NgxToken returnBody = tokens.stream()
                .filter(NgxToken::isQuoted)
                .findFirst()
                .orElseThrow(AssertionError::new);
        assertEquals("Ser\" ' ' ver\\\\ \\ $server_addr:\\$server_port\\n\\n", returnBody.getValue());

        List<String> values = tokens.stream().map(NgxToken::getValue).collect(Collectors.toList());
        assertTrue(values.contains("${var_name}suffix"));
    }

    @Test
    void lexDetectsUnbalancedBracesAndDuplicateSemicolons() {
        List<NgxToken> unclosed = NgxLexer.lex("http {\n    server {\n}\n");
        NgxToken last = unclosed.get(unclosed.size() - 1);
        assertNotNull(last.getError());
        assertTrue(last.getError().getWhat().contains("expecting \"}\""));

        List<NgxToken> extraClose = NgxLexer.lex("http { } }");
        NgxToken errTok = extraClose.get(extraClose.size() - 1);
        assertNotNull(errTok.getError());
        assertTrue(errTok.getError().getWhat().contains("unexpected \"}\""));

        List<NgxToken> dupSemi = NgxLexer.lex("worker_processes 1;;");
        NgxToken semiErr = dupSemi.get(dupSemi.size() - 1);
        assertNotNull(semiErr.getError());
        assertTrue(semiErr.getError().getWhat().contains("unexpected \";\""));
    }

    @Test
    void lexHandlesCrlfAndChineseComments() {
        String conf = "# 开启和关闭gzip模式\r\nworker_processes auto;\r\n";
        List<NgxToken> tokens = NgxLexer.lex(conf);
        assertEquals(4, tokens.size());
        assertEquals("# 开启和关闭gzip模式", tokens.get(0).getValue());
        assertEquals(1, tokens.get(0).getLine());
        assertEquals("worker_processes", tokens.get(1).getValue());
        assertEquals(2, tokens.get(1).getLine());
    }
}
