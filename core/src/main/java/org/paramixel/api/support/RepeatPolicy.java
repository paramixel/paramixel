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

package org.paramixel.api.support;

import java.util.Objects;
import java.util.Optional;
import nonapi.org.paramixel.support.Policies;
import org.paramixel.api.RepeatCondition;

/**
 * An immutable repetition policy for a task.
 *
 * <p><strong>Repeat is not retry.</strong> Repetition runs the same task an intentional, bounded number of times —
 * for example to poll a service until it is ready — rather than re-attempting a failure. Each iteration is a distinct
 * attempt with its own result identity and timestamps, and a repeated task owns its context scope, so a fixture built
 * in its {@code before} task is rebuilt for every iteration and state written by one iteration never reaches the next.
 *
 * <p>Iteration always stops at {@link #maxIterations()}. It may also stop early when the optional {@code until}
 * predicate returns {@code true} for an iteration. A delay between iterations is configured with a {@link Backoff}.
 */
public final class RepeatPolicy {

    private final int maxIterations;
    private final RepeatCondition until;
    private final Backoff backoff;

    private RepeatPolicy(final int maxIterations, final RepeatCondition until, final Backoff backoff) {
        this.maxIterations = maxIterations;
        this.until = until;
        this.backoff = backoff;
    }

    /**
     * Returns a policy that repeats a fixed number of times with no delay and no stop predicate.
     *
     * @param maxIterations the number of iterations; between 1 and {@value Policies#MAX_ITERATIONS}
     * @return the policy; never {@code null}
     * @throws IllegalArgumentException if the bound is outside the accepted range
     */
    public static RepeatPolicy times(final int maxIterations) {
        return builder().maxIterations(maxIterations).build();
    }

    /**
     * Returns a builder.
     *
     * @return a new builder; never {@code null}
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Returns the iteration bound.
     *
     * @return the bound; at least one
     */
    public int maxIterations() {
        return maxIterations;
    }

    /**
     * Returns the optional stop predicate.
     *
     * @return the predicate, or empty when no predicate is configured; never {@code null}
     */
    public Optional<RepeatCondition> until() {
        return Optional.ofNullable(until);
    }

    /**
     * Returns the backoff schedule between iterations.
     *
     * @return the schedule; never {@code null}
     */
    public Backoff backoff() {
        return backoff;
    }

    @Override
    public String toString() {
        return "RepeatPolicy[maxIterations=" + maxIterations + ", until=" + until + ", backoff=" + backoff + "]";
    }

    /**
     * Builds {@link RepeatPolicy} instances.
     */
    public static final class Builder {

        private Integer maxIterations;
        private RepeatCondition until;
        private Backoff backoff = Backoff.fixed(java.time.Duration.ZERO);

        private Builder() {
            // Intentionally empty
        }

        /**
         * Sets the iteration bound. Repetition requires an explicit finite bound.
         *
         * @param maxIterations the bound; must be between 1 and {@value Policies#MAX_ITERATIONS}
         * @return this builder
         * @throws IllegalArgumentException if the bound is outside the accepted range
         */
        public Builder maxIterations(final int maxIterations) {
            if (maxIterations < 1 || maxIterations > Policies.MAX_ITERATIONS) {
                throw new IllegalArgumentException(
                        "maxIterations must be between 1 and " + Policies.MAX_ITERATIONS + ": " + maxIterations);
            }
            this.maxIterations = maxIterations;
            return this;
        }

        /**
         * Stops iterating when the supplied predicate returns {@code true}.
         *
         * @param until the predicate, receiving the context and the iteration status; must not be {@code null}
         * @return this builder
         * @throws NullPointerException if {@code until} is {@code null}
         */
        public Builder until(final RepeatCondition until) {
            this.until = Objects.requireNonNull(until, "until is null");
            return this;
        }

        /**
         * Sets the backoff schedule between iterations.
         *
         * @param backoff the schedule; must not be {@code null}
         * @return this builder
         * @throws NullPointerException if {@code backoff} is {@code null}
         */
        public Builder backoff(final Backoff backoff) {
            this.backoff = Objects.requireNonNull(backoff, "backoff is null");
            return this;
        }

        /**
         * Builds the policy.
         *
         * @return the immutable policy; never {@code null}
         * @throws IllegalStateException if no iteration bound was set
         */
        public RepeatPolicy build() {
            if (maxIterations == null) {
                throw new IllegalStateException("A repeat task requires an explicit maxIterations bound");
            }
            return new RepeatPolicy(maxIterations, until, backoff);
        }
    }
}
