/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.analyzer;

/**
 * Bitmask constants describing NGINX directive argument arity and allowed block contexts.
 * Stored as {@code long} to accommodate bit 32 ({@link #NGX_HTTP_OIDC_CONF}).
 */
public final class DirectiveBitmasks {

    private DirectiveBitmasks() {
    }

    // Argument style masks
    public static final long NGX_CONF_NOARGS = 0x00000001L;
    public static final long NGX_CONF_TAKE1  = 0x00000002L;
    public static final long NGX_CONF_TAKE2  = 0x00000004L;
    public static final long NGX_CONF_TAKE3  = 0x00000008L;
    public static final long NGX_CONF_TAKE4  = 0x00000010L;
    public static final long NGX_CONF_TAKE5  = 0x00000020L;
    public static final long NGX_CONF_TAKE6  = 0x00000040L;
    public static final long NGX_CONF_TAKE7  = 0x00000080L;
    public static final long NGX_CONF_BLOCK  = 0x00000100L;
    public static final long NGX_CONF_EXPR   = 0x00000200L;
    public static final long NGX_CONF_FLAG   = 0x00000400L;
    public static final long NGX_CONF_ANY    = 0x00000800L;
    public static final long NGX_CONF_1MORE  = 0x00001000L;
    public static final long NGX_CONF_2MORE  = 0x00002000L;

    // Helpful argument aliases
    public static final long NGX_CONF_TAKE12   = NGX_CONF_TAKE1 | NGX_CONF_TAKE2;
    public static final long NGX_CONF_TAKE13   = NGX_CONF_TAKE1 | NGX_CONF_TAKE3;
    public static final long NGX_CONF_TAKE23   = NGX_CONF_TAKE2 | NGX_CONF_TAKE3;
    public static final long NGX_CONF_TAKE34   = NGX_CONF_TAKE3 | NGX_CONF_TAKE4;
    public static final long NGX_CONF_TAKE123  = NGX_CONF_TAKE12 | NGX_CONF_TAKE3;
    public static final long NGX_CONF_TAKE1234 = NGX_CONF_TAKE123 | NGX_CONF_TAKE4;

    // Context location masks
    public static final long NGX_DIRECT_CONF      = 0x000010000L;
    public static final long NGX_MGMT_MAIN_CONF   = 0x000020000L;
    public static final long NGX_MAIN_CONF        = 0x000040000L;
    public static final long NGX_EVENT_CONF       = 0x000080000L;
    public static final long NGX_MAIL_MAIN_CONF   = 0x000100000L;
    public static final long NGX_MAIL_SRV_CONF    = 0x000200000L;
    public static final long NGX_STREAM_MAIN_CONF = 0x000400000L;
    public static final long NGX_STREAM_SRV_CONF  = 0x000800000L;
    public static final long NGX_STREAM_UPS_CONF  = 0x001000000L;
    public static final long NGX_HTTP_MAIN_CONF   = 0x002000000L;
    public static final long NGX_HTTP_SRV_CONF    = 0x004000000L;
    public static final long NGX_HTTP_LOC_CONF    = 0x008000000L;
    public static final long NGX_HTTP_UPS_CONF    = 0x010000000L;
    public static final long NGX_HTTP_SIF_CONF    = 0x020000000L;
    public static final long NGX_HTTP_LIF_CONF    = 0x040000000L;
    public static final long NGX_HTTP_LMT_CONF    = 0x080000000L;
    public static final long NGX_HTTP_OIDC_CONF   = 0x100000000L;

    public static final long NGX_ANY_CONF =
            NGX_MAIN_CONF | NGX_EVENT_CONF | NGX_MAIL_MAIN_CONF | NGX_MAIL_SRV_CONF
                    | NGX_STREAM_MAIN_CONF | NGX_STREAM_SRV_CONF | NGX_STREAM_UPS_CONF
                    | NGX_HTTP_MAIN_CONF | NGX_HTTP_SRV_CONF | NGX_HTTP_LOC_CONF | NGX_HTTP_UPS_CONF
                    | NGX_HTTP_SIF_CONF | NGX_HTTP_LIF_CONF | NGX_HTTP_LMT_CONF;
}
