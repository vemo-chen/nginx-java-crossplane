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
import java.util.List;

/**
 * Parsed representation of a single NGINX configuration file.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Config {

    public static final String STATUS_OK = "ok";
    public static final String STATUS_FAILED = "failed";

    private String file;
    private String status = STATUS_OK;
    private List<ConfigError> errors = new ArrayList<>();
    private List<Directive> parsed = new ArrayList<>();

    public Config(String file) {
        this.file = file;
    }

    public boolean isOk() {
        return STATUS_OK.equals(status);
    }
}
