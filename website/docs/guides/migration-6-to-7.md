---
title: Migrating from 6.x to 7.0
description: Map 6.x actions and fixtures onto the final 7.0 Task and builder API.
---

# Migrating from 6.x to 7.0

Paramixel 7 is a deliberate greenfield refactor. There is no compatibility layer: the old `org.paramixel.api.action`
package is gone, and keeping two parallel engines would have made behavior ambiguous. This guide maps each concept onto
the final 7.0 API and names the behavior changes that can affect an existing suite.

## Concept mapping

| 6.x | 7.0 |
| --- | --- |
| `Action` / `Builder` (`org.paramixel.api.action`) | `Task` (immutable definition) and `TaskBuilder` (authoring) |
| `Step` | Leaf task: `step("name", MyTest::method)` or a child `Task`/builder |
| `Sequential.sequential(name)` / `Sequential.builder(name)` | `Sequential.builder(name)` |
| `Parallel.parallel(name).parallelism(n)` | `Parallel.builder(name).parallelism(n)` for an anonymous pool, or `.pool(Pool.named("p"))` for a shared named budget |
| `Instance.instance(name, supplier)` / `Instance.instance(Type.class)` | `bind(Key, value)` / `bind(Binder)` for what exists; `before` + `Context.put(Key, value)` for what is created |
| `Scope` | Task lifecycle (`before` / `after` tasks) |
| `Conditional.conditional(name, predicate)` | `onlyIf(Condition)` on any task |
| `Loop.loop(name)` | `.repeat(RepeatPolicy)` on any task: bounded iterations with optional `until` and `backoff` |
| `Timeout` | `timeout(Duration)` on any task |
| `Isolated` | `isolated(lockName)` on any task |
| `Retry` / `CleanUp` helpers | `RetryPolicy` / the `after` slot |
| `Context.instance(Class)` / `Context.withInstance(Class, consumer)` | `Context.require(Key)` / `Context.find(Key)` with a typed `Key<T>` |
| `@Paramixel.Factory` | `@Paramixel.TaskFactory` |
| `@Paramixel.BeforeAll` / `@AfterAll` | `@Paramixel.BeforeRun` / `@AfterRun` |
| `@Paramixel.Id` hooks | Method references or lambdas (`Hook`, `Condition`, `RepeatCondition`) |
| `Runner.run(Action)` | `Runner.run(TaskSource)` — accepts a built `Task` or a builder |
| Mutable `Descriptor` | Immutable `Result` / `TaskResult` / `PhaseResult` / `Failure` |

## Authoring in 7.0

There are two node kinds, `Sequential` and `Parallel`. Every node follows the same grammar:

```
bind* / settings / before  →  step*  →  after
```

`bind`, `before`, and every setting except `after` must precede the first `step(...)`, and each may be called at most
once per builder. `after(...)` may be called at any time.

```java
private static final Key<Environment> ENVIRONMENT = Key.of("environment", Environment.class);
private static final Key<Scenario> FIXTURE = Key.of("fixture", Scenario.class);

@Paramixel.TaskFactory
public static Task factory() {
    return Sequential.builder("scenario")
            .bind(ENVIRONMENT, environment)
            .before("set-up", MySuite::setUp)
            .step("check", MySuite::check)
            .after("tear-down", MySuite::tearDown)
            .build();
}

private static void setUp(final Context context) {
    final var fixture = new Scenario(context.require(ENVIRONMENT));
    context.put(FIXTURE, fixture);
    fixture.start();
}
```

There is no anchor class and no hook identifier registry: hooks are ordinary methods referenced by method reference
(or lambda), so the compiler checks them.

### Before and after

```java
// 6.x
Instance.instance("scenario", () -> new Scenario(environment))
        .body(Scope.scope("lifecycle")
                .before(Step.step("setUp", Context.withInstance(Scenario.class, Scenario::setUp)))
                .body(Sequential.sequential("tests")
                        .child(Step.step("check", Context.withInstance(Scenario.class, Scenario::check))))
                .after(Step.step("tearDown", Context.withInstance(Scenario.class, Scenario::tearDown))));

// 7.0
Sequential.builder("scenario")
        .bind(ENVIRONMENT, environment)
        .before("set-up", MySuite::setUp)
        .step("check", MySuite::check)
        .after("tear-down", MySuite::tearDown);
```

A node has exactly one `before` slot and one `after` slot, and each slot holds a task. Several setup or cleanup phases
become one subtree:

```java
.before(Sequential.builder("setup")
        .step("setUpDatabase", MySuite::setUpDatabase)
        .step("setUpApplication", MySuite::setUpApplication))

.after(Sequential.builder("cleanup")
        .independent()
        .step("tearDownApplication", MySuite::tearDownApplication)
        .step("tearDownDatabase", MySuite::tearDownDatabase))
```

A `Sequential` cleanup subtree is dependent by default, so a failing cleanup step skips the later ones.
`independent()` is how a cleanup that must always finish declares itself.

### Bound values versus runtime state

`bind` means exactly one thing: a value that already exists when the plan is built. It is seeded into the node's scope
before its `before` task, it may be declared on any node, and it is rendered into report files as a plan parameter. A
value that only exists while the test runs is created in the `before` task and stored with `Context.put(Key, value)`;
runtime entries are never reported. A `Binder` can contribute several bindings for a reusable fixture:

```java
public final class EnvironmentFixture implements Binder {
    public static final Key<EnvironmentFixture> ENVIRONMENT =
            Key.of("environment", EnvironmentFixture.class);

    @Override
    public void bindTo(final Bindings bindings) {
        bindings.bind(ENVIRONMENT, this);
    }
}

// factory: .bind(environment)
```

### Repetition

`Repeat` is no longer a node kind; repetition is a setting on any task:

```java
Sequential.builder("readiness")
        .repeat(RepeatPolicy.builder()
                .maxIterations(5)
                .until(MySuite::ready)
                .backoff(Backoff.fixed(Duration.ofMillis(250)))
                .build())
        .step("probe", MySuite::probe);
```

`until` takes a `RepeatCondition` `(Context, Status) -> boolean`. The delay method is `backoff`, matching
`RetryPolicy`. `RepeatPolicy.times(n)` is shorthand for a fixed count.

### Discovery annotations

- `@Paramixel.TaskFactory`, `@Paramixel.BeforeRun`, and `@Paramixel.AfterRun` methods are `public static`, take no
  parameters or one `Configuration`, and return a `TaskSource` (a `Task` or any builder). Returning `null` from a
  factory is an explicit skip reported as a warning.
- Run hooks may use the same `Configuration` parameter as factories.
- `@Paramixel.Tag` values on a factory are inherited by the discovered root task's tags after the root's builder tags,
  skipping duplicates.

## Behavior changes to review

1. **`ABORTED` now stops a dependent sequence.** Previously an aborted child did not short-circuit dependent siblings.
   In 7.0 a dependent sequence stops on any non-passing outcome; use `independent()` where continuation is intended.
2. **Skips are visible in aggregation.** A group with passed and skipped children aggregates to `SKIPPED` instead of
   `PASSED`, and `paramixel.failureOnSkip` now defaults to `true`.
3. **`CANCELED` is distinct from `ABORTED`.** A canceled run or timeout-driven stop is `CANCELED`, not an assumption
   abort.
4. **No implicit `AutoCloseable` closing.** Add an `after` task that closes the fixture.
5. **No reflective fixture lookup.** `Context.instance(Class)` is gone. Hooks read typed state from the context with
   `Key<T>`, `require`/`find` check the key's type, and `put` or `remove` on a key name bound by `bind` throws
   `ContextException` instead of shadowing the plan parameter.
6. **Pools have anonymous defaults.** A `Parallel` without `pool(...)` gets its own anonymous pool, sized by
   `parallelism(n)` or `paramixel.parallelism`. A named pool with no configured capacity also defaults to
   `paramixel.parallelism` (an undefined named pool no longer fails). Same-named nesting on one ancestry path and
   provable acquisition cycles are still rejected. The discovery root uses a `discovery` pool whose capacity defaults
   to `paramixel.parallelism`.
7. **Builder ordering and once-only settings are enforced.** `bind`, `before`, and every setting except `after` must
   precede the first `step(...)`, and each may be called at most once; violations throw `IllegalStateException`
   naming the method and task. `step`/`before`/`after` snapshot a `TaskSource` immediately.
8. **Tags inherit from annotations.** A factory's `@Paramixel.Tag` values are appended to the root task's effective tags
   after builder `.tags(...)`, skipping duplicates, and are visible in `Context.tags()` and `TaskResult.tags()`.
9. **Timeouts are cooperative and honest.** A callback that ignores interruption yields
   `result.isQuiescent() == false`, withheld cleanup, and a non-zero exit code.
10. **`failIfNoTests` defaults to `true`** for CI safety.
11. **Listener API changed.** `Descriptor` callbacks were replaced by `TaskEvent`, `Diagnostic`, and the immutable
    `Result`. `onDiscoveryCompleted(Task)` receives the root only when discovery produced one, and `onDiagnostic`
    carries a stable code (for example `UNKNOWN_CONFIGURATION_KEY`, `FACTORY_SKIPPED`, `RUN_CANCELED`,
    `LISTENER_FAILURE`). Listener exceptions are isolated and appear in `result.diagnostics()`.
12. **Report files use schema version 3.** Reports are generated from `Result`; version 3 carries run-level
    `shuffleSeed`, per-node `nodeType` (`TASK`/`ATTEMPT`) and `attempt`, `parameters`, `slot`, and `isolated`, and
    removes the old `mode`, `bodyStatus`, and per-task `shuffleSeed` fields. A `Context.put` value is never reported.

## Configuration

Existing keys keep their names: `paramixel.parallelism`, `paramixel.ansi`, `paramixel.failureOnSkip`,
`paramixel.failureOnAbort`, `paramixel.failIfNoTests`, `paramixel.failFast`, `paramixel.report.file`,
`paramixel.match.*`, `paramixel.listener.exclude`. New keys: `paramixel.parallelism.<pool>` (one per named pool),
`paramixel.workers`, `paramixel.shutdown.graceMillis`, `paramixel.listener.queue.capacity`,
`paramixel.listener.drainTimeoutMillis`. In 7.0, a pool's capacity comes from `Runner.Builder.pool`, then
`paramixel.parallelism.<name>`, then `paramixel.parallelism`; `Parallel.builder(...).parallelism(n)` sizes only that
node's anonymous pool.

## Migration checklist

- Replace every `org.paramixel.api.action` import.
- Replace `Sequential.sequential`/`Parallel.parallel` with `Sequential.builder`/`Parallel.builder`.
- Replace `.child(x)` with `.step(x)`, `.body(x)` with a child step or a task subtree, and collapse repeated
  `.before(...)`/`.after(...)` calls into one composed task each.
- Replace `.parallelism(n)` calls on old `Parallel` builders with `.parallelism(n)` on `ParallelBuilder` for an
  anonymous pool, or `.pool(Pool.named("..."))` when several nodes share a budget.
- Convert `Loop` and `Repeat` usages to `.repeat(RepeatPolicy)` with `until` and `backoff`.
- Replace `@Paramixel.Factory` with `@Paramixel.TaskFactory` and rename `@BeforeAll`/`@AfterAll` to
  `@BeforeRun`/`@AfterRun`.
- Convert hook identifiers and anchor classes to method references, and replace string context keys with `Key<T>`
  constants.
- Convert `Instance.instance(...)` to a `before` task that builds the fixture and stores it with `Context.put`, and
  keep `bind`/`Binder` for objects that already exist.
- Move settings and `before` ahead of the first `step(...)`.
- Review dependent sequences that relied on abort continuation, and review tag-based selection where annotation tags
  are now inherited.
- Run the suite and inspect `result.root()` for newly visible `SKIPPED`/`CANCELED` outcomes.
