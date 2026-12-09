/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.json;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.github.vemochen.crossplane.model.Config;
import io.github.vemochen.crossplane.model.ConfigError;
import io.github.vemochen.crossplane.model.Directive;
import io.github.vemochen.crossplane.model.Payload;
import io.github.vemochen.crossplane.model.PayloadError;

import java.util.List;

/**
 * Optional Jackson-based JSON serializer/deserializer compatible with the official
 * NGINX {@code crossplane} JSON schema.
 * <p>
 * Requires {@code com.fasterxml.jackson.core:jackson-databind} on the classpath.
 * Core model classes remain completely dependency-free via Jackson MixIns.
 */
public final class CrossplaneJson {

    private static final ObjectMapper MAPPER = createObjectMapper();

    private CrossplaneJson() {
    }

    /**
     * Creates an {@link ObjectMapper} configured with NGINX crossplane JSON schema conventions.
     */
    public static ObjectMapper createObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        mapper.addMixIn(Payload.class, PayloadMixIn.class);
        mapper.addMixIn(PayloadError.class, PayloadErrorMixIn.class);
        mapper.addMixIn(Config.class, ConfigMixIn.class);
        mapper.addMixIn(ConfigError.class, ConfigErrorMixIn.class);
        mapper.addMixIn(Directive.class, DirectiveMixIn.class);
        return mapper;
    }

    public static String toJson(Payload payload) throws JsonProcessingException {
        return MAPPER.writeValueAsString(payload);
    }

    public static String toPrettyJson(Payload payload) throws JsonProcessingException {
        return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(payload);
    }

    public static Payload fromJson(String json) throws JsonProcessingException {
        return MAPPER.readValue(json, Payload.class);
    }

    public static String toJson(Config config) throws JsonProcessingException {
        return MAPPER.writeValueAsString(config);
    }

    public static Config configFromJson(String json) throws JsonProcessingException {
        return MAPPER.readValue(json, Config.class);
    }

    public static String toPrettyJson(Object value) throws JsonProcessingException {
        return MAPPER.copy()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .writeValueAsString(value);
    }

    @JsonAutoDetect(
            fieldVisibility = JsonAutoDetect.Visibility.NONE,
            getterVisibility = JsonAutoDetect.Visibility.PUBLIC_ONLY,
            isGetterVisibility = JsonAutoDetect.Visibility.NONE,
            setterVisibility = JsonAutoDetect.Visibility.PUBLIC_ONLY
    )
    private abstract static class PayloadMixIn {
    }

    private abstract static class PayloadErrorMixIn {
        @JsonInclude(JsonInclude.Include.NON_NULL)
        abstract Object getCallback();

        @JsonIgnore
        abstract Throwable getCause();
    }

    @JsonAutoDetect(
            fieldVisibility = JsonAutoDetect.Visibility.NONE,
            getterVisibility = JsonAutoDetect.Visibility.PUBLIC_ONLY,
            isGetterVisibility = JsonAutoDetect.Visibility.NONE,
            setterVisibility = JsonAutoDetect.Visibility.PUBLIC_ONLY
    )
    private abstract static class ConfigMixIn {
    }

    private abstract static class ConfigErrorMixIn {
        @JsonIgnore
        abstract Throwable getCause();
    }

    @JsonAutoDetect(
            fieldVisibility = JsonAutoDetect.Visibility.NONE,
            getterVisibility = JsonAutoDetect.Visibility.PUBLIC_ONLY,
            isGetterVisibility = JsonAutoDetect.Visibility.NONE,
            setterVisibility = JsonAutoDetect.Visibility.PUBLIC_ONLY
    )
    private abstract static class DirectiveMixIn {
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        abstract String getFile();

        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        abstract List<Integer> getIncludes();

        @JsonInclude(JsonInclude.Include.NON_NULL)
        abstract List<Directive> getBlock();

        @JsonInclude(JsonInclude.Include.NON_NULL)
        abstract String getComment();

        @JsonProperty("mapBlockParameter")
        @JsonInclude(JsonInclude.Include.NON_DEFAULT)
        abstract boolean isMapBlockParameter();

        @JsonIgnore
        abstract char getDirectiveQuoteChar();

        @JsonIgnore
        abstract List<Character> getArgQuoteChars();
    }
}
