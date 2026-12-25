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

import java.util.List;

/**
 * The outcome of one phase of an execution occurrence.
 *
 * <p>Phase results are retained separately so a report can show that a hook passed while a finalizer failed, or that
 * a {@code before} task stopped later phases.
 *
 * <p>This type is read-only; the framework supplies the only implementation.
 */
public interface PhaseResult {

    /**
     * Returns the phase.
     *
     * @return the phase; never {@code null}
     */
    TaskPhase phase();

    /**
     * Returns the phase instance name.
     *
     * @return the name; never {@code null}
     */
    String name();

    /**
     * Returns the status.
     *
     * @return the status; never {@code null}
     */
    Status status();

    /**
     * Returns the failures of this phase.
     *
     * @return the immutable, ordered failures; never {@code null}
     */
    List<Failure> failures();
}
