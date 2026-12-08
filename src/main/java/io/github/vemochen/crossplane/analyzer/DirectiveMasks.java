/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.analyzer;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Built-in directive bitmask registries loaded from classpath resources.
 */
public final class DirectiveMasks {

    private static final String RESOURCE_PREFIX = "/crossplane/directives/";

    private static volatile Map<String, long[]> ossLatest;
    private static volatile Map<String, long[]> lua;
    private static volatile Map<String, long[]> headersMore;
    private static volatile Map<String, long[]> njs;
    private static volatile Map<String, long[]> otel;
    private static volatile Map<String, long[]> geoip2;
    private static volatile Map<String, long[]> defaultMap;
    private static volatile Map<String, long[]> allOpenSourceMap;

    private DirectiveMasks() {
    }

    /**
     * NGINX OSS latest directive definitions.
     */
    public static DirectiveMatcher ossLatest() {
        Map<String, long[]> map = getOssLatestMap();
        return map::get;
    }

    /**
     * OpenResty {@code ngx_http_lua_module} directive definitions.
     */
    public static DirectiveMatcher lua() {
        Map<String, long[]> map = getLuaMap();
        return map::get;
    }

    /**
     * {@code headers-more-nginx-module} directive definitions.
     */
    public static DirectiveMatcher headersMore() {
        Map<String, long[]> map = getHeadersMoreMap();
        return map::get;
    }

    /**
     * NGINX JavaScript ({@code njs}) directive definitions.
     */
    public static DirectiveMatcher njs() {
        Map<String, long[]> map = getNjsMap();
        return map::get;
    }

    /**
     * NGINX OpenTelemetry ({@code ngx_otel_module}) directive definitions.
     */
    public static DirectiveMatcher otel() {
        Map<String, long[]> map = getOtelMap();
        return map::get;
    }

    /**
     * {@code ngx_http_geoip2_module} directive definitions.
     */
    public static DirectiveMatcher geoip2() {
        Map<String, long[]> map = getGeoip2Map();
        return map::get;
    }

    /**
     * Default matcher combining NGINX OSS latest, njs, and OpenTelemetry directives.
     */
    public static DirectiveMatcher defaultMatcher() {
        if (defaultMap == null) {
            synchronized (DirectiveMasks.class) {
                if (defaultMap == null) {
                    defaultMap = union(getOssLatestMap(), getNjsMap(), getOtelMap());
                }
            }
        }
        Map<String, long[]> map = defaultMap;
        return map::get;
    }

    /**
     * Combined matcher including all bundled open-source modules (OSS, Lua, HeadersMore, NJS, OTel, GeoIP2).
     */
    public static DirectiveMatcher allOpenSource() {
        if (allOpenSourceMap == null) {
            synchronized (DirectiveMasks.class) {
                if (allOpenSourceMap == null) {
                    allOpenSourceMap = union(
                            getOssLatestMap(),
                            getLuaMap(),
                            getHeadersMoreMap(),
                            getNjsMap(),
                            getOtelMap(),
                            getGeoip2Map());
                }
            }
        }
        Map<String, long[]> map = allOpenSourceMap;
        return map::get;
    }

    /**
     * Creates a {@link DirectiveMatcher} backed by a custom map.
     */
    public static DirectiveMatcher fromMap(Map<String, long[]> customMasks) {
        Map<String, long[]> copy = new HashMap<>(customMasks);
        return copy::get;
    }

    private static Map<String, long[]> getOssLatestMap() {
        if (ossLatest == null) {
            synchronized (DirectiveMasks.class) {
                if (ossLatest == null) {
                    ossLatest = loadResource("oss-latest.masks");
                }
            }
        }
        return ossLatest;
    }

    private static Map<String, long[]> getLuaMap() {
        if (lua == null) {
            synchronized (DirectiveMasks.class) {
                if (lua == null) {
                    lua = loadResource("lua.masks");
                }
            }
        }
        return lua;
    }

    private static Map<String, long[]> getHeadersMoreMap() {
        if (headersMore == null) {
            synchronized (DirectiveMasks.class) {
                if (headersMore == null) {
                    headersMore = loadResource("headers-more.masks");
                }
            }
        }
        return headersMore;
    }

    private static Map<String, long[]> getNjsMap() {
        if (njs == null) {
            synchronized (DirectiveMasks.class) {
                if (njs == null) {
                    njs = loadResource("njs.masks");
                }
            }
        }
        return njs;
    }

    private static Map<String, long[]> getOtelMap() {
        if (otel == null) {
            synchronized (DirectiveMasks.class) {
                if (otel == null) {
                    otel = loadResource("otel.masks");
                }
            }
        }
        return otel;
    }

    private static Map<String, long[]> getGeoip2Map() {
        if (geoip2 == null) {
            synchronized (DirectiveMasks.class) {
                if (geoip2 == null) {
                    geoip2 = loadResource("geoip2.masks");
                }
            }
        }
        return geoip2;
    }

    @SafeVarargs
    private static Map<String, long[]> union(Map<String, long[]>... maps) {
        Map<String, long[]> merged = new HashMap<>();
        for (Map<String, long[]> m : maps) {
            merged.putAll(m);
        }
        return Collections.unmodifiableMap(merged);
    }

    private static Map<String, long[]> loadResource(String fileName) {
        String path = RESOURCE_PREFIX + fileName;
        InputStream in = DirectiveMasks.class.getResourceAsStream(path);
        if (in == null) {
            throw new IllegalStateException("Missing directive mask resource: " + path);
        }
        Map<String, long[]> map = new HashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                int eq = trimmed.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String directive = trimmed.substring(0, eq).trim();
                String[] parts = trimmed.substring(eq + 1).split(",");
                long[] masks = new long[parts.length];
                for (int i = 0; i < parts.length; i++) {
                    String hex = parts[i].trim();
                    if (hex.startsWith("0x") || hex.startsWith("0X")) {
                        masks[i] = Long.parseUnsignedLong(hex.substring(2), 16);
                    } else {
                        masks[i] = Long.parseUnsignedLong(hex);
                    }
                }
                map.put(directive, masks);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load directive mask resource: " + path, e);
        }
        return Collections.unmodifiableMap(map);
    }
}
