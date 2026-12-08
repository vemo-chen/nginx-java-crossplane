/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.builder;

import io.github.vemochen.crossplane.model.Directive;

/**
 * Extension point for rendering custom NGINX directives (such as {@code *_by_lua_block}).
 */
@FunctionalInterface
public interface ExternalBuilder {

    /**
     * Renders the directive without leading indentation or trailing newline.
     * Implementations must not mutate {@code directive}.
     */
    String build(Directive directive);
}
