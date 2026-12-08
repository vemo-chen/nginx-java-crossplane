/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Error associated with a specific {@link Config} file.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ConfigError {

    private Integer line;
    private String error;
    private transient Throwable cause;

    public ConfigError(Integer line, String error) {
        this(line, error, null);
    }
}
