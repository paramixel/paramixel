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
 * A built sequential task: its direct children run one at a time in resolved order.
 *
 * <p>This is the immutable result of {@link SequentialBuilder#build()}. Only a sequential node carries the
 * failure-continuation policy: {@link #independent()} is {@code false} by default (dependent), and
 * {@link SequentialBuilder#independent()} selects attempt-every-child instead.
 *
 * @see SequentialBuilder
 */
public final class Sequential extends AbstractTask implements Task {

    Sequential(final TaskState state) {
        super(state);
    }

    /**
     * Starts a sequential builder.
     *
     * @param name the task name; must not be blank
     * @return a sequential builder; never {@code null}
     * @throws NullPointerException if {@code name} is {@code null}
     * @throws IllegalArgumentException if {@code name} is blank or longer than 512 characters
     */
    public static SequentialBuilder builder(final String name) {
        return new SequentialBuilder(name);
    }

    /**
     * Returns whether every eligible direct child is attempted even after a non-passing sibling.
     *
     * @return {@code true} when the sequence is independent; {@code false} for the default dependent policy
     */
    public boolean independent() {
        return state().independent();
    }
}
