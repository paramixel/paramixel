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

package nonapi.org.paramixel.support;

import java.time.Duration;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import org.paramixel.api.Context;
import org.paramixel.api.Outcome;
import org.paramixel.api.Status;
import org.paramixel.api.support.RepeatPolicy;
import org.paramixel.api.support.RetryPolicy;

/**
 * Internal helpers and limits for {@link RetryPolicy} and {@link RepeatPolicy}.
 *
 * <p>The public policy types expose only the data a user authors and reads. The engine's evaluation helpers, the
 * accepted limits, and the legal retry triggers live here so the public surface stays small.
 */
public final class Policies {

    /** The largest accepted retry attempt limit. */
    public static final int MAX_ATTEMPTS = 10_000;

    /** The largest accepted repeat iteration bound. */
    public static final int MAX_ITERATIONS = 10_000;

    /** The only outcomes a retry policy may name as triggers: {@code FAILED} and {@code SKIPPED}. */
    public static final Set<Outcome> RETRYABLE_OUTCOMES =
            Collections.unmodifiableSet(EnumSet.of(Outcome.FAILED, Outcome.SKIPPED));

    private Policies() {
        // Intentionally empty
    }

    /**
     * Returns the delay before the supplied 1-based retry attempt.
     *
     * @param policy the policy; must not be {@code null}
     * @param nextAttempt the attempt number about to start; at least two
     * @return the delay; never {@code null}
     * @throws IllegalArgumentException if {@code nextAttempt} is less than two
     */
    public static Duration delayBefore(final RetryPolicy policy, final int nextAttempt) {
        Objects.requireNonNull(policy, "policy is null");
        if (nextAttempt < 2) {
            throw new IllegalArgumentException("nextAttempt must be at least 2: " + nextAttempt);
        }
        return policy.backoff().delayFor(nextAttempt - 1);
    }

    /**
     * Returns whether more attempts are permitted after the supplied 1-based attempt.
     *
     * @param policy the policy; must not be {@code null}
     * @param attempt the 1-based attempt that just finished
     * @return {@code true} when another attempt is permitted
     */
    public static boolean permitsAnotherAttempt(final RetryPolicy policy, final int attempt) {
        Objects.requireNonNull(policy, "policy is null");
        return attempt < policy.maxAttempts();
    }

    /**
     * Returns whether the supplied outcome triggers another attempt.
     *
     * @param policy the policy; must not be {@code null}
     * @param outcome the finished attempt's outcome; must not be {@code null}
     * @return {@code true} when the outcome triggers a retry
     */
    public static boolean retries(final RetryPolicy policy, final Outcome outcome) {
        Objects.requireNonNull(policy, "policy is null");
        return policy.retryOn().contains(Objects.requireNonNull(outcome, "outcome is null"));
    }

    /**
     * Returns the delay before the supplied 1-based iteration.
     *
     * @param policy the policy; must not be {@code null}
     * @param nextIteration the iteration about to start; at least two
     * @return the delay; never {@code null}
     * @throws IllegalArgumentException if {@code nextIteration} is less than two
     */
    public static Duration delayBefore(final RepeatPolicy policy, final int nextIteration) {
        Objects.requireNonNull(policy, "policy is null");
        if (nextIteration < 2) {
            throw new IllegalArgumentException("nextIteration must be at least 2: " + nextIteration);
        }
        return policy.backoff().delayFor(nextIteration - 1);
    }

    /**
     * Returns whether iteration should stop after the supplied iteration.
     *
     * @param policy the policy; must not be {@code null}
     * @param iteration the 1-based iteration that just finished
     * @param status the iteration status; must not be {@code null}
     * @param context the execution context of the repeated task; must not be {@code null}
     * @return {@code true} when no further iteration may start
     * @throws Throwable if the stop predicate fails
     */
    public static boolean stopsAfter(
            final RepeatPolicy policy, final int iteration, final Status status, final Context context)
            throws Throwable {
        Objects.requireNonNull(policy, "policy is null");
        Objects.requireNonNull(status, "status is null");
        Objects.requireNonNull(context, "context is null");
        if (iteration >= policy.maxIterations()) {
            return true;
        }
        final var until = policy.until().orElse(null);
        return until != null && until.test(context, status);
    }
}
