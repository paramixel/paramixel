---
title: TaskBuilder
description: The typed authoring surface for binds, hooks, children, and policies.
---

# TaskBuilder

```java
public abstract class TaskBuilder<S extends TaskBuilder<S>> implements TaskSource {
    public <T> S bind(Key<T> key, T value);
    public S bind(Binder binder);

    public S before(String name, Hook hook);
    public S before(TaskSource task);
    public S after(String name, Hook hook);
    public S after(TaskSource task);

    public S step(String name, Hook hook);
    public S step(TaskSource task);

    public S onlyIf(Condition condition);
    public S tags(String... tags);
    public S shuffle();
    public S timeout(Duration timeout);
    public S retry(RetryPolicy policy);
    public S repeat(RepeatPolicy policy);
    public S isolated(String lockName);

    public abstract Task build();
    @Override public final Task toTask() { return build(); }
}

public final class SequentialBuilder extends TaskBuilder<SequentialBuilder> {
    public SequentialBuilder independent();
    @Override public Sequential build();
}

public final class ParallelBuilder extends TaskBuilder<ParallelBuilder> {
    public ParallelBuilder pool(Pool pool);
    public ParallelBuilder parallelism(int parallelism);
    @Override public Parallel build();
}
```

Hooks, conditions, and repeat predicates are functional interfaces in the same package:

| Interface | Signature | Used by |
| --- | --- | --- |
| `Hook` | `void run(Context context) throws Throwable` | `step`, `before`, `after` |
| `Condition` | `boolean test(Context context) throws Throwable` | `onlyIf` |
| `RepeatCondition` | `boolean test(Context context, Status status) throws Throwable` | `RepeatPolicy.Builder.until` |

Pass a method reference (`MyTest::check`) or a lambda (`context -> ...`); both are ordinary Java with no reflective
lookup. Method references are recommended because they are findable by name and checked at compile time.

## The node grammar

Every node is built in this order:

```
bind* / settings / before  →  step*  →  after
```

`bind`, `before`, and every setting except `after` must be called before the first `step(...)`; `after` may be called
at any time. At execution a node runs its condition (when declared), seeds its bindings, runs its `before` task, runs
its children (or its own hook for a leaf), and finally runs its `after` task. A node with no hook, children, `before`,
`after`, or `onlyIf` is a no-op and the compiler reports an `EMPTY_TASK` warning.

```java
Sequential.builder("ScenarioTest")
        .bind(ENVIRONMENT, environment)
        .before("start", ScenarioTest::start)
        .step(Sequential.builder("checks").step("health", ScenarioTest::health))
        .after("stop", ScenarioTest::stop);
```

## Composing several setup or cleanup phases

Each slot holds one `TaskSource`, so several phases are composed into a subtree rather than repeated:

```java
// two setup phases, in order
.before(Sequential.builder("setup")
        .step("start-db", MySuite::startDatabase)
        .step("start-app", MySuite::startApplication))

// two cleanup phases, keeping reverse order and run-all behavior
.after(Sequential.builder("cleanup")
        .independent()
        .step("stop-app", MySuite::stopApplication)
        .step("stop-db", MySuite::stopDatabase))
```

A `Sequential` cleanup subtree is dependent by default, so a failing cleanup step skips the later ones;
`independent()` is how a cleanup that must always finish declares itself.

## Bound values versus runtime state

`bind` and `put` are deliberately different:

| | `bind(key, value)` | `put(key, value)` |
| --- | --- | --- |
| When the value exists | Before the plan is built | While the test runs |
| Where it is declared | On the node, visible to its subtree | In the scope of the occurrence that writes it |
| Reported | Yes, as a plan parameter | Never |
| Accepts a lambda or supplier | No; and a `Binder` runs immediately | Not applicable: the value is passed in already created |

A value that only exists while the test runs — a started container, a client, a temporary directory — is created in the
`before` slot and stored with `put`:

```java
private static final Key<Environment> ENVIRONMENT = Key.of("environment", Environment.class);
private static final Key<Client> CLIENT = Key.of("client", Client.class);

Sequential.builder("scenario")
        .bind(ENVIRONMENT, environment)
        .before("set-up", MyTest::setUp)
        .step("check", MyTest::check)
        .after("tear-down", MyTest::tearDown);

private static void setUp(final Context context) throws Exception {
    final var client = Client.start(context.require(ENVIRONMENT));
    context.put(CLIENT, client);
}
```

A `Binder` is a reusable contributor of bound values:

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

`bind(Binder)` invokes `bindTo` immediately, inside the call, and an exception the binder throws propagates unchanged.
Bind only values that already exist when the plan is built.

## Builder rules

1. **Null checks.** Every argument must be non-null (`NullPointerException` naming the parameter).
2. **Names.** Task, step, before, and after names must be nonblank and at most 512 characters. Sibling step names do
   not need to be unique.
3. **Snapshots.** `step`, `before`, and `after` call `toTask()` immediately and store the resulting immutable `Task`.
   Changing a builder after passing it has no effect on the parent. Passing the same builder twice is allowed and
   yields two equal snapshots.
4. **Once-only.** `before`, `after`, `onlyIf`, `tags`, `shuffle`, `timeout`, `retry`, `repeat`, `isolated`,
   `independent`, `pool`, and `parallelism` may each be called at most once per builder. A second call throws
   `IllegalStateException` naming the method and the task.
5. **Ordering.** `bind`, `before`, and every setting except `after` must be called before the first `step(...)`. A call
   after a step throws `IllegalStateException`, for example
   `Task 'suite': timeout(...) must be called before the first step(...)`. `after(...)` may be called at any time.
6. **Bind duplicates.** Binding the same key twice on one node throws `IllegalArgumentException`, whether through
   `bind(key, value)` or a `Binder`. Two keys with the same name and different types are also a duplicate; names must
   be unique per node.
7. **Binder timing.** `bind(Binder)` calls `binder.bindTo(...)` immediately. Exceptions propagate unchanged.
8. **Parallel capacity.** `pool(...)` and `parallelism(...)` are mutually exclusive, and `parallelism` must be at
   least one.
9. **retry + repeat.** A task may not carry both `retry` and `repeat`; the compiler rejects it with
   `RETRY_AND_REPEAT`.
10. **Repeated builds.** `build()` may be called more than once and returns equal immutable snapshots. It performs no
    user work.

## Compile-time guidance

- `.independent()` exists only on `SequentialBuilder`; `dependent()` does not exist, because dependent is the default.
- `Parallel.builder(name).pool(Pool.named("x"))` or `.parallelism(n)` selects capacity; the old two-argument builder
  form does not compile.
- There is no `body(...)`, `mode()`, `shuffle(long)`, or anchor class argument.
- Hook identifiers are gone: every hook is a typed method reference or lambda, so an unknown hook or missing anchor is
  a compile error rather than a compile-time plan diagnostic.

## Next

- [Named builders](../api/named-builders) — `Sequential` and `Parallel` views.
- [Result](../api/result) — what a run produces.
