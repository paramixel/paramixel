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
 * The lifecycle phases reported by Paramixel.
 *
 * <p>The order of the constants is the normal phase order of a task occurrence:
 * {@code ADMITTED → CONDITION → BEFORE → CHILDREN → AFTER → TERMINAL}.
 * A task without a phase skips it. A {@code CONDITION} phase is reported only when the task declares a condition, and a
 * {@code TIMEOUT} event is reported only when a cooperative timeout expires.
 *
 * <p>A leaf task runs its hook in the {@code CHILDREN} phase, where a non-leaf task runs its children. A {@code BEFORE}
 * or {@code AFTER} slot is always a task: it is reported as an occurrence under its owner whose slot is
 * {@link TaskResult.Slot#BEFORE} or {@link TaskResult.Slot#AFTER}, and that occurrence carries its own phases.
 */
public enum TaskPhase {

    /** The occurrence acquired its admission requirements and started. */
    ADMITTED,

    /** A runtime condition of the task was evaluated. */
    CONDITION,

    /** The {@code before} task of the occurrence completed. */
    BEFORE,

    /** A cooperative timeout expired for the task's subtree. */
    TIMEOUT,

    /** The task's direct child group ran, or the hook of a leaf task ran. */
    CHILDREN,

    /** The {@code after} task of the occurrence completed. */
    AFTER,

    /** The task reached its terminal status. */
    TERMINAL
}
