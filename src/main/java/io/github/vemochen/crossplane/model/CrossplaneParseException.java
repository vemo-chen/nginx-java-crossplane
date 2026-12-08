/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.model;

import lombok.Getter;

/**
 * Exception representing a lexical, syntactic, or semantic error while parsing an NGINX configuration.
 */
@Getter
public class CrossplaneParseException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String what;
    private final String file;
    private final Integer line;
    private final String statement;
    private final String blockCtx;

    public CrossplaneParseException(String what, String file, Integer line) {
        this(what, file, line, null, null, null);
    }

    public CrossplaneParseException(String what, String file, Integer line, String statement, String blockCtx) {
        this(what, file, line, statement, blockCtx, null);
    }

    public CrossplaneParseException(
            String what,
            String file,
            Integer line,
            String statement,
            String blockCtx,
            Throwable cause) {
        super(formatMessage(what, file, line), cause);
        this.what = what;
        this.file = file;
        this.line = line;
        this.statement = statement;
        this.blockCtx = blockCtx;
    }

    public CrossplaneParseException withContext(String newFile, String newBlockCtx) {
        return new CrossplaneParseException(
                this.what,
                newFile != null ? newFile : this.file,
                this.line,
                this.statement,
                newBlockCtx != null ? newBlockCtx : this.blockCtx,
                this.getCause());
    }

    private static String formatMessage(String what, String file, Integer line) {
        String f = file != null ? file : "(nofile)";
        if (line != null) {
            return what + " in " + f + ":" + line;
        }
        return what + " in " + f;
    }
}
