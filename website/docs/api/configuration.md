---
title: Configuration
description: Typed access to Paramixel properties.
---

# Configuration

```java
Configuration configuration = Configuration.defaultConfiguration();
Optional<Integer> workers = configuration.getInteger(Configuration.WORKERS);
Optional<Boolean> failFast = configuration.getBoolean(Configuration.FAIL_FAST);
```

## Factories

| Method | Layers |
| --- | --- |
| `defaultConfiguration()` / `defaultConfiguration(ClassLoader)` | classpath `paramixel.properties`, overridden by system properties, with defaults for unset keys |
| `classpathConfiguration()` / `classpathConfiguration(ClassLoader)` | classpath properties only |
| `systemConfiguration()` | system properties, with defaults for unset keys |
| `of(Map)` | an explicit map, defensively copied; no default entries are added, but the runner still applies its built-in defaults to unset keys |

The `ClassLoader` overloads look up `paramixel.properties` with the supplied class loader first. A resource that exists
but cannot be read raises `ConfigurationException`.

## Typed accessors

`getString`, `getBoolean`, `getInteger`, `getLong`, and `get(key, transformer)` return optionals. Invalid numeric
values and errors from `get(key, transformer)` throw `ConfigurationException`. `keySet()` returns an immutable set of
property names. `Configuration.poolKey(name)` builds `paramixel.parallelism.<name>`, and each documented key has a
constant, such as `Configuration.WORKERS` or `Configuration.FAIL_FAST`.

`getBoolean()` and `parseBoolean()` recognize `true` case-insensitively after stripping surrounding whitespace.
Other present values evaluate to `false`. The runner separately validates its four built-in boolean flags after
configuration precedence is applied.

Unknown `paramixel.*` keys are reported as warnings at run start. `Result.configurationSummary()` holds only
`paramixel.*` keys plus resolved pool capacities, and values of secret-looking keys are redacted; see
[System Properties](../configuration/system-properties#security-note).
