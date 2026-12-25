---
title: Test Shapes
description: Reusable definition shapes for common integration testing problems.
---

# Test Shapes

## Linear flow

```java
Task definition = Sequential.builder("login smoke")
        .step("openLoginPage", LoginSmokeTest::openLoginPage)
        .step("submitCredentials", LoginSmokeTest::submitCredentials)
        .step("assertSignedIn", LoginSmokeTest::assertSignedIn)
        .build();
```

Each step is a leaf task. A failing step skips the rest of a dependent sequence with an explicit reason.

## Fixture with setup and teardown

```java
private static final Key<String> DSN = Key.of("dsn", String.class);
private static final Key<Connection> CONNECTION = Key.of("connection", Connection.class);

Task definition = Sequential.builder("database workflow")
        .bind(DSN, dsn)
        .before("migrate", DatabaseWorkflowTest::migrate)
        .step("insert", DatabaseWorkflowTest::insert)
        .step("query", DatabaseWorkflowTest::query)
        .after("dropSchema", DatabaseWorkflowTest::dropSchema)
        .build();
```

The fixture is created by the `before` task when the branch is admitted, `after` runs even when a step fails, and
nothing is closed implicitly.

## Compatibility matrix

```java
final var root = Parallel.builder("compatibility matrix").pool(Pool.named("environments"));
for (final var environment : environments) {
    root.step(Sequential.builder(environment.name())
            .bind(ENVIRONMENT, environment)
            .before("start", MySuite::start)
            .step("verify", MySuite::verify)
            .after("stop", MySuite::stop));
}
Task definition = root.build();
```

A failure in one environment does not cancel the others; the group aggregates the most severe outcome. A `Parallel`
with no `pool(...)` uses its own anonymous pool, sized by `parallelism(n)` or `paramixel.parallelism`.

## Checks that should all run

```java
SequentialBuilder definition = Sequential.builder("validation")
        .independent()
        .step("checkA", MySuite::checkA)
        .step("checkB", MySuite::checkB);
```

`independent()` continues after a failure but still runs one step at a time and still aggregates the failure.

## Polling with a bound

```java
SequentialBuilder definition = Sequential.builder("readiness")
        .repeat(RepeatPolicy.builder()
                .maxIterations(10)
                .until(MySuite::ready)
                .backoff(Backoff.exponential(Duration.ofMillis(100), Duration.ofSeconds(2)))
                .build())
        .step("probe", MySuite::probe);
```

## Isolated resource access

```java
Task definition = Parallel.builder("matrix").pool(Pool.named("environments"))
        .step(Sequential.builder("group-a").isolated("db").step("seed", MySuite::seedA))
        .step(Sequential.builder("group-b").isolated("db").step("seed", MySuite::seedB))
        .build();
```

Both groups run, but their bodies never overlap.

## Fail-fast at the root

In a discovery run, `paramixel.failFast=true` stops admitting new root tasks — the discovered factories — after a root
task fails (`FAILED`, which includes a timeout). A deliberate skip (`throw skip(...)` or a false `onlyIf` condition) and
an assumption abort (`throw abort(...)`) are not failures and do not trigger it. Already-running work finishes; roots
that are not admitted are `SKIPPED` with an explicit `failFast` reason. A direct `Runner.run(TaskSource)` ignores the
setting.
