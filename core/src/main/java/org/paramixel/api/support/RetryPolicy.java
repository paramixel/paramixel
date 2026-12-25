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

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import nonapi.org.paramixel.support.Policies;
import org.paramixel.api.Outcome;

/**
 * An immutable retry policy for a task.
 *
 * <p><strong>Retry is not repeat.</strong> A retry re-attempts the same task only after a non-success outcome that the
 * policy names, up to a finite attempt limit, and never concurrently. A retried task owns its context scope, so each
 * attempt starts with an empty scope: a fixture built in its {@code before} task is rebuilt, and its {@code after}
 * task runs before the next attempt begins. Entries inherited from an enclosing scope stay visible, and an ancestor's
 * scope is never reconstructed.
 *
 * <p>The trigger set defaults to {@link Outcome#FAILED} only and may contain only the outcomes in
 * {@link Policies#RETRYABLE_OUTCOMES}: {@link Outcome#FAILED} and {@link Outcome#SKIPPED}. A passing outcome is never
 * re-attempted, and run cancellation and assumption aborts are never retried automatically, so a policy can neither
 * turn a pass into a later failure nor silently mask an intentional stop.
 *
 * <p>Instances are immutable and safe to share.
 */
public final class RetryPolicy {

    private final int maxAttempts;
    private final Set<Outcome> retryOn;
    private final Backoff backoff;

    private RetryPolicy(final int maxAttempts, final Set<Outcome> retryOn, final Backoff backoff) {
        this.maxAttempts = maxAttempts;
        this.retryOn = Set.copyOf(retryOn);
        this.backoff = backoff;
    }

    /**
     * Returns a policy with the supplied attempt limit, retrying only {@code FAILED} outcomes with no delay.
     *
     * @param maxAttempts the total number of attempts including the first; must be between 1 and
     *     {@value Policies#MAX_ATTEMPTS}
     * @return the policy; never {@code null}
     * @throws IllegalArgumentException if {@code maxAttempts} is outside the accepted range
     */
    public static RetryPolicy attempts(final int maxAttempts) {
        return builder().maxAttempts(maxAttempts).build();
    }

    /**
     * Returns a retry policy builder.
     *
     * @return a new builder; never {@code null}
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Returns the total attempt limit.
     *
     * @return the attempt limit; at least one
     */
    public int maxAttempts() {
        return maxAttempts;
    }

    /**
     * Returns the triggering outcomes.
     *
     * @return the immutable trigger set; never {@code null}
     */
    public Set<Outcome> retryOn() {
        return retryOn;
    }

    /**
     * Returns the backoff schedule between attempts.
     *
     * @return the schedule; never {@code null}
     */
    public Backoff backoff() {
        return backoff;
    }

    @Override
    public String toString() {
        return "RetryPolicy[maxAttempts=" + maxAttempts + ", retryOn=" + retryOn + ", backoff=" + backoff + "]";
    }

    /**
     * Builds {@link RetryPolicy} instances.
     */
    public static final class Builder {

        private int maxAttempts = 1;
        private final EnumSet<Outcome> retryOn = EnumSet.of(Outcome.FAILED);
        private Backoff backoff = Backoff.fixed(java.time.Duration.ZERO);

        private Builder() {
            // Intentionally empty
        }

        /**
         * Sets the total attempt limit.
         *
         * @param maxAttempts the limit including the first attempt; must be between 1 and
         *     {@value Policies#MAX_ATTEMPTS}
         * @return this builder
         * @throws IllegalArgumentException if the limit is outside the accepted range
         */
        public Builder maxAttempts(final int maxAttempts) {
            if (maxAttempts < 1 || maxAttempts > Policies.MAX_ATTEMPTS) {
                throw new IllegalArgumentException(
                        "maxAttempts must be between 1 and " + Policies.MAX_ATTEMPTS + ": " + maxAttempts);
            }
            this.maxAttempts = maxAttempts;
            return this;
        }

        /**
         * Replaces the trigger set.
         *
         * @param outcomes the outcomes that trigger a retry; must not be {@code null} or empty, and each outcome must
         *     be one of {@link Policies#RETRYABLE_OUTCOMES}
         * @return this builder
         * @throws NullPointerException if {@code outcomes} or an element is {@code null}
         * @throws IllegalArgumentException if no outcome is supplied or an outcome is not retryable
         */
        public Builder retryOn(final Outcome... outcomes) {
            Objects.requireNonNull(outcomes, "outcomes is null");
            if (outcomes.length == 0) {
                throw new IllegalArgumentException("retryOn requires at least one outcome");
            }
            var replacement = EnumSet.noneOf(Outcome.class);
            for (Outcome outcome : outcomes) {
                requireRetryable(outcome);
                replacement.add(outcome);
            }
            retryOn.clear();
            retryOn.addAll(replacement);
            return this;
        }

        /**
         * Sets the backoff schedule.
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
         */
        public RetryPolicy build() {
            return new RetryPolicy(maxAttempts, Collections.unmodifiableSet(retryOn.clone()), backoff);
        }

        private static void requireRetryable(final Outcome outcome) {
            Objects.requireNonNull(outcome, "outcome is null");
            if (!Policies.RETRYABLE_OUTCOMES.contains(outcome)) {
                throw new IllegalArgumentException(
                        "A retry policy may only retry " + Policies.RETRYABLE_OUTCOMES + ", not " + outcome);
            }
        }
    }
}
