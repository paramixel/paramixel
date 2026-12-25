---
title: Release Notes
description: Notable changes by release.
---

# Release Notes

## 7.0.0

Greenfield refactor. The public action hierarchy was replaced by one immutable `Task` definition.

**Highlights**

- `Task` / `TaskBuilder` replace `Action`, the `org.paramixel.api.action.Builder` interface, and the per-shape classes.
  `Task` is a sealed interface implemented by `Sequential` and `Parallel`; repetition is a `.repeat(RepeatPolicy)`
  setting on any task, not a third node kind.
- Hooks are ordinary methods referenced as method references or lambdas (`Hook`, `Condition`, `RepeatCondition`).
  There is no anchor class, no identifier-based hook annotation, and no reflective hook lookup; `step`, `before`,
  and `after` take a name plus a hook, or a `TaskSource` snapshot.
- Context state is typed: `Key<T>` constants replace string keys, `require`/`find` check the key's type, and `Binder` /
  `Bindings` let a fixture contribute its own plan parameters. `bind(key, value)` declares what already exists when the
  plan is built; `put`/`require`/`find`/`remove` manage runtime state. `put` or `remove` on a key name bound by `bind`
  throws `ContextException`. The framework never closes a stored value and never probes for `AutoCloseable`.
- `Sequential` / `Parallel` describe concurrency; `independent()` describes sequential failure continuation, and
  dependent is the default. A `Parallel` without `pool(...)` gets its own anonymous pool sized by `parallelism(n)` or
  `paramixel.parallelism`; a named pool is a shared run-wide budget whose capacity defaults to `paramixel.parallelism`.
- `RepeatPolicy` (bounded repetition with optional `until` predicate and `backoff`) and `RetryPolicy` (bounded
  re-attempt with `retryOn(Outcome...)` and `backoff`) are distinct, typed policies. A task may carry one or the other,
  not both.
- `onlyIf(Condition)`, `timeout`, `isolated`, `tags`, and opt-in `shuffle()` are settings of any task. The single run
  shuffle seed comes from `Runner.Builder.shuffle(long)` (or is generated) and is reported in `Result.shuffleSeed()`.
- Builder rules are enforced at the call site: `bind`, `before`, and every setting except `after` must precede the
  first `step(...)`, each may be called at most once, and snapshots are taken immediately. Violations throw
  `IllegalStateException` or `IllegalArgumentException` naming the method and task.
- Discovery uses `@Paramixel.TaskFactory`, `@Paramixel.BeforeRun`, and `@Paramixel.AfterRun`; methods are `public static`,
  take no parameters or one `Configuration`, and return a `TaskSource` (`Task` or any builder). A factory's
  `@Paramixel.Tag` values are appended to the root task's tags after builder tags, skipping duplicates.
- A pure compiler validates the plan and aggregates `Diagnostic`s before any task callback runs; `CompilationException`
  carries the collected diagnostics.
- A single-threaded scheduler with a worker pool replaces the previous engine: deterministic depth-first admission,
  non-blocking waits, explicit permit lifetimes, and deadlock protection.
- Timeouts are cooperative and reported honestly: a callback that ignores interruption produces a non-quiescent result
  with withheld cleanup and a non-zero exit code.
- `CANCELED` is distinct from `ABORTED`, and dependent sequences now stop on any non-passing outcome.
- Immutable `Result` / `TaskResult` / `PhaseResult` / `Failure` and `Diagnostic` replace mutable descriptors; listeners
  receive bounded, ordered `TaskEvent`s and diagnostics through `onDiagnostic`.
- `paramixel.failIfNoTests` and `paramixel.failureOnSkip` now default to `true`. An empty discovery's exit code follows
  `paramixel.failIfNoTests` alone.
- `paramixel.failFast` triggers only on a `FAILED` root task (timeouts included); deliberate skips, false conditions,
  and assumption aborts do not stop later roots.
- The Maven plugin honors `paramixel.properties` and `<properties>` values (including `paramixel.match.*`) for any
  parameter that is not explicitly set.
- A timeout or run cancellation runs the `after` tasks of every started descendant, even when the subtree is idle (for
  example during a retry backoff). A canceled retry or repeat delay ends at once and never starts the next attempt.
- XML and HTML reports replace characters that XML 1.0 forbids (such as ANSI escape codes in failure messages) with
  U+FFFD, and an unpaired surrogate in a message no longer prevents a report file from being written.
- A `@Paramixel.TaskFactory` method or a `@BeforeRun`/`@AfterRun` run hook that returns `null` is reported as a
  `FACTORY_SKIPPED` warning naming the method, and the warning is kept in the run diagnostics. A factory or hook whose
  `toTask()` returns `null` is reported as a `CompilationException`.
- A new `Diagnostic` type with a stable code, message, optional path, and optional hint is delivered through
  `Listener.onDiagnostic` and exposed by `CompilationException.diagnostics()` and `Result.diagnostics()`.
- Report files use schema version 3: run-level `shuffleSeed`, per-node `nodeType` (`TASK`/`ATTEMPT`), `attempt`,
  `attemptTotal`, `superseded`, `parameters`, `slot`, and `isolated`; the old `mode`, `bodyStatus`, and per-task
  `shuffleSeed` fields are removed.

**Breaking changes**

- The `org.paramixel.api.action` package and the mutable `Descriptor` tree are removed.
- `Context.instance(Class)` and string-keyed context access are removed; `Key<T>` and typed lookups replace them.
- Implicit closing of `AutoCloseable` fixtures is removed.
- Display paths (console lines, `TaskResult.path()`, `Context.path()`, `TaskEvent.path()`, report `path` fields) separate
  levels with ` > ` instead of ` / `.
- `Repeat`, `RepeatBuilder`, `ExecutionMode`, `PhaseHook`, `TaskCallback`, `CallbackAdapters`, `ThrowingRunnable`,
  `ThrowingConsumer`, the legacy resolver exception, `Status.Kind`, and `Selector.configured()` are removed.
- The identifier-based hook annotation and the before-all/after-all annotations are removed in favor of method
  references and `@Paramixel.BeforeRun` / `@Paramixel.AfterRun`.

See [Migrating from 6.x](guides/migration-6-to-7).

## 6.x

See the versioned documentation for 6.x releases.
