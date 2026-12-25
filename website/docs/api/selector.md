---
title: Selector
description: Package, class, and tag selection for discovery.
---

# Selector

```java
Selector selector = Selector.builder()
        .packageTreeOf(MyTests.class)
        .tagPattern(Pattern.compile("^smoke$"))
        .build();

Result result = runner.run(selector);
```

| Builder method | Effect |
| --- | --- |
| `packageTreeOf(Class)` | Include a package and its subpackages |
| `excludePackageTreeOf(Class)` | Exclude a package and its subpackages |
| `packagePattern(Pattern)` / `excludePackagePattern` | Match package names |
| `classOf(Class)` / `excludeClassOf(Class)` / `classPattern` / `excludeClassPattern` | Match classes (patterns match fully qualified names) |
| `tagPattern` / `excludeTagPattern` | Match `@Paramixel.Tag` values |
| `Selector.fromConfiguration(Configuration)` | Use `paramixel.match.*` keys |
| `selector.and(other)` | Intersect selections |

## Rules

- `Runner.run(Selector)` uses exactly the supplied selector. If configured `paramixel.match.*` keys are ignored by that
  selector, the runner reports `SELECTOR_IGNORES_CONFIGURATION` rather than merging them silently.
- `Runner.run()` uses the configured selection.
- A selection that matches nothing reports `SKIPPED`; `paramixel.failIfNoTests` (default `true`) decides the exit code.
- Selection filters factories only. `@BeforeRun` and `@AfterRun` hooks wrap the whole run and are always discovered,
  but their tasks run only when at least one selected factory contributes a task.
- Dimensions are ANDed; within a dimension any include may match and no exclude may match. An empty builder selects
  everything.
- Patterns use `Matcher.matches()` (full-string) semantics. Use `.*` for a substring match and `Pattern.quote` for a
  literal; an unescaped `.` is a wildcard.
- A tag include matches a class only when at least one of its tags matches, so an untagged class is never selected by a
  tag include. A tag exclude rejects a class only when at least one of its tags matches, so untagged classes are kept.
