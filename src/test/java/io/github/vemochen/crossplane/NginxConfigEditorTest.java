/*
 * Copyright (c) 2026 vemo-chen
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane;

import io.github.vemochen.crossplane.editor.NginxConfigEditor;
import io.github.vemochen.crossplane.model.Directive;
import io.github.vemochen.crossplane.model.Payload;
import io.github.vemochen.crossplane.parser.ParseOptions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.*;

class NginxConfigEditorTest {

    @Test
    void extractsListenPortsAcrossFormats() {
        assertEquals(OptionalInt.of(10000), NginxConfigEditor.extractListenPort(Directive.of("listen", "10000")));
        assertEquals(OptionalInt.of(11000), NginxConfigEditor.extractListenPort(Directive.of("listen", "11000", "ssl", "http2")));
        assertEquals(OptionalInt.of(8080), NginxConfigEditor.extractListenPort(Directive.of("listen", "127.0.0.1:8080", "default_server")));
        assertEquals(OptionalInt.of(11000), NginxConfigEditor.extractListenPort(Directive.of("listen", "[::]:11000", "ssl", "http2")));
        assertFalse(NginxConfigEditor.extractListenPort(Directive.of("listen", "unix:/var/run/nginx.sock")).isPresent());
    }

    @Test
    void findsServersByPortAndUpsertsLocationsIdempotently() throws Exception {
        String conf =
                "http {\n" +
                "    server {\n" +
                "        listen 11000 ssl http2;\n" +
                "        listen [::]:11000 ssl http2;\n" +
                "        location / { root html; }\n" +
                "        error_page 500 /50x.html;\n" +
                "    }\n" +
                "    server {\n" +
                "        listen 10000;\n" +
                "        location ^~ /API/mas/ota/ {\n" +
                "            proxy_pass http://127.0.0.1:9999/old/;\n" +
                "        }\n" +
                "    }\n" +
                "    server {\n" +
                "        listen 10010;\n" +
                "        location / { root internal; }\n" +
                "    }\n" +
                "}\n";

        Payload payload = Crossplane.parseString(conf, ParseOptions.singleFileWithComments());
        NginxConfigEditor editor = Crossplane.editor(payload);

        List<Directive> targets = editor.findHttpServersByPorts(10000, 11000, 10001);
        assertEquals(2, targets.size());

        String otaPatch =
                "location ^~ /API/mas/ota/ {\n" +
                "    proxy_pass http://127.0.0.1:10050/api/v1/ota/;\n" +
                "    client_max_body_size 33m;\n" +
                "}\n";

        boolean replacedFirst = NginxConfigEditor.upsertLocationSnippet(targets.get(0), otaPatch);
        boolean replacedSecond = NginxConfigEditor.upsertLocationSnippet(targets.get(1), otaPatch);
        assertFalse(replacedFirst); // inserted into 11000
        assertTrue(replacedSecond); // replaced in 10000

        String once = editor.build();

        // Running again must replace in both and produce identical output
        assertTrue(NginxConfigEditor.upsertLocationSnippet(targets.get(0), otaPatch));
        assertTrue(NginxConfigEditor.upsertLocationSnippet(targets.get(1), otaPatch));
        assertEquals(once, editor.build());

        // Server 10010 must remain untouched
        Directive server10010 = editor.findHttpServersByPorts(10010).get(0);
        assertFalse(NginxConfigEditor.findLocationByPath(server10010, "/API/mas/ota/").isPresent());

        // Directive update & removal helpers
        NginxConfigEditor.setDirective(server10010, "client_max_body_size", "64m");
        assertEquals(1, NginxConfigEditor.removeDirectives(server10010, "client_max_body_size"));
        assertEquals(1, NginxConfigEditor.removeLocation(targets.get(0), "^~", "/API/mas/ota/"));
    }

    @Test
    void fineGrainedCandidateSelectionAssertionsAndTargetedMutation() throws Exception {
        String conf =
                "http {\n" +
                "    server {\n" +
                "        listen 10000;\n" +
                "        location ^~ /API/mas/ota/ {\n" +
                "            proxy_pass http://127.0.0.1:10050/api/v1/ota/;\n" +
                "            proxy_read_timeout 999s;\n" +
                "            proxy_set_header Host $host;\n" +
                "            proxy_set_header X-Real-IP $remote_addr;\n" +
                "            proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;\n" +
                "        }\n" +
                "    }\n" +
                "}\n";

        Payload payload = Crossplane.parseString(conf, ParseOptions.singleFileWithComments());
        NginxConfigEditor editor = Crossplane.editor(payload);
        Directive server = NginxConfigEditor.requireSingle(
                editor.findHttpServersByPorts(10000), "frontend server 10000");
        Directive otaLoc = NginxConfigEditor.findLocation(server, "^~", "/API/mas/ota/")
                .orElseThrow(AssertionError::new);

        // 1. Modify only proxy_pass while preserving custom site timeout and all headers
        Directive proxyPass = NginxConfigEditor.requireSingle(
                NginxConfigEditor.findDirectives(otaLoc, "proxy_pass"), "proxy_pass in /API/mas/ota/");
        NginxConfigEditor.setArgs(proxyPass, "http://mas-upgrade:10050/api/v1/ota/");

        // 2. Upsert only proxy_set_header Host without affecting X-Real-IP / X-Forwarded-For
        assertTrue(NginxConfigEditor.upsertDirectiveByArg(
                otaLoc, "proxy_set_header", 0, "Host", "$host:$server_port"));
        assertFalse(NginxConfigEditor.upsertDirectiveByArg(
                otaLoc, "proxy_set_header", 0, "X-Forwarded-Proto", "$scheme"));

        // 3. Remove only proxy_set_header Host; other 3 proxy_set_header directives must remain
        assertEquals(1, NginxConfigEditor.removeDirectivesByArg(otaLoc, "proxy_set_header", 0, "Host"));
        List<Directive> remainingHeaders = NginxConfigEditor.findDirectives(otaLoc, "proxy_set_header");
        NginxConfigEditor.requireExact(remainingHeaders, 3, "remaining proxy_set_header directives");
        assertTrue(NginxConfigEditor.findDirectivesByArg(otaLoc, "proxy_set_header", 0, "Host").isEmpty());
        assertEquals(1, NginxConfigEditor.findDirectivesByArg(otaLoc, "proxy_set_header", 0, "X-Real-IP").size());
        assertEquals(1, NginxConfigEditor.findDirectivesByArgsPrefix(otaLoc, "proxy_set_header", "X-Forwarded-Proto").size());

        // 4. Custom site timeout must still be intact
        Directive timeout = NginxConfigEditor.requireSingle(
                NginxConfigEditor.findDirectives(otaLoc, "proxy_read_timeout"), "proxy_read_timeout");
        assertEquals("999s", timeout.getArgs().get(0));

        // 5. Match-count assertion fails fast on mismatch
        assertThrows(IllegalStateException.class, () ->
                NginxConfigEditor.requireExact(remainingHeaders, 2, "wrong expected header count"));
        assertThrows(IllegalStateException.class, () ->
                NginxConfigEditor.requireSingle(remainingHeaders, "ambiguous header match"));
        assertThrows(IllegalStateException.class, () ->
                NginxConfigEditor.requireAtLeast(remainingHeaders, 5, "too few headers"));

        // 6. Remove a specific directive instance by reference identity
        Directive xRealIp = NginxConfigEditor.requireSingle(
                NginxConfigEditor.findDirectivesByArg(otaLoc, "proxy_set_header", 0, "X-Real-IP"),
                "X-Real-IP");
        assertTrue(NginxConfigEditor.removeDirective(otaLoc, xRealIp));
        assertEquals(2, NginxConfigEditor.findDirectives(otaLoc, "proxy_set_header").size());
    }
}
