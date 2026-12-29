---
title: Context
description: Per-occurrence execution metadata plus the per-scope typed state store.
---

# Context

```java
public interface Context {
    Configuration configuration();
    String runId();
    String occurrenceId();
    Optional<String> parentOccurrenceId();
    String name();
    String path();
    List<String> tags();
    Optional<String> cancellationReason();

    <T> T require(Key<T> key);
    <T> Optional<T> find(Key<T> key);
    <T> void put(Key<T> key, T value);
    void remove(Key<?> key);
}
```

A context belongs to one occurrence of one attempt. It exposes stable read-only identity metadata, the effective
configuration, and a mutable state store shared by every occurrence in the same **scope**.

## Typed keys

A `Key<T>` pairs a name with the exact type of the value stored under it:

```java
private static final Key<Environment> ENVIRONMENT = Key.of("environment", Environment.class);
private static final Key<Client> CLIENT = Key.of("client", Client.class);

private static void allocate(final Context context) {
    context.put(CLIENT, Client.start(context.require(ENVIRONMENT)));
}

private static void call(final Context context) {
    context.require(CLIENT).send(request);
}

private static void deallocate(final Context context) {
    context.find(CLIENT).ifPresent(Client::close);
}
```

Two keys are equal only when both name and type are equal. `toString()` returns the name so messages stay readable.
`require` and `find` check the stored value against the key's type; a missing entry or a type mismatch throws
`ContextException` naming the key and occurrence path (`find` returns an empty optional for a missing entry, but still
throws for a type mismatch).

## Scope state

A scope is created at the run root, at every direct child of a `Parallel` group, and at every task carrying `retry` or
`repeat`. Sequential descendants share the nearest enclosing scope, so a value stored by one step is visible to the next
sibling and to the group's `after` task; parallel siblings never see each other's entries. A scope is cleared when its
owner finishes.

- `require(key)` fails with `ContextException` when the entry is absent.
- `find(key)` returns an empty optional, which is what teardown after a partially completed `before` task should use.
- `put(key, value)` stores in the scope of the occurrence that writes it. Overwriting an earlier `put` of the same
  full key is allowed; storing a key whose name is bound by `bind` in scope throws `ContextException` rather than
  overriding a plan parameter.
- A write from an attempt that was already superseded by a timeout, cancellation, or an uncooperative hook is
  discarded, so an abandoned hook cannot contaminate the next attempt.
- `remove(key)` drops a stored entry early. Removing an absent entry is not an error; removing a key whose name is
  bound by `bind` throws `ContextException`.
- The framework never closes a stored value and never probes for `AutoCloseable`. Close resources in `after`; anything
  left when the scope ends is dropped for you.

## Stored values versus bindings

`put` and `bind` answer different questions, and only one of them is reported:

| | `bind(key, value)` | `put(key, value)` |
| --- | --- | --- |
| What it holds | Data that already exists when the plan is built | A resource created while the test runs |
| Where it lives | The declaring node's subtree | The scope of the occurrence that writes it |
| Reported | Yes: a plan parameter in report files | Never |
| Relations | A binding is visible downward and cannot be overridden or removed by `put`/`remove` | A runtime entry, separate from bindings |

A binding is visible from its node downward, nearest declaration first; a child that declares a binding with the same
name shadows the ancestor's value inside its own subtree only. Names must be unique on one node, and a key's type is
checked on every typed lookup.
