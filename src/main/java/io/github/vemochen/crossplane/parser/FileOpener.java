/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.parser;

import java.io.IOException;
import java.io.Reader;

/**
 * Strategy for opening NGINX configuration files (allows virtual or in-memory filesystems).
 */
@FunctionalInterface
public interface FileOpener {

    Reader open(String path) throws IOException;
}
