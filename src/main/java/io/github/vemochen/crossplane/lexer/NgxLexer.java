/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.lexer;

import io.github.vemochen.crossplane.model.CrossplaneParseException;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Hand-written character state-machine lexer for NGINX configuration files,
 * ported from {@code nginxinc/nginx-go-crossplane}.
 */
public final class NgxLexer {

    private static final String LEXER_FILE = "lexer";

    private enum State {
        SKIP_SPACE,
        IN_WORD,
        IN_COMMENT,
        IN_VAR,
        IN_QUOTE
    }

    private NgxLexer() {
    }

    public static List<NgxToken> lex(String content) {
        return lex(content, LexOptions.defaults());
    }

    public static List<NgxToken> lex(Reader reader) throws IOException {
        return lex(reader, LexOptions.defaults());
    }

    public static List<NgxToken> lex(Reader reader, LexOptions options) throws IOException {
        StringBuilder sb = new StringBuilder();
        char[] buf = new char[4096];
        int n;
        while ((n = reader.read(buf)) != -1) {
            sb.append(buf, 0, n);
        }
        return lex(sb.toString(), options);
    }

    public static List<NgxToken> lex(String input, LexOptions options) {
        LexOptions opts = options != null ? options : LexOptions.defaults();
        Map<String, ExternalLexer> extLexers = opts.getExternalLexers();

        List<NgxToken> tokens = new ArrayList<>();
        StringBuilder token = new StringBuilder();
        int tokenLine = 1;
        int tokenStartLine = 1;

        State lexState = State.SKIP_SPACE;
        boolean newToken = false;
        boolean dupSpecialChar = false;
        boolean readNext = true;
        boolean esc = false;
        int depth = 0;
        String la = "";
        String quote = "";
        boolean nextTokenIsDirective = true;

        int index = 0;
        int prevIndex = 0;
        int prevLine = 1;
        final int len = input.length();

        while (true) {
            if (readNext) {
                if (index >= len) {
                    break;
                }
                prevIndex = index;
                prevLine = tokenLine;
                int cp = input.codePointAt(index);
                index += Character.charCount(cp);
                la = new String(Character.toChars(cp));
                if (isEol(la)) {
                    tokenLine++;
                    nextTokenIsDirective = true;
                }
            } else {
                readNext = true;
            }

            // skip CRs
            if ("\r".equals(la) || "\\\r".equals(la)) {
                continue;
            }

            if ("\\".equals(la) && !esc) {
                esc = true;
                continue;
            }
            if (esc) {
                esc = false;
                la = "\\" + la;
            }

            if (token.length() > 0 && nextTokenIsDirective && !extLexers.isEmpty()) {
                String tokenStr = token.toString();
                ExternalLexer ext = extLexers.get(tokenStr);
                boolean boundary = isSpace(la)
                        || "{".equals(la)
                        || (lexState == State.IN_QUOTE && la.equals(quote));
                if (ext != null && boundary) {
                    State lastLexState = lexState;
                    char qChar = (lastLexState == State.IN_QUOTE && !quote.isEmpty()) ? quote.charAt(0) : '\0';
                    tokens.add(new NgxToken(tokenStr, tokenStartLine, lastLexState == State.IN_QUOTE, qChar));
                    token.setLength(0);
                    lexState = State.SKIP_SPACE;
                    nextTokenIsDirective = false;

                    // If we consumed a non-closing-quote boundary char (e.g. '{' or whitespace),
                    // rewind so the SubScanner sees it cleanly.
                    boolean skipEndQuote = (lastLexState == State.IN_QUOTE && la.equals(quote));
                    int subStartIndex = skipEndQuote ? index : prevIndex;
                    int subStartLine = skipEndQuote ? tokenLine : prevLine;

                    SubScanner externalScanner = new SubScanner(input, subStartIndex, subStartLine);
                    List<NgxToken> extTokens = ext.lex(externalScanner, tokenStr);
                    if (extTokens != null) {
                        tokens.addAll(extTokens);
                    }
                    index = externalScanner.index();
                    tokenLine = externalScanner.line();
                    nextTokenIsDirective = true;
                    continue;
                }
            }

            switch (lexState) {
                case SKIP_SPACE:
                    if (!isSpace(la)) {
                        lexState = State.IN_WORD;
                        newToken = true;
                        readNext = false; // re-eval current la
                        tokenStartLine = tokenLine;
                    }
                    break;

                case IN_WORD:
                    if (newToken) {
                        newToken = false;
                        if ("#".equals(la)) {
                            token.append(la);
                            nextTokenIsDirective = false;
                            lexState = State.IN_COMMENT;
                            tokenStartLine = tokenLine;
                            break;
                        }
                    }

                    if (isSpace(la)) {
                        tokens.add(new NgxToken(token.toString(), tokenStartLine, false));
                        token.setLength(0);
                        lexState = State.SKIP_SPACE;
                        nextTokenIsDirective = false;
                        break;
                    }

                    // handle parameter expansion syntax (ex: "${var[@]}")
                    if (token.length() > 0 && token.charAt(token.length() - 1) == '$' && "{".equals(la)) {
                        nextTokenIsDirective = false;
                        token.append(la);
                        lexState = State.IN_VAR;
                        dupSpecialChar = false;
                        break;
                    }

                    // handle quotes
                    if ("\"".equals(la) || "'".equals(la)) {
                        if (token.length() > 0) {
                            // quote inside an unquoted word is treated as part of the word
                            token.append(la);
                        } else {
                            quote = la;
                            lexState = State.IN_QUOTE;
                            tokenStartLine = tokenLine;
                        }
                        dupSpecialChar = false;
                        break;
                    }

                    // handle delimiters: '{', '}', ';'
                    if ("{".equals(la) || "}".equals(la) || ";".equals(la)) {
                        if (token.length() > 0) {
                            tokens.add(new NgxToken(token.toString(), tokenStartLine, false));
                            token.setLength(0);
                            lexState = State.SKIP_SPACE;
                        }

                        // only '}' can be repeated consecutively
                        if (dupSpecialChar && !"}".equals(la)) {
                            tokens.add(NgxToken.error(
                                    new CrossplaneParseException("unexpected \"" + la + "\"", LEXER_FILE, tokenLine),
                                    tokenStartLine));
                            return tokens;
                        }

                        dupSpecialChar = true;

                        if ("{".equals(la)) {
                            depth++;
                        } else if ("}".equals(la)) {
                            depth--;
                            if (depth < 0) {
                                tokens.add(NgxToken.error(
                                        new CrossplaneParseException("unexpected \"}\"", LEXER_FILE, tokenLine),
                                        tokenStartLine));
                                return tokens;
                            }
                        }

                        tokens.add(new NgxToken(la, tokenStartLine, false));
                        lexState = State.SKIP_SPACE;
                        nextTokenIsDirective = true;
                        break;
                    }

                    dupSpecialChar = false;
                    token.append(la);
                    break;

                case IN_COMMENT:
                    if (isEol(la)) {
                        tokens.add(new NgxToken(token.toString(), tokenStartLine, false));
                        token.setLength(0);
                        lexState = State.SKIP_SPACE;
                        break;
                    }
                    token.append(la);
                    break;

                case IN_VAR:
                    token.append(la);
                    if (!endsWith(token, "}") && !isSpace(la)) {
                        break;
                    }
                    lexState = State.IN_WORD;
                    break;

                case IN_QUOTE:
                    if (la.equals(quote)) {
                        tokens.add(new NgxToken(token.toString(), tokenStartLine, true, quote.charAt(0)));
                        token.setLength(0);
                        lexState = State.SKIP_SPACE;
                        nextTokenIsDirective = false;
                        break;
                    }
                    if (la.equals("\\" + quote)) {
                        la = quote;
                    }
                    token.append(la);
                    break;
            }
        }

        if (esc) {
            token.append('\\');
        }
        if (token.length() > 0) {
            char qChar = (lexState == State.IN_QUOTE && !quote.isEmpty()) ? quote.charAt(0) : '\0';
            tokens.add(new NgxToken(token.toString(), tokenStartLine, lexState == State.IN_QUOTE, qChar));
        }
        if (depth > 0) {
            tokens.add(NgxToken.error(
                    new CrossplaneParseException("unexpected end of file, expecting \"}\"", LEXER_FILE, tokenLine),
                    tokenStartLine));
        }

        return tokens;
    }

    public static boolean isSpace(String s) {
        if (s == null || s.isEmpty()) {
            return true;
        }
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            if (!Character.isWhitespace(cp)) {
                return false;
            }
            i += Character.charCount(cp);
        }
        return true;
    }

    public static boolean isEol(String s) {
        return s != null && s.endsWith("\n");
    }

    private static boolean endsWith(StringBuilder sb, String suffix) {
        int slen = suffix.length();
        if (sb.length() < slen) {
            return false;
        }
        for (int i = 0; i < slen; i++) {
            if (sb.charAt(sb.length() - slen + i) != suffix.charAt(i)) {
                return false;
            }
        }
        return true;
    }
}
