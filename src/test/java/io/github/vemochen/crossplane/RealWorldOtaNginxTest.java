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

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end test modeled after a complex multi-server production deployment with:
 * - UTF-8 comments and mixed Tab/Space indentation
 * - map block with empty-string key
 * - HTTPS + IPv6 listen directives
 * - rewrite regexes and nested if (...) blocks containing standalone break; statements
 */
class RealWorldOtaNginxTest {

    private static final String SAMPLE_PROD_CONF =
            "#user  nobody;\n" +
            "worker_processes  auto;\n" +
            "events {\n" +
            "    worker_connections  1024;\n" +
            "}\n" +
            "http {\n" +
            "    include       mime.types;\n" +
            "    default_type  application/octet-stream;\n" +
            "\tserver_tokens off;\n" +
            "    # 开启和关闭gzip模式\n" +
            "\tgzip on;\n" +
            "\tgzip_types text/plain application/javascript text/css application/json;\n" +
            "    map $http_upgrade $connection_upgrade {\n" +
            "        default upgrade;\n" +
            "        '' close;\n" +
            "    }\n" +
            "\tadd_header Set-Cookie \"Path=/; HttpOnly; Secure; SameSite=Lax\";\n" +
            "server {\n" +
            "        listen       11000 ssl http2;\n" +
            "\tlisten       [::]:11000 ssl http2;\n" +
            "        server_name  localhost;\n" +
            "        ssl_certificate \"cat.cert\";\n" +
            "        ssl_certificate_key \"cat.key\";\n" +
            "\t\tlocation ^~ /API/mas {\n" +
            "\t\t\trewrite ^(.*)//+(.*)$ $1/$2 last;\n" +
            "\t\t\t# commented old rule\n" +
            "\t\t\tif ($request_uri ~ /API/mas/device/(.+)) {\n" +
            "\t\t\t\tset $allUrl $1;\n" +
            "\t\t\t\tproxy_pass http://127.0.0.1:10012/device/$allUrl;\n" +
            "\t\t\t\tbreak;\n" +
            "\t\t\t}\n" +
            "\t\t\tif ($request_uri ~ /API/mas/(.+)) {\n" +
            "\t\t\t\tset $allUrl $1;\n" +
            "\t\t\t\tproxy_pass http://127.0.0.1:10020/$allUrl$is_args$args;\n" +
            "\t\t\t\tbreak;\n" +
            "\t\t\t}\n" +
            "\t\t}\n" +
            "\t\tlocation ~ /ISAPI|SDK/ {\n" +
            "\t\t\tif ($http_cookie ~ \"webVideoCtrlProxy=(.+)\") {\n" +
            "\t\t\t\tproxy_pass http://$cookie_webVideoCtrlProxy;\n" +
            "\t\t\t\tbreak;\n" +
            "\t\t\t}\n" +
            "\t\t}\n" +
            "        error_page   500 502 503 504  /50x.html;\n" +
            "        location = /50x.html {\n" +
            "            root   html;\n" +
            "        }\n" +
            "    }\n" +
            "server {\n" +
            "        listen       10000;\n" +
            "        server_name  localhost;\n" +
            "        location / {\n" +
            "            try_files $uri $uri/ /index.html;\n" +
            "        }\n" +
            "    }\n" +
            "server {\n" +
            "        listen       10001;\n" +
            "        server_name  localhost;\n" +
            "        location /API/ {\n" +
            "            proxy_pass http://127.0.0.1:10010/;\n" +
            "        }\n" +
            "    }\n" +
            "server {\n" +
            "        listen 10010;\n" +
            "        server_name localhost;\n" +
            "        location /api/devices/datapoints {\n" +
            "            proxy_pass http://127.0.0.1:10020/data/api/data-point;\n" +
            "        }\n" +
            "    }\n" +
            "}\n";

    @Test
    void twoRoundSemanticInvarianceAndOtaPatching() throws Exception {
        ParseOptions opts = ParseOptions.singleFileWithComments();

        // Round 1: Parse & Build
        Payload ast1 = Crossplane.parseString(SAMPLE_PROD_CONF, opts);
        assertTrue(ast1.isOk(), () -> "Unexpected parse errors: " + ast1.getErrors());
        String built1 = Crossplane.build(ast1.primaryConfig());

        // Round 2: Re-parse & Re-build (must be 100% semantically identical and formatting-idempotent)
        Payload ast2 = Crossplane.parseString(built1, opts);
        assertTrue(ast2.isOk(), () -> "Unexpected re-parse errors: " + ast2.getErrors());
        String built2 = Crossplane.build(ast2.primaryConfig());

        assertEquals(built1, built2);
        List<Directive> list1 = ast1.primaryConfig().getParsed();
        List<Directive> list2 = ast2.primaryConfig().getParsed();
        assertEquals(list1.size(), list2.size());
        for (int i = 0; i < list1.size(); i++) {
            assertTrue(list1.get(i).equalsIgnoringLine(list2.get(i)),
                    "Mismatch at top-level directive index " + i);
        }

        // Apply OTA patch to frontend servers (10000, 11000, 10001) without touching 10010
        String otaPatch =
                "location ^~ /API/mas/ota/ {\n" +
                "    proxy_pass http://127.0.0.1:10050/api/v1/ota/;\n" +
                "    client_max_body_size 33m;\n" +
                "    proxy_request_buffering off;\n" +
                "    proxy_http_version 1.1;\n" +
                "    proxy_set_header Host $host:$server_port;\n" +
                "    proxy_set_header X-Real-IP $remote_addr;\n" +
                "    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;\n" +
                "    proxy_set_header X-Forwarded-Proto $scheme;\n" +
                "}\n";

        NginxConfigEditor editor = Crossplane.editor(ast1);
        List<Directive> frontendServers = editor.findHttpServersByPorts(10000, 11000, 10001);
        assertEquals(3, frontendServers.size());

        for (Directive server : frontendServers) {
            NginxConfigEditor.upsertLocationSnippet(server, otaPatch);
        }

        String patchedText = editor.build();
        Payload reparsedPatched = Crossplane.parseString(patchedText, opts);
        assertTrue(reparsedPatched.isOk());

        // All 3 break statements inside original if blocks must still be intact
        long breakCount = Crossplane.editor(reparsedPatched).findAllByName("break").size();
        assertEquals(3, breakCount);

        // Verify 3 OTA locations exist and server 10010 is untouched
        assertEquals(3, Crossplane.editor(reparsedPatched)
                .findAll(d -> "location".equals(d.getDirective())
                        && "/API/mas/ota/".equals(NginxConfigEditor.extractLocationPath(d)))
                .size());
        Directive server10010 = Crossplane.editor(reparsedPatched).findHttpServersByPorts(10010).get(0);
        assertFalse(NginxConfigEditor.findLocationByPath(server10010, "/API/mas/ota/").isPresent());
    }
}
