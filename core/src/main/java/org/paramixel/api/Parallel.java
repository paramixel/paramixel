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

import java.util.Optional;
import java.util.OptionalInt;

/**
 * A built parallel task: its direct children are eligible concurrently, bounded by a pool.
 *
 * <p>This is the immutable result of {@link ParallelBuilder#build()}. A parallel node has no
 * {@code dependent}/{@code independent} policy: it is always <em>attempt-all-unless-explicitly-canceled</em>. Each
 * direct child owns its own context scope, so siblings never see each other's entries. A fixture shared by several
 * branches is published with {@code bind} on this node, and Paramixel cannot make it thread-safe: guard shared state in
 * the fixture, give each child its own entry, or declare an exclusive lock.
 *
 * <p>A parallel task without {@link #pool()} gets its own anonymous pool, unique to this node, so it can never clash
 * with another pool. Its capacity is {@link #parallelism()} when set, otherwise the effective
 * {@code paramixel.parallelism} value.
 *
 * @see ParallelBuilder
 */
public final class Parallel extends AbstractTask implements Task {

    Parallel(final TaskState state) {
        super(state);
    }

    /**
     * Starts a parallel builder.
     *
     * @param name the task name; must not be blank
     * @return a parallel builder; never {@code null}
     * @throws NullPointerException if {@code name} is {@code null}
     * @throws IllegalArgumentException if {@code name} is blank or longer than 512 characters
     */
    public static ParallelBuilder builder(final String name) {
        return new ParallelBuilder(name);
    }

    /**
     * Returns the named concurrency pool of the direct children.
     *
     * @return the pool, or an empty optional when the task uses an anonymous pool
     */
    public Optional<Pool> pool() {
        return Optional.ofNullable(state().pool());
    }

    /**
     * Returns the explicit parallelism of the direct children.
     *
     * @return the parallelism, or an empty optional when no explicit parallelism is set
     */
    public OptionalInt parallelism() {
        final var value = state().parallelism();
        return value == null ? OptionalInt.empty() : OptionalInt.of(value);
    }
}
