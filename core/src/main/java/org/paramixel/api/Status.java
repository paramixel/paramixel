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
import java.util.Optional;

/**
 * The terminal outcome of one execution occurrence, phase, or attempt, with an optional human-readable reason and an
 * optional throwable.
 *
 * <p>A status holds an {@link Outcome} only; in-flight lifecycle position is reported by
 * {@link TaskEvent#phase()} and {@link TaskResult#phases()}. Instances are immutable; compare with
 * {@link #outcome()} rather than with message-carrying instances, because a status that carries a message is not equal
 * to the message-free status for the same outcome.
 *
 * <p>Two outcomes are easy to confuse and are deliberately distinct:
 *
 * <ul>
 *   <li>{@link Outcome#ABORTED} — the test code decided that a precondition or assumption did not hold
 *       ({@link org.paramixel.api.exception.AbortException}). The task is not a failure and not a cancellation.</li>
 *   <li>{@link Outcome#CANCELED} — the run, a shutdown, or a timeout on an enclosing task stopped this task
 *       cooperatively. The task never produced a verdict of its own. A task whose own timeout expires is
 *       {@link Outcome#FAILED} with an explicit timeout reason; only its descendants are {@link Outcome#CANCELED}.</li>
 * </ul>
 *
 * <p>Aggregation uses the fixed severity order {@code FAILED > CANCELED > ABORTED > SKIPPED > PASSED}
 * (see {@link #mostSevere(Collection)}).
 */
public final class Status {

    private final Outcome outcome;
    private final String message;
    private final Throwable throwable;

    private Status(final Outcome outcome, final String message, final Throwable throwable) {
        this.outcome = Objects.requireNonNull(outcome, "outcome is null");
        this.message = message;
        this.throwable = throwable;
    }

    /**
     * Creates a {@code PASSED} status.
     *
     * @return the status; never {@code null}
     */
    public static Status passed() {
        return new Status(Outcome.PASSED, null, null);
    }

    /**
     * Creates a {@code SKIPPED} status.
     *
     * @param message the reason; must not be {@code null}
     * @return the status; never {@code null}
     * @throws NullPointerException if {@code message} is {@code null}
     */
    public static Status skipped(final String message) {
        return new Status(Outcome.SKIPPED, Objects.requireNonNull(message, "message is null"), null);
    }

    /**
     * Creates a {@code SKIPPED} status carrying a throwable.
     *
     * @param message the reason; must not be {@code null}
     * @param throwable the cause; must not be {@code null}
     * @return the status; never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    public static Status skipped(final String message, final Throwable throwable) {
        return new Status(
                Outcome.SKIPPED,
                Objects.requireNonNull(message, "message is null"),
                Objects.requireNonNull(throwable, "throwable is null"));
    }

    /**
     * Creates an {@code ABORTED} status.
     *
     * @param message the reason; must not be {@code null}
     * @return the status; never {@code null}
     * @throws NullPointerException if {@code message} is {@code null}
     */
    public static Status aborted(final String message) {
        return new Status(Outcome.ABORTED, Objects.requireNonNull(message, "message is null"), null);
    }

    /**
     * Creates an {@code ABORTED} status carrying a throwable.
     *
     * @param message the reason; must not be {@code null}
     * @param throwable the cause; must not be {@code null}
     * @return the status; never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    public static Status aborted(final String message, final Throwable throwable) {
        return new Status(
                Outcome.ABORTED,
                Objects.requireNonNull(message, "message is null"),
                Objects.requireNonNull(throwable, "throwable is null"));
    }

    /**
     * Creates a {@code CANCELED} status.
     *
     * @param message the reason; must not be {@code null}
     * @return the status; never {@code null}
     * @throws NullPointerException if {@code message} is {@code null}
     */
    public static Status canceled(final String message) {
        return new Status(Outcome.CANCELED, Objects.requireNonNull(message, "message is null"), null);
    }

    /**
     * Creates a {@code CANCELED} status carrying a throwable.
     *
     * @param message the reason; must not be {@code null}
     * @param throwable the cause; must not be {@code null}
     * @return the status; never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    public static Status canceled(final String message, final Throwable throwable) {
        return new Status(
                Outcome.CANCELED,
                Objects.requireNonNull(message, "message is null"),
                Objects.requireNonNull(throwable, "throwable is null"));
    }

    /**
     * Creates a {@code FAILED} status.
     *
     * @param message the reason; must not be {@code null}
     * @return the status; never {@code null}
     * @throws NullPointerException if {@code message} is {@code null}
     */
    public static Status failed(final String message) {
        return new Status(Outcome.FAILED, Objects.requireNonNull(message, "message is null"), null);
    }

    /**
     * Creates a {@code FAILED} status carrying a throwable.
     *
     * @param message the reason; must not be {@code null}
     * @param throwable the cause; must not be {@code null}
     * @return the status; never {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    public static Status failed(final String message, final Throwable throwable) {
        return new Status(
                Outcome.FAILED,
                Objects.requireNonNull(message, "message is null"),
                Objects.requireNonNull(throwable, "throwable is null"));
    }

    /**
     * Returns the most severe status of the supplied statuses.
     *
     * <p>Empty input yields {@link #passed()}: a task with no recorded phases has nothing to fail. The message and
     * throwable of the returned status are taken from the first status that has the winning outcome.
     *
     * @param statuses the statuses to aggregate; must not be {@code null} and must not contain {@code null}
     * @return the most severe status; never {@code null}
     * @throws NullPointerException if the collection or an element is {@code null}
     */
    public static Status mostSevere(final Collection<Status> statuses) {
        Objects.requireNonNull(statuses, "statuses is null");
        var result = Status.passed();
        for (Status status : statuses) {
            Objects.requireNonNull(status, "status is null");
            if (status.outcome.severity() > result.outcome.severity()) {
                result = status;
            }
        }
        return result;
    }

    /**
     * Returns the outcome.
     *
     * @return the outcome; never {@code null}
     */
    public Outcome outcome() {
        return outcome;
    }

    /**
     * Returns whether the outcome succeeded.
     *
     * @return {@code true} for {@link Outcome#PASSED}
     */
    public boolean isPassed() {
        return outcome == Outcome.PASSED;
    }

    /**
     * Returns whether the outcome was skipped.
     *
     * @return {@code true} for {@link Outcome#SKIPPED}
     */
    public boolean isSkipped() {
        return outcome == Outcome.SKIPPED;
    }

    /**
     * Returns whether the outcome was an assumption abort.
     *
     * @return {@code true} for {@link Outcome#ABORTED}
     */
    public boolean isAborted() {
        return outcome == Outcome.ABORTED;
    }

    /**
     * Returns whether the outcome was canceled.
     *
     * @return {@code true} for {@link Outcome#CANCELED}
     */
    public boolean isCanceled() {
        return outcome == Outcome.CANCELED;
    }

    /**
     * Returns whether the outcome failed.
     *
     * @return {@code true} for {@link Outcome#FAILED}
     */
    public boolean isFailed() {
        return outcome == Outcome.FAILED;
    }

    /**
     * Returns the reason, when one is available.
     *
     * @return the reason, or an empty optional
     */
    public Optional<String> message() {
        return Optional.ofNullable(message);
    }

    /**
     * Returns the throwable, when one is available.
     *
     * @return the throwable, or an empty optional
     */
    public Optional<Throwable> throwable() {
        return Optional.ofNullable(throwable);
    }

    @Override
    public String toString() {
        return message == null ? outcome.name() : outcome.name() + " (" + message + ")";
    }

    @Override
    public boolean equals(final Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Status other)) {
            return false;
        }
        return outcome == other.outcome && Objects.equals(message, other.message);
    }

    @Override
    public int hashCode() {
        return Objects.hash(outcome, message);
    }
}
