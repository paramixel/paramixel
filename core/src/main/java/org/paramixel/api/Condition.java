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
 * A runtime condition that gates a task's normal work.
 *
 * <p>The condition runs once per attempt, on a worker thread, before the task's {@code before} slot. A {@code false}
 * result skips the task's normal work and records the reason {@code "condition was false"}; a thrown exception fails
 * the task with its classification.
 */
@FunctionalInterface
public interface Condition {

    /**
     * Tests the condition.
     *
     * @param context the execution context of the occurrence; never {@code null}
     * @return {@code true} when the task's normal work should run
     * @throws Throwable if the condition fails
     */
    boolean test(Context context) throws Throwable;
}
