/*
 * Copyright (c) 2026 vemo-chen
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane;

import io.github.vemochen.crossplane.model.CrossplaneParseException;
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
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NgxParserTest {

    @Test
    void parseIfWithBreakAndMapBlocks() throws Exception {
        String conf =
                "http {\n" +
                "    map $http_upgrade $connection_upgrade {\n" +
                "        default upgrade;\n" +
                "        '' close;\n" +
                "    }\n" +
                "    server {\n" +
                "        listen 11000 ssl http2;\n" +
                "        listen [::]:11000 ssl http2;\n" +
                "        location ^~ /API/mas {\n" +
                "            rewrite ^(.*)//+(.*)$ $1/$2 last;\n" +
                "            if ($request_uri ~ /API/mas/device/(.+)) {\n" +
                "                set $allUrl $1;\n" +
                "                proxy_pass http://127.0.0.1:10012/device/$allUrl;\n" +
                "                break;\n" +
                "            }\n" +
                "        }\n" +
                "    }\n" +
                "}\n";

        Payload payload = Crossplane.parseString(conf, ParseOptions.singleFileWithComments());
        assertTrue(payload.isOk());
        assertTrue(payload.getErrors().isEmpty());

        Directive http = payload.primaryConfig().getParsed().get(0);
        Directive map = http.getBlock().get(0);
        assertEquals("map", map.getDirective());
        assertEquals(2, map.getBlock().size());
        assertTrue(map.getBlock().get(1).isMapBlockParameter());
        assertEquals("", map.getBlock().get(1).getDirective());
        assertEquals(Collections.singletonList("close"), map.getBlock().get(1).getArgs());

        Directive server = http.getBlock().get(1);
        Directive location = server.getBlock().get(2);
        Directive ifBlock = location.getBlock().get(1);
        assertEquals("if", ifBlock.getDirective());
        assertEquals(Arrays.asList("$request_uri", "~", "/API/mas/device/(.+)"), ifBlock.getArgs());
        assertEquals("break", ifBlock.getBlock().get(2).getDirective());
        assertTrue(ifBlock.getBlock().get(2).getArgs().isEmpty());
    }

    @Test
    void parseIncludesWithGlobAndCombine(@TempDir Path tempDir) throws Exception {
        Path confDir = tempDir.resolve("conf.d");
        Files.createDirectories(confDir);
        Files.write(confDir.resolve("a.conf"), "server { listen 8080; }\n".getBytes(StandardCharsets.UTF_8));
        Files.write(confDir.resolve("b.conf"), "server { listen 8081; }\n".getBytes(StandardCharsets.UTF_8));

        Path mainConf = tempDir.resolve("nginx.conf");
        Files.write(mainConf, "http {\n    include conf.d/*.conf;\n}\n".getBytes(StandardCharsets.UTF_8));

        Payload separate = Crossplane.parse(mainConf, ParseOptions.defaults());
        assertTrue(separate.isOk());
        assertEquals(3, separate.getConfig().size());
        Directive includeDir = separate.primaryConfig().getParsed().get(0).getBlock().get(0);
        assertTrue(includeDir.isInclude());
        assertEquals(Arrays.asList(1, 2), includeDir.getIncludes());

        Payload combined = separate.combined();
        assertEquals(1, combined.getConfig().size());
        List<Directive> httpChildren = combined.primaryConfig().getParsed().get(0).getBlock();
        assertEquals(2, httpChildren.size());
        assertEquals("8080", httpChildren.get(0).getBlock().get(0).getArgs().get(0));
        assertEquals("8081", httpChildren.get(1).getBlock().get(0).getArgs().get(0));
    }

    @Test
    void detectsCircularIncludes(@TempDir Path tempDir) throws Exception {
        Path a = tempDir.resolve("a.conf");
        Path b = tempDir.resolve("b.conf");
        Files.write(a, "include b.conf;\n".getBytes(StandardCharsets.UTF_8));
        Files.write(b, "include a.conf;\n".getBytes(StandardCharsets.UTF_8));

        CrossplaneParseException ex = assertThrows(
                CrossplaneParseException.class,
                () -> Crossplane.parse(a, ParseOptions.defaults()));
        assertTrue(ex.getWhat().contains("include cycle"));
    }

    @Test
    void ignoresConfiguredDirectivesAndCollectsErrorsWhenNotStopping() throws Exception {
        String conf =
                "worker_processes auto;\n" +
                "events {\n" +
                "    listen 80;\n" + // invalid context
                "    worker_connections 1024;\n" +
                "}\n";

        Payload payload = Crossplane.parseString(conf, ParseOptions.defaults()
                .ignoreDirectives("worker_processes")
                .stopParsingOnError(false));
        assertFalse(payload.isOk());
        assertEquals(1, payload.getErrors().size());
        assertTrue(payload.getErrors().get(0).getError().contains("\"listen\" directive is not allowed here"));
        assertEquals(1, payload.primaryConfig().getParsed().size());
        assertEquals("events", payload.primaryConfig().getParsed().get(0).getDirective());
    }
}
