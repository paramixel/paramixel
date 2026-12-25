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
 * A stop predicate for a repeated task, consulted after an iteration completes.
 *
 * <p>The predicate receives the context of the repeated task and the iteration's status. It returns {@code true} to
 * stop repeating after the iteration that just finished; returning {@code false} starts the next iteration unless the
 * iteration bound has been reached.
 */
@FunctionalInterface
public interface RepeatCondition {

    /**
     * Returns whether to stop repeating after the iteration that just finished.
     *
     * @param context the execution context of the repeated task; never {@code null}
     * @param status the status of the iteration that just finished; never {@code null}
     * @return {@code true} to stop repeating
     * @throws Throwable if the predicate fails
     */
    boolean test(Context context, Status status) throws Throwable;
}
