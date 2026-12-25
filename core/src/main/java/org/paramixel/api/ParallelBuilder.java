/*
 * Copyright (c) 2026-present Douglas Hoard
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.paramixel.api;

/**
 * Authors a {@link Parallel} task: direct children are eligible concurrently, bounded by a pool.
 *
 * <p>A parallel task has no {@code dependent}/{@code independent} policy: it is always
 * <em>attempt-all-unless-explicitly-canceled</em>. A failed sibling does not cancel other siblings; the group
 * aggregates the most severe outcome.
 *
 * <p>Each direct child of a parallel group owns its own context scope, so siblings never see each other's entries. A
 * fixture shared by several branches is published with {@code bind} on this group, and Paramixel cannot make it
 * thread-safe: guard shared state in the fixture, give each child its own entry, or declare an exclusive lock.
 *
 * <p>Without {@link #pool(Pool)} the task gets its own anonymous pool, unique to that node, whose capacity is
 * {@link #parallelism(int)} when set and the effective {@code paramixel.parallelism} value otherwise. A named pool is
 * a run-wide budget shared by every task that names it. {@code pool(...)} and {@code parallelism(...)} are mutually
 * exclusive.
 */
public final class ParallelBuilder extends TaskBuilder<ParallelBuilder> {

    ParallelBuilder(final String name) {
        super(TaskState.Kind.PARALLEL, name);
    }

    @Override
    ParallelBuilder self() {
        return this;
    }

    @Override
    Parallel newTask(final TaskState state) {
        return new Parallel(state);
    }

    /**
     * Sets the named concurrency pool of the direct children.
     *
     * <p>A named pool is a run-wide budget shared by every task that names it. Its capacity comes from
     * {@link Runner.Builder#pool(Pool, int)}, then {@code paramixel.parallelism.<name>}, then the effective
     * {@code paramixel.parallelism} value.
     *
     * @param pool the pool; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if {@code pool} is {@code null}
     * @throws IllegalStateException if {@code pool(...)} was called already, if {@code parallelism(...)} was called,
     *     or if {@code step(...)} was called
     */
    public ParallelBuilder pool(final Pool pool) {
        setPool(pool);
        return this;
    }

    /**
     * Sets the parallelism of this task's anonymous pool.
     *
     * <p>This is shorthand for sizing the node's own pool without naming it, so it can never clash with another pool.
     * The value must be at least one.
     *
     * @param parallelism the maximum number of direct children eligible concurrently; at least one
     * @return this builder
     * @throws IllegalArgumentException if {@code parallelism} is less than one
     * @throws IllegalStateException if {@code parallelism(...)} was called already, if {@code pool(...)} was called,
     *     or if {@code step(...)} was called
     */
    public ParallelBuilder parallelism(final int parallelism) {
        setParallelism(parallelism);
        return this;
    }

    /**
     * Builds the immutable parallel task.
     *
     * @return the immutable task; never {@code null}
     */
    @Override
    public Parallel build() {
        return (Parallel) newTask(toState());
    }
}
