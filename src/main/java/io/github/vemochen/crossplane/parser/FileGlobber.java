/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.parser;

import java.io.IOException;
import java.util.List;

/**
 * Strategy for expanding glob patterns in {@code include} directives.
 */
@FunctionalInterface
public interface FileGlobber {

    List<String> glob(String pattern) throws IOException;
}
