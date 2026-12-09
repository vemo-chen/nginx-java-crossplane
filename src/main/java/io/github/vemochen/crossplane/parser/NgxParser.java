/*
 * Copyright (c) 2026 vemo-chen
 * Derived from nginx-go-crossplane, Copyright (c) F5, Inc.
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.parser;

import io.github.vemochen.crossplane.analyzer.DirectiveAnalyzer;
import io.github.vemochen.crossplane.lexer.NgxLexer;
import io.github.vemochen.crossplane.lexer.NgxToken;
import io.github.vemochen.crossplane.model.Config;
import io.github.vemochen.crossplane.model.ConfigError;
import io.github.vemochen.crossplane.model.CrossplaneParseException;
import io.github.vemochen.crossplane.model.Directive;
import io.github.vemochen.crossplane.model.Payload;
import io.github.vemochen.crossplane.model.PayloadError;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Recursive-descent parser for NGINX configurations, ported from {@code nginxinc/nginx-go-crossplane}.
 */
public final class NgxParser {

    private static final Pattern HAS_MAGIC = Pattern.compile("[*?\\[]");
    private static final String PREMATURE_EOF = "premature end of file";

    private NgxParser() {
    }

    /**
     * Parses an NGINX configuration file from disk (or via {@link ParseOptions#getFileOpener()}).
     */
    public static Payload parse(String filename, ParseOptions options) throws IOException {
        ParseOptions opts = options != null ? options : ParseOptions.defaults();
        return new Session(filename, opts).run();
    }

    /**
     * Parses an NGINX configuration file from a {@link Path}.
     */
    public static Payload parse(Path path, ParseOptions options) throws IOException {
        return parse(path.toString(), options);
    }

    /**
     * Parses an in-memory NGINX configuration string (single-file mode unless a custom opener is provided).
     */
    public static Payload parseString(String content, ParseOptions options) throws IOException {
        return parseString("nginx.conf", content, options);
    }

    /**
     * Parses an in-memory NGINX configuration string with a virtual file name.
     */
    public static Payload parseString(String virtualFileName, String content, ParseOptions options) throws IOException {
        ParseOptions base = options != null ? options : ParseOptions.defaults();
        ParseOptions effective = copyWithReader(base, virtualFileName, () -> new StringReader(content));
        return new Session(virtualFileName, effective).run();
    }

    private interface ReaderSupplier {
        Reader get() throws IOException;
    }

    private static ParseOptions copyWithReader(ParseOptions base, String virtualFile, ReaderSupplier supplier) {
        ParseOptions copy = new ParseOptions()
                .errorCallback(base.getErrorCallback())
                .fileGlobber(base.getFileGlobber())
                .stopParsingOnError(base.isStopParsingOnError())
                .combineConfigs(base.isCombineConfigs())
                .singleFile(base.getFileOpener() == null || base.isSingleFile())
                .parseComments(base.isParseComments())
                .errorOnUnknownDirectives(base.isErrorOnUnknownDirectives())
                .skipDirectiveContextCheck(base.isSkipDirectiveContextCheck())
                .skipDirectiveArgsCheck(base.isSkipDirectiveArgsCheck())
                .lexOptions(base.getLexOptions())
                .charset(base.getCharset());
        for (String ig : base.getIgnoreDirectives()) {
            copy.ignoreDirectives(ig);
        }
        for (io.github.vemochen.crossplane.analyzer.DirectiveMatcher m : base.getDirectiveSources()) {
            copy.addDirectiveSource(m);
        }
        FileOpener baseOpener = base.getFileOpener();
        copy.fileOpener(path -> {
            if (virtualFile.equals(path)) {
                return supplier.get();
            }
            if (baseOpener != null) {
                return baseOpener.open(path);
            }
            return Files.newBufferedReader(Paths.get(path), base.getCharset());
        });
        return copy;
    }

    private static final class FileCtx {
        final String path;
        final List<String> ctx;

        FileCtx(String path, List<String> ctx) {
            this.path = path;
            this.ctx = ctx;
        }
    }

    private static final class TokenCursor {
        private final List<NgxToken> tokens;
        private int pos;

        TokenCursor(List<NgxToken> tokens) {
            this.tokens = tokens;
        }

        boolean hasNext() {
            return pos < tokens.size();
        }

        NgxToken next() {
            return hasNext() ? tokens.get(pos++) : null;
        }
    }

    private static final class Session {
        private final Path configDir;
        private final ParseOptions options;
        private final Set<String> ignoredSet;
        private final Payload payload = new Payload();
        private final Queue<FileCtx> includeQueue = new ArrayDeque<>();
        private final Map<String, Integer> included = new HashMap<>();
        private final Map<String, List<String>> includeEdges = new HashMap<>();
        private final Map<String, Integer> includeInDegree = new HashMap<>();

        Session(String rootFilename, ParseOptions options) {
            Path p = Paths.get(rootFilename);
            this.configDir = p.getParent() != null ? p.getParent() : Paths.get(".");
            this.options = options;
            this.ignoredSet = new HashSet<>(options.getIgnoreDirectives());
            this.includeQueue.add(new FileCtx(rootFilename, Collections.emptyList()));
            this.included.put(rootFilename, 0);
            this.includeInDegree.put(rootFilename, 0);
        }

        Payload run() throws IOException {
            while (!includeQueue.isEmpty()) {
                FileCtx incl = includeQueue.poll();
                List<NgxToken> tokenList;
                try (Reader reader = openFile(incl.path)) {
                    tokenList = NgxLexer.lex(reader, options.getLexOptions());
                }

                Config config = new Config(incl.path);
                try {
                    List<Directive> parsed = parseBlock(config, new TokenCursor(tokenList), incl.ctx, false);
                    config.setParsed(parsed);
                } catch (CrossplaneParseException e) {
                    if (options.isStopParsingOnError()) {
                        throw e;
                    }
                    handleError(config, e);
                }
                payload.getConfig().add(config);
            }

            if (hasIncludeCycle()) {
                throw new CrossplaneParseException("configs contain include cycle", payload.primaryConfig() != null ? payload.primaryConfig().getFile() : null, null);
            }

            if (options.isCombineConfigs()) {
                return payload.combined();
            }
            return payload;
        }

        private Reader openFile(String path) throws IOException {
            if (options.getFileOpener() != null) {
                return options.getFileOpener().open(path);
            }
            return Files.newBufferedReader(Paths.get(path), options.getCharset());
        }

        private List<String> globFiles(String pattern) throws IOException {
            if (options.getFileGlobber() != null) {
                return options.getFileGlobber().glob(pattern);
            }
            return defaultGlob(pattern);
        }

        private void handleError(Config config, CrossplaneParseException err) {
            Integer line = err.getLine();
            String msg = err.getMessage();
            ConfigError cerr = new ConfigError(line, msg, err);
            Object cbVal = options.getErrorCallback() != null ? options.getErrorCallback().apply(err) : null;
            PayloadError perr = new PayloadError(config.getFile(), line, msg, cbVal, err);

            config.setStatus(Config.STATUS_FAILED);
            config.getErrors().add(cerr);

            payload.setStatus(Payload.STATUS_FAILED);
            payload.getErrors().add(perr);
        }

        private List<Directive> parseBlock(
                Config parsing,
                TokenCursor cursor,
                List<String> ctx,
                boolean consume) throws IOException {

            List<Directive> parsed = new ArrayList<>();

            while (cursor.hasNext()) {
                NgxToken t = cursor.next();
                if (t.getError() != null) {
                    throw t.getError().withContext(parsing.getFile(), DirectiveAnalyzer.lastBlockName(ctx));
                }

                if ("}".equals(t.getValue()) && !t.isQuoted()) {
                    break;
                }

                if (consume) {
                    if ("{".equals(t.getValue()) && !t.isQuoted()) {
                        parseBlock(parsing, cursor, Collections.emptyList(), true);
                    }
                    continue;
                }

                String fileName = options.isCombineConfigs() ? parsing.getFile() : null;

                Directive stmt = new Directive();
                stmt.setDirective(t.getValue());
                stmt.setDirectiveQuoteChar(t.getQuoteChar());
                stmt.setLine(t.getLine());
                stmt.setArgs(new ArrayList<>());
                stmt.setArgQuoteChars(new ArrayList<>());
                stmt.setFile(fileName);

                // Comment token
                if (t.getValue().startsWith("#") && !t.isQuoted()) {
                    if (options.isParseComments()) {
                        stmt.setDirective("#");
                        stmt.setComment(t.getValue().substring(1));
                        parsed.add(stmt);
                    }
                    continue;
                }

                List<String> commentsInArgs = new ArrayList<>();

                // Read arguments until delimiter '{', ';', or '}'
                if (!cursor.hasNext()) {
                    throw new CrossplaneParseException(
                            PREMATURE_EOF,
                            parsing.getFile(),
                            stmt.getLine(),
                            stmt.toSummaryString(),
                            DirectiveAnalyzer.lastBlockName(ctx));
                }
                t = cursor.next();
                while (true) {
                    if (t.getError() != null) {
                        throw t.getError().withContext(parsing.getFile(), DirectiveAnalyzer.lastBlockName(ctx));
                    }
                    if (!t.isQuoted() && ("{".equals(t.getValue()) || ";".equals(t.getValue()) || "}".equals(t.getValue()))) {
                        break;
                    }
                    if (!t.getValue().startsWith("#") || t.isQuoted()) {
                        stmt.getArgs().add(t.getValue());
                        stmt.getArgQuoteChars().add(t.getQuoteChar());
                    } else if (options.isParseComments()) {
                        commentsInArgs.add(t.getValue().substring(1));
                    }
                    if (!cursor.hasNext()) {
                        throw new CrossplaneParseException(
                                PREMATURE_EOF,
                                parsing.getFile(),
                                stmt.getLine(),
                                stmt.toSummaryString(),
                                DirectiveAnalyzer.lastBlockName(ctx));
                    }
                    t = cursor.next();
                }

                // Inside map-like block (map, geo, types, split_clients, etc.)
                if (!ctx.isEmpty()) {
                    String parentBlock = ctx.get(ctx.size() - 1);
                    if (DirectiveAnalyzer.isMapLikeBlock(parentBlock)) {
                        CrossplaneParseException mapErr =
                                DirectiveAnalyzer.analyzeMapBody(parsing.getFile(), stmt, t.getValue(), parentBlock);
                        if (mapErr != null) {
                            if (options.isStopParsingOnError()) {
                                throw mapErr;
                            }
                            handleError(parsing, mapErr);
                            if ("{".equals(t.getValue()) && !t.isQuoted()) {
                                parseBlock(parsing, cursor, Collections.emptyList(), true);
                            }
                            continue;
                        }
                        stmt.setMapBlockParameter(true);
                        parsed.add(stmt);
                        continue;
                    }
                }

                // Ignored directive
                if (ignoredSet.contains(stmt.getDirective())) {
                    if ("{".equals(t.getValue()) && !t.isQuoted()) {
                        parseBlock(parsing, cursor, Collections.emptyList(), true);
                    }
                    continue;
                }

                // Semantic analysis
                CrossplaneParseException analyzeErr =
                        DirectiveAnalyzer.analyze(parsing.getFile(), stmt, t.getValue(), ctx, options);
                if (analyzeErr != null) {
                    if (options.isStopParsingOnError()) {
                        throw analyzeErr;
                    }
                    handleError(parsing, analyzeErr);
                    if (analyzeErr.getWhat() != null && analyzeErr.getWhat().endsWith(" is not terminated by \";\"")) {
                        if (!"}".equals(t.getValue()) && !t.isQuoted()) {
                            parseBlock(parsing, cursor, Collections.emptyList(), true);
                        } else {
                            break;
                        }
                    }
                    continue;
                }

                // Strip surrounding parentheses from `if (...)`
                if ("if".equals(stmt.getDirective())) {
                    DirectiveAnalyzer.prepareIfArgs(stmt);
                }

                // Handle `include`
                if (!options.isSingleFile() && "include".equals(stmt.getDirective())) {
                    if (stmt.getArgs().isEmpty()) {
                        throw new CrossplaneParseException(
                                "invalid number of arguments in \"include\" directive",
                                parsing.getFile(),
                                stmt.getLine(),
                                stmt.toSummaryString(),
                                DirectiveAnalyzer.lastBlockName(ctx));
                    }
                    processInclude(parsing, stmt, ctx);
                }

                // Parse child block if terminated by '{'
                if ("{".equals(t.getValue()) && !t.isQuoted()) {
                    List<String> innerCtx = DirectiveAnalyzer.enterBlockCtx(stmt, ctx);
                    List<Directive> children = parseBlock(parsing, cursor, innerCtx, false);
                    stmt.setBlock(children);
                }

                parsed.add(stmt);

                // Emit inline comments encountered within directive arguments
                for (String c : commentsInArgs) {
                    Directive commentDir = new Directive();
                    commentDir.setDirective("#");
                    commentDir.setLine(stmt.getLine());
                    commentDir.setArgs(new ArrayList<>());
                    commentDir.setFile(fileName);
                    commentDir.setComment(c);
                    parsed.add(commentDir);
                }
            }

            return parsed;
        }

        private void processInclude(Config parsing, Directive stmt, List<String> ctx) throws IOException {
            String rawPattern = stmt.getArgs().get(0);
            Path patternPath = Paths.get(rawPattern);
            String resolvedPattern = patternPath.isAbsolute()
                    ? rawPattern
                    : configDir.resolve(rawPattern).normalize().toString();

            List<String> fnames = new ArrayList<>();
            if (HAS_MAGIC.matcher(resolvedPattern).find()) {
                List<String> matched = globFiles(resolvedPattern);
                if (matched != null) {
                    fnames.addAll(matched);
                    Collections.sort(fnames);
                }
            } else {
                try (Reader ignored = openFile(resolvedPattern)) {
                    fnames.add(resolvedPattern);
                } catch (IOException e) {
                    CrossplaneParseException perr = new CrossplaneParseException(
                            e.getMessage() != null ? e.getMessage() : e.toString(),
                            parsing.getFile(),
                            stmt.getLine(),
                            stmt.toSummaryString(),
                            DirectiveAnalyzer.lastBlockName(ctx),
                            e);
                    if (options.isStopParsingOnError()) {
                        throw perr;
                    }
                    handleError(parsing, perr);
                }
            }

            if (!fnames.isEmpty()) {
                if (stmt.getIncludes() == null) {
                    stmt.setIncludes(new ArrayList<>());
                }
                for (String fname : fnames) {
                    if (!included.containsKey(fname)) {
                        included.put(fname, included.size());
                        includeQueue.add(new FileCtx(fname, ctx));
                    }
                    stmt.getIncludes().add(included.get(fname));
                    includeEdges.computeIfAbsent(parsing.getFile(), k -> new ArrayList<>()).add(fname);
                    includeInDegree.merge(fname, 1, Integer::sum);
                }
            }
        }

        private boolean hasIncludeCycle() {
            Queue<String> queue = new ArrayDeque<>();
            for (Map.Entry<String, Integer> entry : includeInDegree.entrySet()) {
                if (entry.getValue() == 0) {
                    queue.add(entry.getKey());
                }
            }
            int visited = 0;
            while (!queue.isEmpty()) {
                String file = queue.poll();
                visited++;
                List<String> neighbors = includeEdges.getOrDefault(file, Collections.emptyList());
                for (String neighbor : neighbors) {
                    int deg = includeInDegree.get(neighbor) - 1;
                    includeInDegree.put(neighbor, deg);
                    if (deg == 0) {
                        queue.add(neighbor);
                    }
                }
            }
            return visited != includeInDegree.size();
        }
    }

    /**
     * Cross-platform glob matcher for {@code include} patterns (supports {@code *}, {@code ?}, {@code [...]}).
     */
    public static List<String> defaultGlob(String pattern) throws IOException {
        String normalized = pattern.replace('\\', '/');
        int magicIdx = -1;
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (c == '*' || c == '?' || c == '[') {
                magicIdx = i;
                break;
            }
        }
        if (magicIdx < 0) {
            Path p = Paths.get(pattern);
            return Files.exists(p) ? Collections.singletonList(p.toString()) : Collections.emptyList();
        }

        int lastSlash = normalized.lastIndexOf('/', magicIdx);
        Path baseDir;
        String relPattern;
        if (lastSlash < 0) {
            baseDir = Paths.get(".");
            relPattern = normalized;
        } else if (lastSlash == 0) {
            baseDir = Paths.get("/");
            relPattern = normalized.substring(1);
        } else {
            baseDir = Paths.get(normalized.substring(0, lastSlash));
            relPattern = normalized.substring(lastSlash + 1);
        }

        if (!Files.exists(baseDir) || !Files.isDirectory(baseDir)) {
            return Collections.emptyList();
        }

        PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + relPattern);
        List<String> results = new ArrayList<>();
        Files.walkFileTree(baseDir, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                Path relative = baseDir.relativize(file);
                if (matcher.matches(relative)) {
                    results.add(file.normalize().toString());
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exc) {
                return FileVisitResult.CONTINUE;
            }
        });
        Collections.sort(results);
        return results;
    }
}
