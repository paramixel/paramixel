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

import java.util.Collection;
import java.util.Objects;

/**
 * The terminal outcome of an execution occurrence, phase, or attempt.
 *
 * <p>Two outcomes are easy to confuse and are deliberately distinct:
 *
 * <ul>
 *   <li>{@link #ABORTED} — the test code decided that a precondition or assumption did not hold
 *       ({@link org.paramixel.api.exception.AbortException}). The task is not a failure and not a cancellation.</li>
 *   <li>{@link #CANCELED} — the run, a shutdown, or a timeout on an enclosing task stopped this task cooperatively.
 *       The task never produced a verdict of its own. A task whose own timeout expires is {@link #FAILED} with an
 *       explicit timeout reason; only its descendants are {@link #CANCELED}.</li>
 * </ul>
 *
 * <p>Aggregation uses the fixed severity order {@code FAILED > CANCELED > ABORTED > SKIPPED > PASSED}
 * (see {@link #mostSevere(Collection)}).
 */
public enum Outcome {

    /** Every required phase succeeded. */
    PASSED(1),

    /** Deliberately not executed: condition false, dependency unsatisfied, selection, or stop policy. */
    SKIPPED(2),

    /** An assumption or precondition abort signal ({@link org.paramixel.api.exception.AbortException}). */
    ABORTED(3),

    /** Cooperative cancellation or run shutdown; also the descendants of a task whose timeout expired. */
    CANCELED(4),

    /** An operation, validation-at-runtime, timeout, or finalization failed. */
    FAILED(5);

    private final int severity;

    Outcome(final int severity) {
        this.severity = severity;
    }

    /**
     * Returns the aggregation severity of this outcome.
     *
     * @return the severity; higher values are more severe
     */
    public int severity() {
        return severity;
    }

    /**
     * Returns the most severe outcome of the supplied outcomes.
     *
     * <p>Empty input yields {@link #PASSED}.
     *
     * @param outcomes the outcomes to aggregate; must not be {@code null} and must not contain {@code null}
     * @return the most severe outcome; never {@code null}
     * @throws NullPointerException if the collection or an element is {@code null}
     */
    public static Outcome mostSevere(final Collection<Outcome> outcomes) {
        Objects.requireNonNull(outcomes, "outcomes is null");
        var result = PASSED;
        for (Outcome outcome : outcomes) {
            Objects.requireNonNull(outcome, "outcome is null");
            if (outcome.severity > result.severity) {
                result = outcome;
            }
        }
        return result;
    }
}
