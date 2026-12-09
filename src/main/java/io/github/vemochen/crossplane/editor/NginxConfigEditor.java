/*
 * Copyright (c) 2026 vemo-chen
 * Licensed under the Apache License, Version 2.0.
 */
package io.github.vemochen.crossplane.editor;

import io.github.vemochen.crossplane.builder.BuildOptions;
import io.github.vemochen.crossplane.builder.NgxBuilder;
import io.github.vemochen.crossplane.model.Config;
import io.github.vemochen.crossplane.model.Directive;
import io.github.vemochen.crossplane.model.Payload;
import io.github.vemochen.crossplane.parser.NgxParser;
import io.github.vemochen.crossplane.parser.ParseOptions;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Predicate;

/**
 * High-level Java-friendly helper for querying and mutating a parsed NGINX {@link Config} AST
 * (e.g., finding {@code server} blocks by listen port, upserting/removing {@code location} blocks,
 * and updating directive arguments).
 */
public class NginxConfigEditor {

    private final Config config;

    public NginxConfigEditor(Config config) {
        if (config == null) {
            throw new IllegalArgumentException("config must not be null");
        }
        if (config.getParsed() == null) {
            config.setParsed(new ArrayList<>());
        }
        this.config = config;
    }

    public Config getConfig() {
        return config;
    }

    /**
     * Parses a standalone NGINX configuration snippet (such as a {@code location} or {@code server} block)
     * without enforcing top-level context restrictions.
     */
    public static List<Directive> parseSnippet(String snippet) throws IOException {
        ParseOptions opts = ParseOptions.defaults()
                .singleFile(true)
                .parseComments(true)
                .skipDirectiveContextCheck(true)
                .stopParsingOnError(true);
        Payload payload = NgxParser.parseString("snippet.conf", snippet, opts);
        return payload.primaryConfig().getParsed();
    }

    /**
     * Recursively finds all directives matching {@code predicate}.
     */
    public List<Directive> findAll(Predicate<Directive> predicate) {
        List<Directive> results = new ArrayList<>();
        collectMatching(config.getParsed(), predicate, results);
        return results;
    }

    /**
     * Recursively finds all directives with the given name (e.g., {@code "server"}, {@code "location"}).
     */
    public List<Directive> findAllByName(String directiveName) {
        return findAll(d -> Objects.equals(directiveName, d.getDirective()));
    }

    /**
     * Returns all top-level {@code http} blocks.
     */
    public List<Directive> findHttpBlocks() {
        return findDirectChildren(config.getParsed(), "http");
    }

    /**
     * Returns all {@code server} blocks nested directly inside {@code http} blocks.
     */
    public List<Directive> findHttpServers() {
        List<Directive> servers = new ArrayList<>();
        for (Directive http : findHttpBlocks()) {
            if (http.isBlock()) {
                servers.addAll(findDirectChildren(http.getBlock(), "server"));
            }
        }
        return servers;
    }

    /**
     * Returns all {@code http > server} blocks listening on any of the specified ports.
     * Supports standard forms such as {@code listen 10000;}, {@code listen 11000 ssl http2;},
     * {@code listen 0.0.0.0:10000;}, and {@code listen [::]:11000 ssl http2;}.
     */
    public List<Directive> findHttpServersByPorts(int... ports) {
        Set<Integer> targetPorts = new HashSet<>();
        if (ports != null) {
            for (int p : ports) {
                targetPorts.add(p);
            }
        }
        List<Directive> matched = new ArrayList<>();
        for (Directive server : findHttpServers()) {
            if (serverListensOnAnyPort(server, targetPorts)) {
                matched.add(server);
            }
        }
        return matched;
    }

    /**
     * Checks whether a {@code server} block has any {@code listen} directive matching {@code targetPorts}.
     */
    public static boolean serverListensOnAnyPort(Directive serverBlock, Set<Integer> targetPorts) {
        if (serverBlock == null || !serverBlock.isBlock() || targetPorts == null || targetPorts.isEmpty()) {
            return false;
        }
        for (Directive child : serverBlock.getBlock()) {
            if ("listen".equals(child.getDirective())) {
                OptionalInt port = extractListenPort(child);
                if (port.isPresent() && targetPorts.contains(port.getAsInt())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Extracts the numeric TCP/UDP port from a {@code listen} directive.
     * Examples:
     * <ul>
     *   <li>{@code listen 10000;} -&gt; 10000</li>
     *   <li>{@code listen 11000 ssl http2;} -&gt; 11000</li>
     *   <li>{@code listen 127.0.0.1:8080 default_server;} -&gt; 8080</li>
     *   <li>{@code listen [::]:11000 ssl http2;} -&gt; 11000</li>
     *   <li>{@code listen unix:/var/run/nginx.sock;} -&gt; empty</li>
     * </ul>
     */
    public static OptionalInt extractListenPort(Directive listenDirective) {
        if (listenDirective == null
                || !"listen".equals(listenDirective.getDirective())
                || listenDirective.getArgs() == null
                || listenDirective.getArgs().isEmpty()) {
            return OptionalInt.empty();
        }
        String addr = listenDirective.getArgs().get(0);
        if (addr == null || addr.isEmpty() || addr.startsWith("unix:")) {
            return OptionalInt.empty();
        }
        String portStr;
        if (addr.startsWith("[")) {
            int closeBracket = addr.indexOf(']');
            if (closeBracket < 0 || closeBracket + 1 >= addr.length() || addr.charAt(closeBracket + 1) != ':') {
                return OptionalInt.empty();
            }
            portStr = addr.substring(closeBracket + 2);
        } else {
            int lastColon = addr.lastIndexOf(':');
            portStr = lastColon >= 0 ? addr.substring(lastColon + 1) : addr;
        }
        try {
            int port = Integer.parseInt(portStr);
            return (port > 0 && port <= 65535) ? OptionalInt.of(port) : OptionalInt.empty();
        } catch (NumberFormatException e) {
            return OptionalInt.empty();
        }
    }

    /**
     * Returns all direct {@code location} blocks within a {@code server} (or parent) block.
     */
    public static List<Directive> findLocations(Directive parentBlock) {
        if (parentBlock == null || !parentBlock.isBlock()) {
            return Collections.emptyList();
        }
        return findDirectChildren(parentBlock.getBlock(), "location");
    }

    /**
     * Finds the first {@code location} block matching the exact modifier (nullable) and path.
     * Example: {@code findLocation(server, "^~", "/API/mas/ota/")} or {@code findLocation(server, null, "/")}.
     */
    public static Optional<Directive> findLocation(Directive parentBlock, String modifier, String path) {
        for (Directive loc : findLocations(parentBlock)) {
            if (matchesLocation(loc, modifier, path)) {
                return Optional.of(loc);
            }
        }
        return Optional.empty();
    }

    /**
     * Finds the first {@code location} block matching the given path regardless of modifier.
     */
    public static Optional<Directive> findLocationByPath(Directive parentBlock, String path) {
        for (Directive loc : findLocations(parentBlock)) {
            if (Objects.equals(extractLocationPath(loc), path)) {
                return Optional.of(loc);
            }
        }
        return Optional.empty();
    }

    /**
     * Inserts or replaces a {@code location} block inside {@code serverBlock}, matched by its
     * normalized {@code (modifier, path)} signature.
     *
     * @return {@code true} if an existing location was replaced, {@code false} if a new one was inserted.
     */
    public static boolean upsertLocation(Directive serverBlock, Directive newLocation) {
        if (serverBlock == null || !serverBlock.isBlock()) {
            throw new IllegalArgumentException("serverBlock must be a block directive");
        }
        if (newLocation == null || !"location".equals(newLocation.getDirective()) || !newLocation.isBlock()) {
            throw new IllegalArgumentException("newLocation must be a location block directive");
        }
        String modifier = extractLocationModifier(newLocation);
        String path = extractLocationPath(newLocation);

        List<Directive> children = serverBlock.getBlock();
        for (int i = 0; i < children.size(); i++) {
            Directive child = children.get(i);
            if ("location".equals(child.getDirective()) && matchesLocation(child, modifier, path)) {
                children.set(i, newLocation.deepCopy());
                return true;
            }
        }

        // Insert before trailing error_page / 50x.html blocks when present, otherwise append
        int insertIndex = children.size();
        for (int i = 0; i < children.size(); i++) {
            Directive child = children.get(i);
            if ("error_page".equals(child.getDirective())) {
                insertIndex = i;
                break;
            }
        }
        children.add(insertIndex, newLocation.deepCopy());
        return false;
    }

    /**
     * Parses a {@code location ... { ... }} snippet and upserts it into {@code serverBlock}.
     */
    public static boolean upsertLocationSnippet(Directive serverBlock, String locationSnippet) throws IOException {
        List<Directive> parsed = parseSnippet(locationSnippet);
        Directive locationBlock = null;
        for (Directive d : parsed) {
            if ("location".equals(d.getDirective()) && d.isBlock()) {
                locationBlock = d;
                break;
            }
        }
        if (locationBlock == null) {
            throw new IllegalArgumentException("Snippet does not contain a valid location block");
        }
        return upsertLocation(serverBlock, locationBlock);
    }

    /**
     * Removes all {@code location} blocks in {@code serverBlock} matching the given modifier and path.
     *
     * @return number of removed blocks
     */
    public static int removeLocation(Directive serverBlock, String modifier, String path) {
        if (serverBlock == null || !serverBlock.isBlock()) {
            return 0;
        }
        int removed = 0;
        Iterator<Directive> it = serverBlock.getBlock().iterator();
        while (it.hasNext()) {
            Directive d = it.next();
            if ("location".equals(d.getDirective()) && matchesLocation(d, modifier, path)) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    /**
     * Removes all {@code location} blocks in {@code serverBlock} matching the given path regardless of modifier.
     *
     * @return number of removed blocks
     */
    public static int removeLocationByPath(Directive serverBlock, String path) {
        if (serverBlock == null || !serverBlock.isBlock()) {
            return 0;
        }
        int removed = 0;
        Iterator<Directive> it = serverBlock.getBlock().iterator();
        while (it.hasNext()) {
            Directive d = it.next();
            if ("location".equals(d.getDirective()) && Objects.equals(extractLocationPath(d), path)) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    /**
     * Finds direct child directives in {@code block} with the given directive name.
     */
    public static List<Directive> findDirectives(Directive block, String name) {
        if (block == null || !block.isBlock()) {
            return Collections.emptyList();
        }
        return findDirectChildren(block.getBlock(), name);
    }

    /**
     * Finds direct child directives in {@code block} matching {@code name} and {@code argsMatcher}.
     */
    public static List<Directive> findDirectives(
            Directive block,
            String name,
            Predicate<List<String>> argsMatcher) {
        if (block == null || !block.isBlock()) {
            return Collections.emptyList();
        }
        List<Directive> matched = new ArrayList<>();
        for (Directive child : block.getBlock()) {
            if (Objects.equals(name, child.getDirective())) {
                List<String> args = child.getArgs() != null ? child.getArgs() : Collections.emptyList();
                if (argsMatcher == null || argsMatcher.test(args)) {
                    matched.add(child);
                }
            }
        }
        return matched;
    }

    /**
     * Finds direct child directives in {@code block} whose argument at {@code argIndex} equals {@code expectedValue}.
     * Example: {@code findDirectivesByArg(location, "proxy_set_header", 0, "Host")}.
     */
    public static List<Directive> findDirectivesByArg(
            Directive block,
            String name,
            int argIndex,
            String expectedValue) {
        if (argIndex < 0) {
            throw new IllegalArgumentException("argIndex must be >= 0");
        }
        return findDirectives(block, name, args ->
                argIndex < args.size() && Objects.equals(expectedValue, args.get(argIndex)));
    }

    /**
     * Finds direct child directives in {@code block} whose leading arguments match {@code prefixArgs}.
     */
    public static List<Directive> findDirectivesByArgsPrefix(
            Directive block,
            String name,
            String... prefixArgs) {
        if (prefixArgs == null || prefixArgs.length == 0) {
            return findDirectives(block, name);
        }
        return findDirectives(block, name, args -> {
            if (args.size() < prefixArgs.length) {
                return false;
            }
            for (int i = 0; i < prefixArgs.length; i++) {
                if (!Objects.equals(prefixArgs[i], args.get(i))) {
                    return false;
                }
            }
            return true;
        });
    }

    /**
     * Asserts that {@code candidates} contains exactly {@code expectedCount} directives, returning the list.
     *
     * @throws IllegalStateException if the count does not match
     */
    public static List<Directive> requireExact(List<Directive> candidates, int expectedCount, String description) {
        int actual = candidates != null ? candidates.size() : 0;
        if (actual != expectedCount) {
            throw new IllegalStateException(
                    "Expected exactly " + expectedCount + " directive(s) for " + description
                            + ", but found " + actual);
        }
        return candidates;
    }

    /**
     * Asserts that {@code candidates} contains exactly one directive and returns it.
     *
     * @throws IllegalStateException if 0 or more than 1 directives matched
     */
    public static Directive requireSingle(List<Directive> candidates, String description) {
        return requireExact(candidates, 1, description).get(0);
    }

    /**
     * Asserts that {@code candidates} contains at least {@code minCount} directives, returning the list.
     *
     * @throws IllegalStateException if fewer than {@code minCount} directives matched
     */
    public static List<Directive> requireAtLeast(List<Directive> candidates, int minCount, String description) {
        int actual = candidates != null ? candidates.size() : 0;
        if (actual < minCount) {
            throw new IllegalStateException(
                    "Expected at least " + minCount + " directive(s) for " + description
                            + ", but found " + actual);
        }
        return candidates;
    }

    /**
     * Replaces the arguments of a specific located {@link Directive}, clearing any stale original quote metadata.
     */
    public static Directive setArgs(Directive target, String... newArgs) {
        if (target == null) {
            throw new IllegalArgumentException("target directive must not be null");
        }
        target.setArgs(newArgs != null ? new ArrayList<>(Arrays.asList(newArgs)) : new ArrayList<>());
        target.setArgQuoteChars(null);
        return target;
    }

    /**
     * Updates the unique direct non-block child directive in {@code block} matching {@code name}
     * and {@code args[keyArgIndex]}, or appends a new directive if none matches.
     * <p>
     * Example: {@code upsertDirectiveByArg(loc, "proxy_set_header", 0, "Host", "$host:$server_port")}
     * updates only the {@code Host} header without disturbing other {@code proxy_set_header} directives.
     *
     * @return {@code true} if an existing directive was updated, {@code false} if a new one was appended
     * @throws IllegalStateException if more than one directive matches the key
     */
    public static boolean upsertDirectiveByArg(
            Directive block,
            String name,
            int keyArgIndex,
            String... args) {
        if (block == null || !block.isBlock()) {
            throw new IllegalArgumentException("block must be a block directive");
        }
        if (args == null || keyArgIndex < 0 || keyArgIndex >= args.length) {
            throw new IllegalArgumentException("keyArgIndex out of bounds for provided args");
        }
        String keyValue = args[keyArgIndex];
        List<Directive> matches = new ArrayList<>();
        for (Directive child : block.getBlock()) {
            if (Objects.equals(name, child.getDirective()) && !child.isBlock()) {
                List<String> childArgs = child.getArgs();
                if (childArgs != null
                        && keyArgIndex < childArgs.size()
                        && Objects.equals(keyValue, childArgs.get(keyArgIndex))) {
                    matches.add(child);
                }
            }
        }
        if (matches.size() > 1) {
            throw new IllegalStateException(
                    "Ambiguous upsert for directive '" + name + "' with arg[" + keyArgIndex + "]='"
                            + keyValue + "': found " + matches.size() + " matches");
        }
        if (matches.size() == 1) {
            setArgs(matches.get(0), args);
            return true;
        }
        block.getBlock().add(Directive.of(name, args));
        return false;
    }

    /**
     * Removes a specific {@link Directive} instance (by reference identity) from {@code block}.
     *
     * @return {@code true} if the directive was found and removed
     */
    public static boolean removeDirective(Directive block, Directive target) {
        if (block == null || !block.isBlock() || target == null) {
            return false;
        }
        Iterator<Directive> it = block.getBlock().iterator();
        while (it.hasNext()) {
            if (it.next() == target) {
                it.remove();
                return true;
            }
        }
        return false;
    }

    /**
     * Removes direct child directives in {@code block} matching {@code name} and {@code args[argIndex] == expectedValue}.
     * Example: {@code removeDirectivesByArg(loc, "proxy_set_header", 0, "Host")} removes only the {@code Host} header.
     *
     * @return number of removed directives
     */
    public static int removeDirectivesByArg(
            Directive block,
            String name,
            int argIndex,
            String expectedValue) {
        if (argIndex < 0) {
            throw new IllegalArgumentException("argIndex must be >= 0");
        }
        return removeDirectives(block, name, args ->
                argIndex < args.size() && Objects.equals(expectedValue, args.get(argIndex)));
    }

    /**
     * Removes direct child directives in {@code block} matching {@code name} and {@code argsMatcher}.
     *
     * @return number of removed directives
     */
    public static int removeDirectives(
            Directive block,
            String name,
            Predicate<List<String>> argsMatcher) {
        if (block == null || !block.isBlock()) {
            return 0;
        }
        int removed = 0;
        Iterator<Directive> it = block.getBlock().iterator();
        while (it.hasNext()) {
            Directive child = it.next();
            if (Objects.equals(name, child.getDirective())) {
                List<String> args = child.getArgs() != null ? child.getArgs() : Collections.emptyList();
                if (argsMatcher == null || argsMatcher.test(args)) {
                    it.remove();
                    removed++;
                }
            }
        }
        return removed;
    }

    /**
     * Updates the first direct child directive with {@code name} in {@code block} to use {@code args},
     * or appends a new directive if none exists.
     */
    public static Directive setDirective(Directive block, String name, String... args) {
        if (block == null || !block.isBlock()) {
            throw new IllegalArgumentException("block must be a block directive");
        }
        for (Directive child : block.getBlock()) {
            if (Objects.equals(name, child.getDirective()) && !child.isBlock()) {
                return setArgs(child, args);
            }
        }
        Directive created = Directive.of(name, args);
        block.getBlock().add(created);
        return created;
    }

    /**
     * Removes all direct child directives with {@code name} from {@code block}.
     */
    public static int removeDirectives(Directive block, String name) {
        if (block == null || !block.isBlock()) {
            return 0;
        }
        int removed = 0;
        Iterator<Directive> it = block.getBlock().iterator();
        while (it.hasNext()) {
            if (Objects.equals(name, it.next().getDirective())) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    public String build() {
        return NgxBuilder.build(config);
    }

    public String build(BuildOptions options) {
        return NgxBuilder.build(config, options);
    }

    public static String extractLocationModifier(Directive location) {
        List<String> args = location.getArgs();
        if (args == null || args.size() < 2) {
            return null;
        }
        return args.get(0);
    }

    public static String extractLocationPath(Directive location) {
        List<String> args = location.getArgs();
        if (args == null || args.isEmpty()) {
            return null;
        }
        return args.size() == 1 ? args.get(0) : args.get(1);
    }

    private static boolean matchesLocation(Directive loc, String modifier, String path) {
        return Objects.equals(extractLocationModifier(loc), modifier)
                && Objects.equals(extractLocationPath(loc), path);
    }

    private static List<Directive> findDirectChildren(List<Directive> list, String directiveName) {
        if (list == null) {
            return Collections.emptyList();
        }
        List<Directive> result = new ArrayList<>();
        for (Directive d : list) {
            if (Objects.equals(directiveName, d.getDirective())) {
                result.add(d);
            }
        }
        return result;
    }

    private static void collectMatching(
            List<Directive> list,
            Predicate<Directive> predicate,
            List<Directive> out) {
        if (list == null) {
            return;
        }
        for (Directive d : list) {
            if (predicate.test(d)) {
                out.add(d);
            }
            if (d.isBlock()) {
                collectMatching(d.getBlock(), predicate, out);
            }
        }
    }
}
