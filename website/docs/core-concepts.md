---
title: Core Concepts
description: Definitions, occurrences, attempts, and results.
---

# Core Concepts

Paramixel separates four things that are easy to conflate:

| Concept | What it is |
| --- | --- |
| **Definition** | An immutable `Task` tree you author once and may reuse |
| **Occurrence** | One placement of a definition in a compiled plan, with its own identity and scope |
| **Attempt** | One execution attempt of an occurrence; retry and repeat create more than one |
| **Result** | An immutable snapshot of what happened |

## The tree

Definitions form an ordered containment tree of `Sequential` and `Parallel` nodes. The compiler lowers it into
scheduling edges and resource requirements: an ordered child group, gates for conditions and slots, and finalizers
attached to their owning task. The scheduler never lets a parent finish while its children or finalizers are live.

## Building and compiling are free

Building and compiling do not execute lifecycle callbacks or runtime conditions. Discovery invokes factory and run-hook
providers to obtain definitions before plan compilation. Bound values are rendered into report parameters when a
definition is built.

- A definition can be validated without executing task callbacks.
- A definition can be reused across runs and runner instances.
- A plan validation failure means task callbacks did not run; discovery providers may already have been called.

## Execution

Occurrences are admitted in deterministic depth-first order subject to resource eligibility. `Pool`s bound how many
children of a parallel group are alive at once; exclusive locks serialize groups; waiting never occupies a worker.

## Outcomes

`Result.status()` is the semantic aggregate `Status` over `Outcome`. `Result.exitCode()` applies the configured mapping.
`Result.isQuiescent()` is `false` only when a callback ignored cooperative cancellation, in which case cleanup was
withheld and the run is not reported as cleanly finalized.

Continue with:

- [Tasks](core-concepts/tasks)
- [Lifecycle and scope](core-concepts/elements)
- [Discovery](core-concepts/discovery)
- [Data-driven testing](core-concepts/data-driven-testing)
