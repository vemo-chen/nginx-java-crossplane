/*
 * Copyright (c) 2026 vemo-chen
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane;

import io.github.vemochen.crossplane.builder.BuildOptions;
import io.github.vemochen.crossplane.model.Directive;
import io.github.vemochen.crossplane.model.Payload;
import io.github.vemochen.crossplane.parser.ParseOptions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LuaExtensionTest {

    @Test
    void parseAndBuildContentByLuaBlockAndSetByLuaBlock() throws Exception {
        String conf =
                "http {\n" +
                "    server {\n" +
                "        listen 8080;\n" +
                "        location /lua {\n" +
                "            set_by_lua_block $res {\n" +
                "                local t = { a = \"hello {world}\" }\n" +
                "                return t.a\n" +
                "            }\n" +
                "            content_by_lua_block {\n" +
                "                ngx.say(\"ok: \" .. ngx.var.res)\n" +
                "            }\n" +
                "        }\n" +
                "    }\n" +
                "}\n";

        ParseOptions parseOpts = ParseOptions.singleFileWithComments().withLua();
        BuildOptions buildOpts = BuildOptions.withLuaSupport();

        Payload payload = Crossplane.parseString(conf, parseOpts);
        assertTrue(payload.isOk());

        Directive loc = payload.primaryConfig().getParsed().get(0).getBlock().get(0).getBlock().get(1);
        Directive setLua = loc.getBlock().get(0);
        assertEquals("set_by_lua_block", setLua.getDirective());
        assertEquals(2, setLua.getArgs().size());
        assertEquals("$res", setLua.getArgs().get(0));
        assertTrue(setLua.getArgs().get(1).contains("hello {world}"));

        Directive contentLua = loc.getBlock().get(1);
        assertEquals("content_by_lua_block", contentLua.getDirective());
        assertEquals(1, contentLua.getArgs().size());
        assertTrue(contentLua.getArgs().get(0).contains("ngx.say"));

        String rebuilt = Crossplane.build(payload.primaryConfig(), buildOpts);
        Payload reparsed = Crossplane.parseString(rebuilt, parseOpts);
        assertTrue(reparsed.isOk());
        assertTrue(payload.primaryConfig().getParsed().get(0)
                .equalsIgnoringLine(reparsed.primaryConfig().getParsed().get(0)));
    }
}
