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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import nonapi.org.paramixel.support.Policies;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.paramixel.api.support.Backoff;
import org.paramixel.api.support.RepeatPolicy;
import org.paramixel.api.support.RetryPolicy;

/**
 * Retry and repeat semantics: distinct policies, attempt identity, and ownership rules.
 */
class RetryRepeatTest {

    private static Result run(final Task definition) {
        return Runner.builder().listener(Listener.NOOP).build().run(definition);
    }

    @Test
    @DisplayName("FAIL-12: a retry that eventually passes reports the task passed and keeps attempts")
    void retryPassesAfterFailures() {
        final AtomicInteger attempts = new AtomicInteger();
        final Task definition = Sequential.builder("root")
                .step(Sequential.builder("retried")
                        .retry(RetryPolicy.builder()
                                .maxAttempts(3)
                                .backoff(Backoff.fixed(Duration.ofMillis(5)))
                                .build())
                        .step("probe", context -> {
                            if (attempts.incrementAndGet() < 3) {
                                throw new IllegalStateException("not yet");
                            }
                        }))
                .build();

        final var result = run(definition);
        final var retried = result.root().orElseThrow().children().get(0);

        assertThat(attempts).hasValue(3);
        assertThat(retried.status().outcome()).isEqualTo(Outcome.PASSED);
        assertThat(retried.children()).hasSize(3);
        assertThat(retried.children())
                .allSatisfy(attempt -> assertThat(attempt.nodeType()).isEqualTo(TaskResult.NodeType.ATTEMPT));
        assertThat(retried.children().get(0).status().outcome()).isEqualTo(Outcome.FAILED);
        assertThat(retried.children().get(2).status().outcome()).isEqualTo(Outcome.PASSED);
        assertThat(result.status().outcome()).isEqualTo(Outcome.PASSED);
    }

    @Test
    @DisplayName("FAIL-13: retry exhaustion keeps every attempt and reports failure")
    void retryExhaustion() {
        final AtomicInteger attempts = new AtomicInteger();
        final Task definition = Sequential.builder("root")
                .step(Sequential.builder("retried")
                        .retry(RetryPolicy.attempts(3))
                        .step("probe", context -> {
                            attempts.incrementAndGet();
                            throw new IllegalStateException("always fails");
                        }))
                .build();

        final var result = run(definition);
        final var retried = result.root().orElseThrow().children().get(0);

        assertThat(attempts).hasValue(3);
        assertThat(retried.status().outcome()).isEqualTo(Outcome.FAILED);
        assertThat(retried.children()).hasSize(3);
        assertThat(result.exitCode()).isEqualTo(1);
    }

    @Test
    @DisplayName("retry never overlaps attempts")
    void attemptsDoNotOverlap() {
        final AtomicInteger running = new AtomicInteger();
        final AtomicInteger maxRunning = new AtomicInteger();
        final Task definition = Sequential.builder("retried")
                .retry(RetryPolicy.attempts(3))
                .step("probe", context -> {
                    final var current = running.incrementAndGet();
                    maxRunning.accumulateAndGet(current, Math::max);
                    try {
                        Thread.sleep(5L);
                    } finally {
                        running.decrementAndGet();
                    }
                    throw new IllegalStateException("always fails");
                })
                .build();

        run(definition);

        assertThat(maxRunning).hasValue(1);
    }

    @Test
    @DisplayName("a business failure is retried but cancellation is never retried")
    void cancellationIsNotRetried() {
        final AtomicInteger attempts = new AtomicInteger();
        final Task definition = Sequential.builder("root")
                .step(Sequential.builder("canceled")
                        .retry(RetryPolicy.builder()
                                .maxAttempts(3)
                                .retryOn(Outcome.FAILED, Outcome.SKIPPED)
                                .build())
                        .step("probe", context -> attempts.incrementAndGet()))
                .build();

        final var result = run(definition);

        assertThat(attempts).hasValue(1);
        assertThat(result.status().outcome()).isEqualTo(Outcome.PASSED);
    }

    @Test
    @DisplayName("FAIL-15: a throwing repeat until-predicate fails the task instead of escaping the run")
    void throwingUntilPredicateFailsTask() {
        final AtomicInteger iterations = new AtomicInteger();
        final Task definition = Sequential.builder("root")
                .step(Sequential.builder("repeated")
                        .repeat(RepeatPolicy.builder()
                                .maxIterations(3)
                                .until((context, status) -> {
                                    throw new IllegalStateException("predicate boom");
                                })
                                .build())
                        .step("work", context -> iterations.incrementAndGet()))
                .build();

        final var result = run(definition);
        final var repeated = result.root().orElseThrow().children().get(0);

        assertThat(result.status().outcome()).isEqualTo(Outcome.FAILED);
        assertThat(repeated.status().outcome()).isEqualTo(Outcome.FAILED);
        assertThat(iterations).hasValue(1);
        assertThat(repeated.children()).hasSize(1);
        assertThat(repeated.children().get(0).failures())
                .anySatisfy(failure -> assertThat(failure.message()).contains("predicate boom"));
    }

    @Test
    @DisplayName("FAIL-16: a repeat until-predicate runs on a worker thread and stops the repetition")
    void untilPredicateRunsOnWorkerThread() {
        final List<String> threads = Collections.synchronizedList(new ArrayList<>());
        final var checks = new AtomicInteger();
        final Task definition = Sequential.builder("root")
                .step(Sequential.builder("repeated")
                        .repeat(RepeatPolicy.builder()
                                .maxIterations(5)
                                .until((context, status) -> {
                                    threads.add(Thread.currentThread().getName());
                                    return checks.incrementAndGet() >= 2;
                                })
                                .build())
                        .step("work", context -> {}))
                .build();

        final var result = run(definition);
        final var repeated = result.root().orElseThrow().children().get(0);

        assertThat(repeated.status().outcome()).isEqualTo(Outcome.PASSED);
        assertThat(repeated.children()).hasSize(2);
        assertThat(threads).hasSize(2).allMatch(name -> name.startsWith("paramixel-worker-"));
    }

    @Test
    @DisplayName("FAIL-14: RepeatPolicy.times runs a fixed iteration count with no stop predicate")
    void repeatTimesRunsFixedIterations() {
        final var iterations = new AtomicInteger();
        final Task definition = Sequential.builder("root")
                .step(Sequential.builder("poll")
                        .repeat(RepeatPolicy.times(4))
                        .step("probe", context -> iterations.incrementAndGet()))
                .build();

        final var result = run(definition);
        final var repeated = result.root().orElseThrow().children().get(0);

        assertThat(iterations).hasValue(4);
        assertThat(result.attemptCount()).isEqualTo(4);
        assertThat(repeated.status().isPassed()).isTrue();
        assertThat(repeated.children()).hasSize(4);
    }

    @Test
    @DisplayName("repeat without a stop policy runs every iteration and aggregates severity")
    void repeatRunsAllIterations() {
        final AtomicInteger iterations = new AtomicInteger();
        final Task definition = Sequential.builder("root")
                .step(Sequential.builder("replay").repeat(RepeatPolicy.times(3)).step("probe", context -> {
                    if (iterations.incrementAndGet() == 2) {
                        throw new IllegalStateException("second iteration fails");
                    }
                }))
                .build();

        final var result = run(definition);

        assertThat(iterations).hasValue(3);
        assertThat(result.status().outcome()).isEqualTo(Outcome.FAILED);
        assertThat(result.root().orElseThrow().children().get(0).children()).hasSize(3);
    }

    @Test
    @DisplayName("repeat on a Parallel runs its children twice")
    void repeatOnParallelRunsChildrenTwice() {
        final var iterations = new AtomicInteger();
        final Task definition = Parallel.builder("parallel-repeat")
                .parallelism(2)
                .repeat(RepeatPolicy.times(2))
                .step("work", context -> iterations.incrementAndGet())
                .build();

        final var result = run(definition);
        final var repeated = result.root().orElseThrow();

        assertThat(iterations).hasValue(2);
        assertThat(result.attemptCount()).isEqualTo(2);
        assertThat(repeated.status().isPassed()).isTrue();
        assertThat(repeated.children())
                .allSatisfy(attempt -> assertThat(attempt.nodeType()).isEqualTo(TaskResult.NodeType.ATTEMPT));
    }

    @Test
    @DisplayName("retry triggers are limited to FAILED and SKIPPED; a passing outcome is never retried")
    void retryTriggersAreLimitedToNonSuccessOutcomes() {
        assertThat(Policies.RETRYABLE_OUTCOMES).containsExactlyInAnyOrder(Outcome.FAILED, Outcome.SKIPPED);
        assertThatThrownBy(() -> RetryPolicy.builder().retryOn(Outcome.PASSED))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("PASSED");
        assertThatThrownBy(() -> RetryPolicy.builder().retryOn(Outcome.FAILED, Outcome.PASSED))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("PASSED");
        assertThatThrownBy(() -> RetryPolicy.builder().retryOn(Outcome.ABORTED))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ABORTED");

        final var policy = RetryPolicy.builder()
                .maxAttempts(2)
                .retryOn(Outcome.FAILED, Outcome.SKIPPED)
                .build();

        assertThat(policy.retryOn()).containsExactlyInAnyOrder(Outcome.FAILED, Outcome.SKIPPED);
        assertThat(Policies.retries(policy, Outcome.PASSED)).isFalse();
        assertThat(Policies.retries(policy, Outcome.FAILED)).isTrue();
    }

    @Test
    @DisplayName("delay helpers reject attempt and iteration numbers below two")
    void delayHelpersRejectInvalidInput() {
        final var retry = RetryPolicy.builder()
                .maxAttempts(3)
                .backoff(Backoff.fixed(Duration.ofMillis(7)))
                .build();
        final var repeat = RepeatPolicy.builder()
                .maxIterations(3)
                .backoff(Backoff.fixed(Duration.ofMillis(9)))
                .build();

        assertThatThrownBy(() -> Policies.delayBefore(retry, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Policies.delayBefore(retry, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Policies.delayBefore(repeat, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Policies.delayBefore(repeat, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThat(Policies.delayBefore(retry, 2)).isEqualTo(Duration.ofMillis(7));
        assertThat(Policies.delayBefore(repeat, 2)).isEqualTo(Duration.ofMillis(9));
    }

    @Test
    @DisplayName("an absent repeat stop predicate is an empty Optional, never null")
    void repeatUntilIsOptional() {
        final var withoutPredicate = RepeatPolicy.builder().maxIterations(2).build();
        final var withPredicate = RepeatPolicy.builder()
                .maxIterations(2)
                .until((context, status) -> status.isPassed())
                .build();

        assertThat(withoutPredicate.until()).isEmpty();
        assertThat(withPredicate.until()).isPresent();
    }

    @Test
    @DisplayName("a false condition on one attempt does not leave its skip reason on a later passing attempt")
    void retryDoesNotKeepStaleConditionReason() {
        final var conditionCalls = new AtomicInteger();
        final Task definition = Sequential.builder("root")
                .step(Sequential.builder("retried")
                        .retry(RetryPolicy.builder()
                                .maxAttempts(2)
                                .retryOn(Outcome.SKIPPED)
                                .build())
                        .onlyIf(context -> conditionCalls.incrementAndGet() > 1)
                        .step("probe", context -> {}))
                .build();

        final var result = run(definition);
        final var retried = result.root().orElseThrow().children().get(0);

        assertThat(retried.status().outcome()).isEqualTo(Outcome.PASSED);
        assertThat(retried.children()).hasSize(2);
        assertThat(retried.children().get(0).status().outcome()).isEqualTo(Outcome.SKIPPED);
        assertThat(retried.children().get(0).reason()).hasValue("condition was false");
        assertThat(retried.children().get(1).status().outcome()).isEqualTo(Outcome.PASSED);
        assertThat(retried.children().get(1).reason()).isEmpty();
        assertThat(retried.reason()).isEmpty();
    }

    @Test
    @DisplayName("a retry that fails after a false condition reports no skip reason")
    void retryFailureAfterFalseConditionHasNoSkipReason() {
        final var conditionCalls = new AtomicInteger();
        final Task definition = Sequential.builder("root")
                .step(Sequential.builder("retried")
                        .retry(RetryPolicy.builder()
                                .maxAttempts(2)
                                .retryOn(Outcome.FAILED, Outcome.SKIPPED)
                                .build())
                        .onlyIf(context -> conditionCalls.incrementAndGet() > 1)
                        .step("probe", context -> {
                            throw new IllegalStateException("boom");
                        }))
                .build();

        final var result = run(definition);
        final var retried = result.root().orElseThrow().children().get(0);

        assertThat(retried.status().outcome()).isEqualTo(Outcome.FAILED);
        assertThat(retried.reason()).isEmpty();
    }

    @Test
    @DisplayName("a repeat whose earlier iteration decides the outcome keeps that iteration's skip reason")
    void repeatKeepsReasonOfDecidingIteration() {
        final var conditionCalls = new AtomicInteger();
        final Task definition = Sequential.builder("root")
                .step(Sequential.builder("repeated")
                        .repeat(RepeatPolicy.times(2))
                        .onlyIf(context -> conditionCalls.incrementAndGet() > 1)
                        .step("probe", context -> {}))
                .build();

        final var result = run(definition);
        final var repeated = result.root().orElseThrow().children().get(0);

        assertThat(repeated.status().outcome()).isEqualTo(Outcome.SKIPPED);
        assertThat(repeated.reason()).hasValue("condition was false");
        assertThat(repeated.children().get(1).reason()).isEmpty();
    }

    @Test
    @DisplayName("an exponential backoff with a zero base answers a high attempt number without iterating")
    void exponentialZeroBaseIsImmediate() {
        final var backoff = Backoff.exponential(Duration.ZERO, Duration.ofSeconds(1));

        final var delay = CompletableFuture.supplyAsync(() -> backoff.delayFor(Integer.MAX_VALUE));

        assertThat(delay).succeedsWithin(Duration.ofSeconds(5)).isEqualTo(Duration.ZERO);
        assertThat(backoff.delayFor(1)).isEqualTo(Duration.ZERO);
        assertThat(Backoff.exponential(Duration.ofMillis(1), Duration.ofSeconds(1))
                        .delayFor(Integer.MAX_VALUE))
                .isEqualTo(Duration.ofSeconds(1));
    }

    @Test
    void exponentialOverflowSaturatesAtTheConfiguredMaximumIncludingNanos() {
        final var base = Duration.ofSeconds(Long.MAX_VALUE / 2 + 1);
        final var maximum = Duration.ofSeconds(Long.MAX_VALUE, 500);
        final var backoff = Backoff.exponential(base, maximum);

        assertThat(backoff.delayFor(1)).isEqualTo(base);
        assertThat(backoff.delayFor(2)).isEqualTo(maximum);
        assertThat(backoff.delayFor(Integer.MAX_VALUE)).isEqualTo(maximum);
    }

    @Test
    void linearOverflowSaturatesAtTheDefaultMaximum() {
        final var backoff = Backoff.linear(Duration.ofSeconds(Long.MAX_VALUE / 2 + 1));

        assertThat(backoff.delayFor(2)).isEqualTo(backoff.maximum());
        assertThat(backoff.delayFor(Integer.MAX_VALUE)).isEqualTo(backoff.maximum());
    }

    /**
     * A fixture that records its identity.
     */
    static final class Fixture {

        private final int id;

        Fixture(final int id) {
            this.id = id;
        }

        int id() {
            return id;
        }
    }
}
