/*
 * Copyright (c) 2026 vemo-chen
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane;

import io.github.vemochen.crossplane.json.CrossplaneJson;
import io.github.vemochen.crossplane.model.Payload;
import io.github.vemochen.crossplane.parser.ParseOptions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CrossplaneJsonTest {

    @Test
    void roundTripsOfficialCrossplaneJsonSchema() throws Exception {
        String conf =
                "# header comment\n" +
                "worker_processes auto;\n" +
                "http {\n" +
                "    map $http_upgrade $connection_upgrade {\n" +
                "        default upgrade;\n" +
                "        '' close;\n" +
                "    }\n" +
                "    server {\n" +
                "        listen 8080;\n" +
                "        location / {\n" +
                "            return 200 \"ok\";\n" +
                "        }\n" +
                "    }\n" +
                "}\n";

        Payload original = Crossplane.parseString(conf, ParseOptions.singleFileWithComments());
        String json = CrossplaneJson.toPrettyJson(original);

        assertTrue(json.contains("\"status\" : \"ok\""));
        assertTrue(json.contains("\"directive\" : \"#\""));
        assertTrue(json.contains("\"comment\" : \" header comment\""));
        assertTrue(json.contains("\"mapBlockParameter\" : true"));

        Payload restored = CrossplaneJson.fromJson(json);
        assertEquals(original, restored);
        assertEquals(Crossplane.build(original.primaryConfig()), Crossplane.build(restored.primaryConfig()));
    }
}
