# nginx-java-crossplane

[![CI](https://github.com/vemo-chen/nginx-java-crossplane/actions/workflows/ci.yml/badge.svg)](https://github.com/vemo-chen/nginx-java-crossplane/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Java](https://img.shields.io/badge/Java-8%2B-orange.svg)](pom.xml)

A **zero-runtime-dependency** Java 8+ port of NGINX [crossplane](https://github.com/nginxinc/crossplane) and [nginx-go-crossplane](https://github.com/nginxinc/nginx-go-crossplane) for reliably lexing, parsing, analyzing, modifying, and building NGINX configuration files.

一个**零运行期依赖**、兼容 **Java 8+** 的 NGINX `crossplane` Java 移植库，用于高可靠地解析、校验、修改、JSON 互转和重构 `nginx.conf`。

---

## Why `nginx-java-crossplane`?

Unlike ANTLR-based Java NGINX parsers that frequently fail on real-world configurations (e.g., standalone `break;` inside `if` blocks, complex regexes, `if` block dumping corruption, or `*_by_lua_block`), `nginx-java-crossplane` ports NGINX's official hand-written state-machine lexer and recursive-descent parser:

* **Full Real-World Syntax Support**: `if (...)`, `break;`, `map` / `geo` / `types` / `split_clients`, unquoted regexes, IPv6 `listen`, `${var}` expansion, inline & block comments, and UTF-8.
* **Include Expansion & Cycle Detection**: Automatically resolves relative/glob `include` directives and detects circular includes.
* **OpenResty / Lua Support**: Built-in lexer & builder extension for all `*_by_lua_block` directives (including `set_by_lua_block`).
* **Bundled OSS Directive Analyzer**: Context and argument validation for NGINX OSS latest + `lua`, `headers-more`, `njs`, `otel`, and `geoip2` directives (configurable / toggleable).
* **Java-Friendly Editor API**: High-level `NginxConfigEditor` for locating `server` blocks by listen port, upserting/removing `location` blocks, and updating directives cleanly.
* **Crossplane-Compatible JSON**: Optional Jackson helper (`CrossplaneJson`) producing the official crossplane JSON schema with zero mandatory dependencies.

---

## Installation

### Maven

```xml
<dependency>
    <groupId>io.github.vemo-chen</groupId>
    <artifactId>nginx-java-crossplane</artifactId>
    <version>0.2.0</version>
</dependency>
```

> If you want JSON conversion via `CrossplaneJson`, ensure `com.fasterxml.jackson.core:jackson-databind` is present on your classpath.

---

## Quick Start

### 1. Parse and Rebuild (`nginx.conf` Round-Trip)

```java
import io.github.vemochen.crossplane.Crossplane;
import io.github.vemochen.crossplane.builder.BuildOptions;
import io.github.vemochen.crossplane.model.Payload;
import io.github.vemochen.crossplane.parser.ParseOptions;

Payload payload = Crossplane.parse("/etc/nginx/nginx.conf",
        ParseOptions.defaults().parseComments(true));

String rebuilt = Crossplane.build(payload.primaryConfig(),
        BuildOptions.defaults().indent(4).preserveOriginalQuotes(true));
```

### 2. Query & Modify `server` / `location` Blocks & Targeted Directives (e.g. OTA / Automation)

```java
import io.github.vemochen.crossplane.Crossplane;
import io.github.vemochen.crossplane.editor.NginxConfigEditor;
import io.github.vemochen.crossplane.model.Directive;
import io.github.vemochen.crossplane.model.Payload;
import io.github.vemochen.crossplane.parser.ParseOptions;

Payload payload = Crossplane.parse("/etc/nginx/nginx.conf",
        ParseOptions.singleFileWithComments());

NginxConfigEditor editor = Crossplane.editor(payload);

String patch =
        "location ^~ /API/mas/ota/ {\n" +
        "    proxy_pass http://127.0.0.1:10050/api/v1/ota/;\n" +
        "    client_max_body_size 33m;\n" +
        "}\n";

for (Directive server : editor.findHttpServersByPorts(10000, 11000, 10001)) {
    NginxConfigEditor.upsertLocationSnippet(server, patch);
}

// Fine-grained mutation with match-count assertions (without replacing whole location):
Directive server10000 = NginxConfigEditor.requireSingle(
        editor.findHttpServersByPorts(10000), "frontend server 10000");
Directive otaLoc = NginxConfigEditor.findLocation(server10000, "^~", "/API/mas/ota/").get();

// Update only proxy_pass while preserving custom site timeouts/headers:
Directive proxyPass = NginxConfigEditor.requireSingle(
        NginxConfigEditor.findDirectives(otaLoc, "proxy_pass"), "proxy_pass");
NginxConfigEditor.setArgs(proxyPass, "http://mas-upgrade:10050/api/v1/ota/");

// Upsert or remove a single proxy_set_header by key without touching other headers:
NginxConfigEditor.upsertDirectiveByArg(otaLoc, "proxy_set_header", 0, "Host", "$host:$server_port");
NginxConfigEditor.removeDirectivesByArg(otaLoc, "proxy_set_header", 0, "X-Old-Header");

String updatedConfig = editor.build(BuildOptions.defaults().preserveOriginalQuotes(true));
```

### 3. Convert Between `nginx.conf` and Official Crossplane JSON

```java
import io.github.vemochen.crossplane.Crossplane;
import io.github.vemochen.crossplane.json.CrossplaneJson;
import io.github.vemochen.crossplane.model.Payload;

Payload payload = Crossplane.parseString("worker_processes auto;\nevents { worker_connections 1024; }\n");
String json = CrossplaneJson.toPrettyJson(payload);

Payload restored = CrossplaneJson.fromJson(json);
String nginxConf = Crossplane.build(restored.primaryConfig());
```

### 4. Parse & Build OpenResty Lua Blocks

```java
ParseOptions parseOptions = ParseOptions.defaults().singleFile(true).withLua();
BuildOptions buildOptions = BuildOptions.withLuaSupport();

Payload payload = Crossplane.parseString(luaNginxConf, parseOptions);
String rebuilt = Crossplane.build(payload.primaryConfig(), buildOptions);
```

---

## Building from Source

```bash
mvn test
```

---

## License & Attribution

Licensed under the [Apache License, Version 2.0](LICENSE).

This project is a Java port derived from:
* [nginxinc/crossplane](https://github.com/nginxinc/crossplane) (Copyright F5, Inc. / NGINX, Inc.)
* [nginxinc/nginx-go-crossplane](https://github.com/nginxinc/nginx-go-crossplane) (Copyright F5, Inc. / NGINX, Inc.)

See [NOTICE](NOTICE) for attribution details.
