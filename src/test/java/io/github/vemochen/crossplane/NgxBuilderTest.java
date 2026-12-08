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
    }
}
