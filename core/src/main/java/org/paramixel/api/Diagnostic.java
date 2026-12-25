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

/**
 * One validation finding or run diagnostic.
 *
 * <p>Diagnostics are collected rather than thrown one at a time, so one definition review can list every independent
 * problem. An error prevents execution; a warning does not. Run-level diagnostics, such as an unknown configuration
 * key or an infrastructure note, are reported with {@link Severity#WARNING} and a stable code.
 */
public interface Diagnostic {

    /**
     * Diagnostic severity.
     */
    enum Severity {

        /** The plan is invalid and must not execute. */
        ERROR,

        /** The plan may execute, or the run completed, but the author should review the finding. */
        WARNING
    }

    /**
     * Returns the severity.
     *
     * @return the severity; never {@code null}
     */
    Severity severity();

    /**
     * Returns the stable rule identifier.
     *
     * @return the code; never {@code null}
     */
    String code();

    /**
     * Returns the description.
     *
     * @return the message; never {@code null}
     */
    String message();

    /**
     * Returns the task path, or an empty string for a run-level diagnostic.
     *
     * @return the path; never {@code null}
     */
    String path();

    /**
     * Returns the repair hint.
     *
     * @return the hint, or an empty optional when none is available
     */
    Optional<String> hint();
}
