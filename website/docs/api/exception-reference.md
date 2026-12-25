---
title: Exceptions
description: Framework exceptions and the signals that shape task status.
---

# Exceptions

All framework exceptions extend `ParamixelException`.

| Exception | Meaning |
| --- | --- |
| `ConfigurationException` | Invalid or unloadable configuration; thrown before any test code runs |
| `CompilationException` | Invalid definition, plan, or discovered method shape; carries the collected `Diagnostic` list |
| `ContextException` | A requested typed key is missing or holds a different type, or `put`/`remove` targets a bound key name |
| `FailException` | Author-signaled failure (`FAILED`) |
| `SkipException` | Author-signaled skip (`SKIPPED`) |
| `AbortException` | Author-signaled assumption abort (`ABORTED`) |

`FailException`, `SkipException`, and `AbortException` have private constructors and static factory methods, intended
to be thrown at the call site:

```java
throw FailException.fail("unexpected payload");
throw SkipException.skip("not applicable");
throw AbortException.abort("precondition");
```

Each also accepts a message and a cause.

## Status mapping

Any other throwable from a callback is recorded as `FAILED` with its original cause. Cancellation-driven interruption is
recorded as `CANCELED`; a timeout expiry is `FAILED` with an explicit timeout reason. Unrecoverable VM errors
(`VirtualMachineError` other than `StackOverflowError`) are recorded, abort the run, and are rethrown to the caller.

## Framework versus test failures

`Result.failures()` carries run-level infrastructure failures, `Result.diagnostics()` carries warnings and listener
failures, and `CompilationException.diagnostics()` exposes plan diagnostics. An infrastructure defect is never reported
as a passing test, even when both cases exit non-zero.
