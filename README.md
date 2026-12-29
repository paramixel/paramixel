# Paramixel

**Structured test orchestration for Java integration, compatibility, and lifecycle-heavy testing.**

Paramixel's primary unit is an immutable **task definition**. Tasks form an ordered containment tree of `Sequential` and
`Parallel` nodes with named hooks, typed bindings, lifecycle slots, conditions, repetition, retries, and timeouts. The
compiler validates the tree; the scheduler executes occurrences with bounded concurrency and deterministic admission
priorities; the run produces one immutable `Result`.

```java
public final class ScenarioTest {

    private static final Key<Environment> ENVIRONMENT = Key.of("environment", Environment.class);
    private static final Key<Scenario> FIXTURE = Key.of("fixture", Scenario.class);

    public static void main(final String[] args) {
        System.exit(Runner.builder().build().run(factory()).exitCode());
    }

    @Paramixel.TaskFactory
    public static Task factory() {
        final var root = Parallel.builder("Environments").pool(Pool.named("environments"));
        for (final var environment : environments) {
            root.step(Sequential.builder(environment.name())
                    .bind(ENVIRONMENT, environment)
                    .before("start", ScenarioTest::start)
                    .step(Sequential.builder("checks")
                            .step("health", ScenarioTest::health)
                            .step("metrics", ScenarioTest::metrics))
                    .after("stop", ScenarioTest::stop));
        }
        return root.build();
    }

    private static void start(final Context context) {
        final var fixture = new Scenario(context.require(ENVIRONMENT));
        context.put(FIXTURE, fixture);
        fixture.start();
    }
}
```

Every node is authored as `bind* / settings / before → step* → after`. `bind` declares typed data that already exists
when the plan is built, `before` and `after` each hold one task (a hook becomes a leaf task, a builder becomes a
subtree), and `step` adds leaf hooks or child tasks. Settings and `before` precede the first `step`; `after` may be
declared at any time. Hooks are ordinary methods referenced as method references or lambdas: no identifiers, no
reflection, no anchor class.

## Requirements

- Java 17 or newer
- Maven 3.9+ (the build enforces it)

## Modules

| Module | Purpose |
| --- | --- |
| `core` | The library: definitions, compiler, scheduler, discovery, reporting |
| `maven-plugin` | Maven `test`-phase integration; goal prefix `paramixel` |
| `examples` | Example and Altcontainers-based integration tests |
| `benchmarks` | JMH benchmarks for compilation and scheduling |

## The model

One sealed definition type, `Task`, implemented by `Sequential` and `Parallel`:

- **`Sequential.builder(name)` / `Parallel.builder(name)`** are the authoring entry points. `Sequential` is dependent
  by default, stopping after the first non-passing child; `.independent()` attempts every eligible child. `Parallel`
  describes concurrency and has no continuation policy.
- **Hooks are typed method references.** `step("name", MyTest::method)`, `before("name", MyTest::method)`, and
  `after("name", MyTest::method)` create leaf tasks from `Hook` (`void run(Context) throws Throwable`); `onlyIf` takes a
  `Condition` (`boolean test(Context)`), and `RepeatPolicy.Builder.until` takes a `RepeatCondition`
  (`boolean test(Context, Status)`). Lambdas work the same way.
- **Context state is typed.** Constant `Key<T>` objects name values; `bind(key, value)` or `bind(binder)` declares data
  that already exists when the plan is built (a plan parameter in report files), while `put`/`require`/`find`/`remove`
  manage runtime state created while the test runs (a started container, a client, a temporary directory). `put` or
  `remove` on a key name bound by `bind` throws `ContextException`; the framework never closes a stored value and never
  probes for `AutoCloseable` — release is authored in `after`, with `find` for partial state.
- **`before` and `after` are single task slots.** Several setup or cleanup phases compose into one subtree, for example
  `.after(Sequential.builder("cleanup").independent().step("stop-app", MyTest::stopApp).step("stop-db", MyTest::stopDb))`.
  A `Sequential` cleanup subtree is dependent by default, so a failing cleanup step skips the later ones;
  `independent()` is how a cleanup that must always finish declares itself.
- **Settings are declarations on any task:** `retry(RetryPolicy)`, `repeat(RepeatPolicy)`, `timeout(Duration)`,
  `isolated(lockName)`, `tags(String...)`, `shuffle()`, and `onlyIf(Condition)`. A task may carry `retry` or `repeat`,
  not both. All of them are validated before any task callback runs.
- **Pools are explicit or anonymous.** `Parallel.builder(name).pool(Pool.named("..."))` shares a named run-wide budget;
  `.parallelism(n)` sizes an anonymous pool unique to that node; a `Parallel` with neither uses an anonymous pool sized
  by `paramixel.parallelism`.

Discovery invokes providers to obtain task definitions. Paramixel validates the resulting plan before running any task
hook or runtime condition.

## Pools, workers, and cancellation

A `Pool` is a logical concurrency budget, never a thread pool. Capacity comes from `Runner.Builder.pool(Pool, int)`,
then `paramixel.parallelism.<name>`, then `paramixel.parallelism`; anonymous pools use `parallelism(n)` or
`paramixel.parallelism`.

- Each direct child of a parallel task holds one permit from admission through its `before`, children, and `after`.
- Waiting for a permit or a lock never occupies a worker thread.
- Nested use of the same named pool on one ancestry path, invalid capacities, and provable acquisition-order cycles are
  rejected before execution.
- A timeout is cooperative: the running callback is interrupted, no new work is admitted in that subtree, and finalizers
  run only after quiescence. A callback that ignores interruption produces an explicitly **non-quiescent** result with
  withheld cleanup — Java cannot forcibly stop arbitrary code, and Paramixel does not claim otherwise.

## Outcomes and exit codes

`Outcome` values are `PASSED`, `SKIPPED`, `ABORTED` (assumption), `CANCELED`, and `FAILED`. Aggregation is
`FAILED > CANCELED > ABORTED > SKIPPED > PASSED`, so a partially executed group stays visible instead of looking like a
pass. `Result.status()` is the semantic `Status` over `Outcome`; `Result.exitCode()` applies `paramixel.failureOnSkip`,
`paramixel.failureOnAbort`, and `paramixel.failIfNoTests` (all defaulting to fail).

## Discovery

`@Paramixel.TaskFactory` methods must be `public static`, take no parameters or exactly one `Configuration`, and return
a `TaskSource` (a `Task` or any builder). A factory returning `null` is an explicit skip reported as a warning. A class
declares at most one factory. The `Configuration` parameter is the run's effective configuration, so configuration can
decide the *shape* of the definition — which environments to author, which branches to include — rather than only what
its tasks do at execution time.

`@Paramixel.BeforeRun` / `@Paramixel.AfterRun` wrap the discovered run and accept the same zero-or-one `Configuration`
parameter; `@Paramixel.Disabled` excludes a factory or run hook, `@Paramixel.Tag` values select and are inherited by the
root task's tags (after builder `.tags(...)`, skipping duplicates), and `@Paramixel.Priority` orders.

`Runner.run(TaskSource)` executes exactly the definition you supply (a built `Task` or a builder): no classpath scan
and no run hooks. `Runner.run(Selector)` and `Runner.run()` discover. `Launcher` owns `System.exit`.

## Configuration

JVM system properties override the classpath `paramixel.properties`, and built-in defaults fill in unset keys; a runner
may override pool capacities explicitly with `Runner.Builder.pool`. The main keys:

| Key | Meaning | Default |
| --- | --- | --- |
| `paramixel.parallelism` | default admission budget for discovered roots, anonymous pools, and named pools without a configured capacity | processors |
| `paramixel.parallelism.<pool>` | capacity of a named pool | `paramixel.parallelism` |
| `paramixel.workers` | execution worker threads | processors |
| `paramixel.shutdown.graceMillis` | bounded wait before reporting non-quiescence | `10000` |
| `paramixel.failureOnSkip` / `paramixel.failureOnAbort` | exit-code mapping | `true` / `true` |
| `paramixel.failIfNoTests` | fail when discovery finds nothing | `true` |
| `paramixel.failFast` | in a discovery run, stop admitting further factories after one fails (skips and aborts do not count) | `false` |
| `paramixel.report.file` | report file; format follows the extension | none |

An unknown `paramixel.*` key is reported as a `UNKNOWN_CONFIGURATION_KEY` diagnostic rather than silently ignored.
The four boolean runner flags above accept `true` and `false`, ignoring case and surrounding whitespace. A malformed
effective value fails configuration validation. Every key, including the listener and console settings, is listed in
[website/docs/configuration/properties.md](website/docs/configuration/properties.md).

## Build and test

```bash
./mvnw spotless:apply          # format before any validation
./mvnw clean verify            # full validation: tests, Javadoc, Spotless, PMD
./mvnw test -Dparamixel.skipTests   # JUnit tests only; skip Paramixel definition execution
./mvnw test -pl examples       # example integration tests (requires Docker)
```

See [CONTRIBUTING.md](CONTRIBUTING.md) for prerequisites, the documentation build, and the contribution workflow, and
[RELEASING.md](RELEASING.md) for releases. The user documentation is published at <https://www.paramixel.org>.

## License

Apache License 2.0. See [LICENSE](LICENSE) and [NOTICES](NOTICES).
