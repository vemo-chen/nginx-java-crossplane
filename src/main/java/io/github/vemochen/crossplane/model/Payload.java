/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Top-level result returned by parsing an NGINX configuration (potentially spanning included files).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Payload {

    public static final String STATUS_OK = "ok";
    public static final String STATUS_FAILED = "failed";

    private String status = STATUS_OK;
    private List<PayloadError> errors = new ArrayList<>();
    private List<Config> config = new ArrayList<>();

    public boolean isOk() {
        return STATUS_OK.equals(status);
    }

    /**
     * Returns the primary (root) config, or {@code null} if empty.
     */
    public Config primaryConfig() {
        return (config == null || config.isEmpty()) ? null : config.get(0);
    }

    /**
     * Returns a new Payload where all {@code include} directives have been expanded inline
     * into a single {@link Config}.
     */
    public Payload combined() {
        if (config == null || config.isEmpty()) {
            return this;
        }
        String combinedStatus = (status == null || status.isEmpty()) ? STATUS_OK : status;
        List<PayloadError> combinedErrors = errors != null ? new ArrayList<>(errors) : new ArrayList<>();

        Config combinedConfig = new Config(config.get(0).getFile());
        combinedConfig.setStatus(STATUS_OK);
        combinedConfig.setErrors(new ArrayList<>());

        for (Config c : config) {
            if (c.getErrors() != null) {
                combinedConfig.getErrors().addAll(c.getErrors());
            }
            if (Config.STATUS_FAILED.equals(c.getStatus())) {
                combinedConfig.setStatus(Config.STATUS_FAILED);
            }
        }

        List<Directive> expanded = new ArrayList<>();
        performIncludes(combinedConfig.getFile(), config.get(0).getParsed(), expanded);
        combinedConfig.setParsed(expanded);

        return new Payload(combinedStatus, combinedErrors, new ArrayList<>(Collections.singletonList(combinedConfig)));
    }

    private void performIncludes(String fromFile, List<Directive> block, List<Directive> out) {
        if (block == null) {
            return;
        }
        for (Directive d : block) {
            Directive copy = d.deepCopy();
            if (copy.isBlock()) {
                List<Directive> expandedBlock = new ArrayList<>();
                performIncludes(fromFile, d.getBlock(), expandedBlock);
                copy.setBlock(expandedBlock);
            }
            if (!copy.isInclude()) {
                out.add(copy);
                continue;
            }
            for (Integer idx : copy.getIncludes()) {
                if (idx == null || idx < 0 || idx >= config.size()) {
                    throw new CrossplaneParseException(
                            "include config with index: " + idx,
                            fromFile,
                            copy.getLine(),
                            copy.toSummaryString(),
                            null);
                }
                Config includedCfg = config.get(idx);
                performIncludes(includedCfg.getFile(), includedCfg.getParsed(), out);
            }
        }
    }
}
