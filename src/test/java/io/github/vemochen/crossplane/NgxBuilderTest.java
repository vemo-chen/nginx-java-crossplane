/*
 * Copyright (c) 2026 vemo-chen
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane;

import io.github.vemochen.crossplane.builder.BuildOptions;
import io.github.vemochen.crossplane.builder.NgxBuilder;
import io.github.vemochen.crossplane.model.Config;
import io.github.vemochen.crossplane.model.Directive;
import io.github.vemochen.crossplane.model.Payload;
import io.github.vemochen.crossplane.parser.ParseOptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class NgxBuilderTest {

    @Test
    void buildPreservesInlineAndBlockComments() throws Exception {
        String input =
                "events {\n" +
                "    worker_connections 1024;\n" +
                "}\n" +
                "#comment\n" +
                "http {\n" +
                "    server {\n" +
                "        listen 127.0.0.1:8080; #listen\n" +
                "        server_name default_server;\n" +
                "        location / { ## this is brace\n" +
                "            # location /\n" +
                "            return 200 \"foo bar baz\";\n" +
                "        }\n" +
                "    }\n" +
                "}\n";

        Payload payload = Crossplane.parseString(input, ParseOptions.singleFileWithComments());
        String built = Crossplane.build(payload.primaryConfig());
        assertEquals(input.trim(), built);
    }

    @Test
    void buildHandlesUnicodeQuotesAndIfBlocks() throws Exception {
        String input =
                "http {\n" +
                "    server {\n" +
                "        add_header Set-Cookie \"Path=/; HttpOnly; Secure; SameSite=Lax\";\n" +
                "        location / {\n" +
                "            if ($http_cookie ~ \"webVideoCtrlProxy=(.+)\") {\n" +
                "                proxy_pass http://$cookie_webVideoCtrlProxy;\n" +
                "                break;\n" +
                "            }\n" +
                "            return 200 \"中文测试 русский текст\";\n" +
                "        }\n" +
                "    }\n" +
                "}\n";

        Payload first = Crossplane.parseString(input, ParseOptions.singleFileWithComments());
        String built = Crossplane.build(first.primaryConfig());
        assertTrue(built.contains("if ($http_cookie ~ webVideoCtrlProxy=(.+)) {"));
        assertTrue(built.contains("break;"));
        assertTrue(built.contains("\"中文测试 русский текст\""));

        Payload second = Crossplane.parseString(built, ParseOptions.singleFileWithComments());
        assertTrue(second.isOk());
        assertEquals(first.primaryConfig().getParsed().size(), second.primaryConfig().getParsed().size());
        assertTrue(first.primaryConfig().getParsed().get(0).equalsIgnoringLine(second.primaryConfig().getParsed().get(0)));
    }

    @Test
    void buildSupportsTabsCrlfAndBuildFiles(@TempDir Path tempDir) throws Exception {
        Config cfg = new Config("sub/nginx.conf");
        cfg.setParsed(Collections.singletonList(
                Directive.block("events", Collections.emptyList(), Collections.singletonList(
                        Directive.of("worker_connections", "1024")
                ))
        ));

        String tabbed = NgxBuilder.build(cfg, BuildOptions.defaults().tabs(true).lineEnding("\r\n"));
        assertEquals("events {\r\n\tworker_connections 1024;\r\n}", tabbed);

        Payload payload = new Payload(Payload.STATUS_OK, Collections.emptyList(), Collections.singletonList(cfg));
        Crossplane.buildFiles(payload, tempDir, BuildOptions.defaults());

        Path outFile = tempDir.resolve("sub/nginx.conf");
        assertTrue(Files.exists(outFile));
        String content = new String(Files.readAllBytes(outFile), StandardCharsets.UTF_8);
        assertEquals("events {\n    worker_connections 1024;\n}\n", content);
    }

    @Test
    void enquoteHandlesEmptyStringsQuotesAndSpecialChars() {
        assertEquals("\"\"", NgxBuilder.enquote(""));
        assertEquals("simple", NgxBuilder.enquote("simple"));
        assertEquals("\"foo bar\"", NgxBuilder.enquote("foo bar"));
        assertEquals("'say \"hi\"'", NgxBuilder.enquote("say \"hi\""));
        assertEquals("'a\" \\'b\\''", NgxBuilder.enquote("a\" 'b'"));
        assertEquals("\"^(.*)//+(.*)$\"", NgxBuilder.enquote("^(.*)//+(.*)$"));
        assertEquals("http://$host:$server_port", NgxBuilder.enquote("http://$host:$server_port"));
        assertEquals("\"${var}\"", NgxBuilder.enquote("${var}"));
        assertEquals("\"#ok\"", NgxBuilder.enquote("#ok"));
        assertEquals("\"#\"", NgxBuilder.enquote("#"));
        assertEquals("a#b", NgxBuilder.enquote("a#b"));
    }

    @Test
    void hashPrefixedArgumentsAreQuotedWithoutAffectingComments() throws Exception {
        String input =
                "# real top comment\n" +
                "http {\n" +
                "    map $uri $flag {\n" +
                "        '' close;\n" +
                "        '#hashkey' 1;\n" +
                "    }\n" +
                "    server {\n" +
                "        ssl_certificate \"cat.cert\";\n" +
                "        location /health {\n" +
                "            return 200 '#ok'; # inline comment\n" +
                "        }\n" +
                "    }\n" +
                "}\n";

        Payload first = Crossplane.parseString(input, ParseOptions.singleFileWithComments());
        assertTrue(first.isOk());

        // Default canonical build must quote #ok and #hashkey so NGINX does not treat them as comments
        String canonical = Crossplane.build(first.primaryConfig());
        assertTrue(canonical.contains("# real top comment"));
        assertTrue(canonical.contains("return 200 \"#ok\"; # inline comment"));
        assertTrue(canonical.contains("\"#hashkey\" 1;"));

        Payload reparsedCanonical = Crossplane.parseString(canonical, ParseOptions.singleFileWithComments());
        assertTrue(reparsedCanonical.isOk());
        assertEquals(first.primaryConfig().getParsed().size(), reparsedCanonical.primaryConfig().getParsed().size());
        for (int i = 0; i < first.primaryConfig().getParsed().size(); i++) {
            assertTrue(first.primaryConfig().getParsed().get(i)
                    .equalsIgnoringLine(reparsedCanonical.primaryConfig().getParsed().get(i)));
        }

        // Preserve-original-quotes mode keeps original quote styles ('#ok', '', "cat.cert")
        String preserved = Crossplane.build(first.primaryConfig(),
                BuildOptions.defaults().preserveOriginalQuotes(true));
        assertTrue(preserved.contains("# real top comment"));
        assertTrue(preserved.contains("'' close;"));
        assertTrue(preserved.contains("'#hashkey' 1;"));
        assertTrue(preserved.contains("ssl_certificate \"cat.cert\";"));
        assertTrue(preserved.contains("return 200 '#ok'; # inline comment"));

        Payload reparsedPreserved = Crossplane.parseString(preserved, ParseOptions.singleFileWithComments());
        assertTrue(reparsedPreserved.isOk());
        for (int i = 0; i < first.primaryConfig().getParsed().size(); i++) {
            assertTrue(first.primaryConfig().getParsed().get(i)
                    .equalsIgnoringLine(reparsedPreserved.primaryConfig().getParsed().get(i)));
        }

        // Programmatically constructed comment + hash arg work cleanly together
        Config synthetic = new Config("synthetic.conf");
        synthetic.setParsed(Arrays.asList(
                Directive.comment(" synthetic comment"),
                Directive.block("http", Collections.emptyList(), Collections.singletonList(
                        Directive.block("server", Collections.emptyList(), Collections.singletonList(
                                Directive.of("return", "200", "#ok")
                        ))
                ))
        ));
        String syntheticText = Crossplane.build(synthetic);
        assertTrue(syntheticText.startsWith("# synthetic comment\n"));
        assertTrue(syntheticText.contains("return 200 \"#ok\";"));
        assertTrue(Crossplane.parseString(syntheticText, ParseOptions.singleFileWithComments()).isOk());
    }
}
