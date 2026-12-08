/*
 * Copyright (c) 2026 vemo-chen
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane;

import io.github.vemochen.crossplane.analyzer.DirectiveMasks;
import io.github.vemochen.crossplane.model.CrossplaneParseException;
import io.github.vemochen.crossplane.model.Payload;
import io.github.vemochen.crossplane.parser.ParseOptions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DirectiveAnalyzerTest {

    @Test
    void validatesFlagValuesAndArgCounts() {
        assertThrows(CrossplaneParseException.class, () ->
                Crossplane.parseString("http { gzip maybe; }", ParseOptions.singleFileWithComments()));

        assertThrows(CrossplaneParseException.class, () ->
                Crossplane.parseString("http { server { listen; } }", ParseOptions.singleFileWithComments()));

        assertThrows(CrossplaneParseException.class, () ->
                Crossplane.parseString("http { server { if $a { break; } } }", ParseOptions.singleFileWithComments()));
    }

    @Test
    void validatesUnknownDirectivesInStrictMode() {
        assertThrows(CrossplaneParseException.class, () ->
                Crossplane.parseString("http { my_custom_directive 123; }",
                        ParseOptions.singleFileWithComments().errorOnUnknownDirectives(true)));
    }

    @Test
    void allowsThirdPartyModulesWhenRegistered() throws Exception {
        String conf =
                "http {\n" +
                "    server {\n" +
                "        more_set_headers \"Server: custom\";\n" +
                "    }\n" +
                "}\n";

        Payload payload = Crossplane.parseString(conf, ParseOptions.singleFileWithComments()
                .errorOnUnknownDirectives(true)
                .addDirectiveSource(DirectiveMasks.allOpenSource()));
        assertTrue(payload.isOk());
    }

    @Test
    void validatesMapBodySpecialAndDefaultParameters() throws Exception {
        String validMap =
                "http {\n" +
                "    map $uri $target {\n" +
                "        volatile;\n" +
                "        hostnames;\n" +
                "        default 0;\n" +
                "        '' 1;\n" +
                "    }\n" +
                "}\n";
        assertTrue(Crossplane.parseString(validMap, ParseOptions.singleFileWithComments()).isOk());

        String invalidMap =
                "http {\n" +
                "    map $uri $target {\n" +
                "        only_one_token;\n" +
                "    }\n" +
                "}\n";
        assertThrows(CrossplaneParseException.class, () ->
                Crossplane.parseString(invalidMap, ParseOptions.singleFileWithComments()));
    }
}
