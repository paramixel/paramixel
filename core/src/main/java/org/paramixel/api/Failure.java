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
 * One recorded failure of an execution occurrence or phase.
 *
 * <p>A task can record several failures: an operation failure remains primary, and later finalization failures are
 * retained as supplementary failures. The original stack trace is never replaced.
 *
 * <p>This type is read-only; the framework supplies the only implementation.
 */
public interface Failure {

    /**
     * Returns the phase name that failed.
     *
     * @return the phase name; never {@code null}
     */
    String phase();

    /**
     * Returns the human-readable description.
     *
     * @return the description; never {@code null}
     */
    String message();

    /**
     * Returns the cause, when one is available.
     *
     * @return the cause, or an empty optional
     */
    Optional<Throwable> throwable();

    /**
     * Returns whether this is the primary failure.
     *
     * @return {@code true} for the first failure of the occurrence
     */
    boolean isPrimary();
}
