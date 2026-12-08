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
 * Error aggregated at the {@link Payload} level.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PayloadError {

    private String file;
    private Integer line;
    private String error;
    private Object callback;
    private transient Throwable cause;

    public PayloadError(String file, Integer line, String error) {
        this(file, line, error, null, null);
    }
}
