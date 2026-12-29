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
 * An executable action invoked by the runtime: a leaf hook that a step, a {@code before} slot, or an {@code after}
 * slot runs.
 *
 * <p>A hook is a method reference or a lambda, so the compiler checks its signature and refactoring works across the
 * codebase. A hook may declare checked exceptions; a thrown exception classifies the leaf's outcome exactly as any
 * other failure.
 *
 * <p>Implementations must be safe for the concurrency the definition asks for. A hook on a direct child of a
 * {@code Parallel} task may run concurrently with its siblings; they share no context scope, but they can read the
 * same bound values.
 */
@FunctionalInterface
public interface Hook {

    /**
     * Runs the hook.
     *
     * @param context the execution context of the occurrence; never {@code null}
     * @throws Throwable if the hook fails
     */
    void run(Context context) throws Throwable;
}
