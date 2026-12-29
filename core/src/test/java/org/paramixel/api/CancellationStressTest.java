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

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import nonapi.org.paramixel.compiler.PlanCompiler;
import nonapi.org.paramixel.execution.EventPublisher;
import nonapi.org.paramixel.execution.ExecutionEngine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.paramixel.api.support.Backoff;
import org.paramixel.api.support.RepeatPolicy;
import org.paramixel.api.support.RetryPolicy;

/**
 * Cancellation, shutdown, and high-contention interleavings.
 */
class CancellationStressTest {

    @Test
    void nonQuiescentRetryStillReportsTheActiveAttemptAndItsChild() throws Exception {
        final var calls = new AtomicInteger();
        final var secondAttemptRunning = new CountDownLatch(1);
        final var release = new CountDownLatch(1);
        final var definition = Sequential.builder("retried")
                .retry(RetryPolicy.attempts(2))
                .step("work", context -> {
                    if (calls.incrementAndGet() == 1) {
                        throw new IllegalStateException("first attempt failed");
                    }
                    secondAttemptRunning.countDown();
                    for (; ; ) {
                        try {
                            release.await();
                            return;
                        } catch (InterruptedException ignored) {
                            // Keep this attempt active until the test releases it.
                        }
                    }
                })
                .build();

        try (var runner = runner(1, 50)) {
            final var run = new FutureTask<>(() -> runner.run(definition));
            final var thread = new Thread(run);
            thread.setDaemon(true);
            thread.start();
            try {
                assertThat(secondAttemptRunning.await(5, TimeUnit.SECONDS)).isTrue();
                runner.close();
                final var result = run.get(5, TimeUnit.SECONDS);
                final var attempts = result.root().orElseThrow().children();

                assertThat(result.isQuiescent()).isFalse();
                assertThat(result.attemptCount()).isEqualTo(2);
                assertThat(attempts)
                        .extracting(attempt -> attempt.status().outcome())
                        .containsExactly(Outcome.FAILED, Outcome.CANCELED);
                assertThat(attempts.get(1).completedAt()).isEmpty();
                assertThat(attempts.get(1).children()).singleElement().satisfies(child -> {
                    assertThat(child.name()).isEqualTo("work");
                    assertThat(child.status().outcome()).isEqualTo(Outcome.CANCELED);
                });
            } finally {
                release.countDown();
            }
        }
    }

    @Test
    void cancellationDuringRepeatPredicateMarksTheCurrentAttemptCanceled() throws Exception {
        final var checking = new CountDownLatch(1);
        final var release = new CountDownLatch(1);
        final var definition = Sequential.builder("root")
                .step(Sequential.builder("repeated")
                        .repeat(RepeatPolicy.builder()
                                .maxIterations(2)
                                .until((context, status) -> {
                                    checking.countDown();
                                    try {
                                        release.await();
                                    } catch (InterruptedException e) {
                                        Thread.currentThread().interrupt();
                                    }
                                    return false;
                                })
                                .build())
                        .step("work", context -> {}))
                .build();

        try (var runner = runner(1, 5_000)) {
            final var run = new FutureTask<>(() -> runner.run(definition));
            final var thread = new Thread(run);
            thread.setDaemon(true);
            thread.start();
            try {
                assertThat(checking.await(5, TimeUnit.SECONDS)).isTrue();
                runner.close();
                final var result = run.get(10, TimeUnit.SECONDS);
                final var repeated = result.root().orElseThrow().children().get(0);

                assertThat(result.isQuiescent()).isTrue();
                assertThat(repeated.status().outcome()).isEqualTo(Outcome.CANCELED);
                assertThat(repeated.reason()).hasValue("runner closed");
                assertThat(repeated.children()).singleElement().satisfies(attempt -> {
                    assertThat(attempt.status().outcome()).isEqualTo(Outcome.CANCELED);
                    assertThat(attempt.reason()).hasValue("runner closed");
                    assertThat(attempt.children())
                            .singleElement()
                            .satisfies(child ->
                                    assertThat(child.status().outcome()).isEqualTo(Outcome.PASSED));
                });
            } finally {
                release.countDown();
            }
        }
    }

    @Test
    void cancellationInterruptingBeforeCancelsChildrenAndStillRunsAfter() throws Exception {
        final var starting = new CountDownLatch(1);
        final var release = new CountDownLatch(1);
        final var childCalls = new AtomicInteger();
        final var afterCalls = new AtomicInteger();
        final var definition = Sequential.builder("root")
                .before("before", context -> {
                    starting.countDown();
                    release.await();
                })
                .step("child", context -> childCalls.incrementAndGet())
                .after("after", context -> afterCalls.incrementAndGet())
                .build();

        try (var runner = runner(1, 5_000)) {
            final var run = new FutureTask<>(() -> runner.run(definition));
            final var thread = new Thread(run);
            thread.setDaemon(true);
            thread.start();
            try {
                assertThat(starting.await(5, TimeUnit.SECONDS)).isTrue();
                runner.close();
                final var result = run.get(10, TimeUnit.SECONDS);

                assertThat(result.isQuiescent()).isTrue();
                assertThat(result.status().outcome()).isEqualTo(Outcome.CANCELED);
                assertThat(afterCalls).hasValue(1);
                assertThat(childCalls).hasValue(0);
                assertThat(result.root().orElseThrow().children())
                        .filteredOn(child -> child.slot() == TaskResult.Slot.CHILD)
                        .singleElement()
                        .satisfies(child -> {
                            assertThat(child.status().outcome()).isEqualTo(Outcome.CANCELED);
                            assertThat(child.reason()).hasValue("runner closed");
                        });
            } finally {
                release.countDown();
            }
        }
    }

    @Test
    void cleanupFailuresRetainTheirSeverityAfterCancellation() throws Exception {
        final var bodyStarted = new CountDownLatch(1);
        final var release = new CountDownLatch(1);
        final var afterFailure = new IllegalStateException("after failed");
        final var definition = Sequential.builder("root")
                .step("work", context -> {
                    bodyStarted.countDown();
                    release.await();
                })
                .after("after", context -> {
                    throw afterFailure;
                })
                .build();

        try (var runner = runner(1, 5_000)) {
            final var run = new FutureTask<>(() -> runner.run(definition));
            final var thread = new Thread(run);
            thread.setDaemon(true);
            thread.start();
            try {
                assertThat(bodyStarted.await(5, TimeUnit.SECONDS)).isTrue();
                runner.close();
                final var result = run.get(10, TimeUnit.SECONDS);
                final var root = result.root().orElseThrow();

                assertThat(result.isQuiescent()).isTrue();
                final var work = root.children().stream()
                        .filter(child -> child.slot() == TaskResult.Slot.CHILD)
                        .findFirst()
                        .orElseThrow();
                assertThat(work.status().outcome()).isEqualTo(Outcome.CANCELED);
                assertThat(root.phases())
                        .filteredOn(phase -> phase.phase() == TaskPhase.AFTER)
                        .extracting(phase -> phase.status().outcome())
                        .containsExactly(Outcome.FAILED);
                assertThat(root.children())
                        .filteredOn(child -> child.slot() == TaskResult.Slot.AFTER)
                        .singleElement()
                        .satisfies(after -> assertThat(after.failures())
                                .extracting(failure -> failure.throwable().orElseThrow())
                                .containsExactly(afterFailure));
                assertThat(result.status().outcome()).isEqualTo(Outcome.FAILED);
            } finally {
                release.countDown();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void queuedAfterSubtreeRunsUnderBackpressure(final boolean cancel) throws Exception {
        final var cleanupCalls = new AtomicInteger();
        final var pressure = new AtomicBoolean();
        final var engineReference = new AtomicReference<ExecutionEngine>();
        final var wakeup = new AtomicReference<Runnable>();
        final var configuration = Configuration.of(Map.of(Configuration.WORKERS, "1"));
        final var definition = Sequential.builder("root")
                .step("work", context -> {})
                .after(Sequential.builder("cleanup")
                        .before("before", context -> cleanupCalls.incrementAndGet())
                        .step("release", context -> cleanupCalls.incrementAndGet()))
                .build();
        final var publisher = new EventPublisher() {
            @Override
            public void beginExecution(final long reserve, final Runnable wake) {
                wakeup.set(wake);
            }

            @Override
            public void publish(final TaskEvent event) {
                if (event.name().equals("cleanup") && event.phase() == TaskPhase.ADMITTED) {
                    // Saturate reporting after cleanup is admitted, before its body reaches a worker.
                    pressure.set(true);
                    if (cancel) {
                        engineReference.get().requestCancellation("test cancellation");
                    }
                }
            }

            @Override
            public boolean isBackpressured() {
                return pressure.get();
            }

            @Override
            public void diagnostic(final Diagnostic diagnostic) {
                // Keep pressure active: cancellation and finalization must use the execution reserve.
            }
        };
        final var engine = new ExecutionEngine(
                "cleanup-backpressure",
                new PlanCompiler(configuration, Map.of(), 0L).compile(definition),
                configuration,
                publisher);
        engineReference.set(engine);
        final var run = new FutureTask<>(engine::run);
        final var thread = new Thread(run);
        thread.setDaemon(true);
        thread.start();
        try {
            final var result = run.get(5, TimeUnit.SECONDS);
            assertThat(result.isQuiescent()).isTrue();
            assertThat(result.status().outcome()).isEqualTo(cancel ? Outcome.CANCELED : Outcome.PASSED);
            assertThat(cleanupCalls).hasValue(2);
        } finally {
            pressure.set(false);
            if (wakeup.get() != null) {
                wakeup.get().run();
            }
            engine.requestCancellation("test finished");
            thread.join(5_000);
        }
    }

    private static Runner runner(final int workers, final long graceMillis) {
        return Runner.builder()
                .listener(Listener.NOOP)
                .configuration(Configuration.of(Map.of(
                        Configuration.WORKERS, Integer.toString(workers),
                        Configuration.SHUTDOWN_GRACE_MILLIS, Long.toString(graceMillis))))
                .build();
    }

    @Test
    @DisplayName("SCHED-16: closing the runner cancels parallel work and yields a canceled result")
    void shutdownCancelsRun() throws InterruptedException {
        // In-flight steps block until released instead of sleeping for a fixed duration: a step admitted while the
        // cancellation interrupt sweep is in flight must still finish well inside the shutdown grace, so the result
        // is quiescent regardless of host core count or load.
        final var started = new CountDownLatch(1);
        final var release = new CountDownLatch(1);
        final var root = Parallel.builder("root").pool(Pool.named("p"));
        for (var index = 0; index < 4; index++) {
            root.step(Sequential.builder("child-" + index).step("wait", context -> {
                started.countDown();
                release.await(60, TimeUnit.SECONDS);
            }));
        }
        final Task definition = root.build();
        final var runner = Runner.builder()
                .listener(Listener.NOOP)
                .configuration(Configuration.of(Map.of(Configuration.SHUTDOWN_GRACE_MILLIS, "5000")))
                .pool(Pool.named("p"), 2)
                .build();
        final List<Result> results = new ArrayList<>();
        final var thread = new Thread(() -> results.add(runner.run(definition)));
        thread.start();

        assertThat(started.await(30, TimeUnit.SECONDS)).isTrue();
        runner.close();
        release.countDown();
        thread.join(10_000L);
        runner.close();

        assertThat(thread.isAlive()).isFalse();
        assertThat(results).hasSize(1);
        final var result = results.get(0);
        assertThat(result.status().outcome()).isEqualTo(Outcome.CANCELED);
        assertThat(result.exitCode()).isEqualTo(1);
        assertThat(result.isQuiescent()).isTrue();
        assertThat(result.canceledCount()).isPositive();
    }

    @Test
    @DisplayName("repeated cancellation requests stay idempotent")
    void repeatedCloseIsIdempotent() {
        final var started = new CountDownLatch(1);
        final Task definition = Sequential.builder("root")
                .step("wait", context -> {
                    started.countDown();
                    Thread.sleep(5000L);
                })
                .build();
        final var runner = runner(1, 5000);
        final List<Result> results = new ArrayList<>();
        final var thread = new Thread(() -> results.add(runner.run(definition)));
        thread.start();
        try {
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            for (var i = 0; i < 5; i++) {
                runner.close();
            }
            thread.join(10_000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        assertThat(results).hasSize(1);
        assertThat(results.get(0).status().outcome()).isEqualTo(Outcome.CANCELED);
    }

    @Test
    @DisplayName("SCHED-14: high-contention interleavings never double release or lose children")
    void highContentionInterleavings() {
        final AtomicInteger active = new AtomicInteger();
        final AtomicInteger peak = new AtomicInteger();
        final var root = Parallel.builder("root").pool(Pool.named("p"));
        for (var index = 0; index < 200; index++) {
            root.step(Sequential.builder("child-" + index)
                    .independent()
                    .step("one", context -> {
                        final var current = active.incrementAndGet();
                        peak.accumulateAndGet(current, Math::max);
                        try {
                            Thread.yield();
                        } finally {
                            active.decrementAndGet();
                        }
                    })
                    .step("two", context -> {}));
        }
        final Task definition = root.build();
        final var runner = Runner.builder()
                .listener(Listener.NOOP)
                .configuration(Configuration.of(Map.of(Configuration.WORKERS, "4")))
                .pool(Pool.named("p"), 3)
                .build();

        for (var iteration = 0; iteration < 10; iteration++) {
            final var result = runner.run(definition);
            assertThat(result.status().outcome()).isEqualTo(Outcome.PASSED);
            assertThat(result.occurrenceCount()).isEqualTo(601);
            assertThat(peak.get()).isBetween(1, 3);
            assertThat(active.get()).isZero();
            peak.set(0);
        }
    }

    @Test
    @DisplayName("retry and cancellation interacting repeatedly stays consistent")
    void retryAndCancellation() {
        final AtomicInteger attempts = new AtomicInteger();
        final Task definition = Sequential.builder("root")
                .step(Sequential.builder("retried")
                        .retry(RetryPolicy.attempts(50))
                        .step("probe", context -> {
                            attempts.incrementAndGet();
                            Thread.sleep(5L);
                            throw new IllegalStateException("always fails");
                        }))
                .build();
        final var runner = runner(2, 2000);
        final List<Result> results = new ArrayList<>();
        final var thread = new Thread(() -> results.add(runner.run(definition)));
        thread.start();
        try {
            Thread.sleep(50L);
            runner.close();
            thread.join(10_000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        assertThat(results).hasSize(1);
        final var result = results.get(0);
        assertThat(result.status().outcome()).isIn(Outcome.CANCELED, Outcome.FAILED);
        assertThat(result.exitCode()).isEqualTo(1);
    }

    @Test
    @DisplayName("closing the runner while a parallel subtree is idle still finalizes every started fixture")
    void closeWhileSubtreeIdleFinalizesStartedFixtures() throws InterruptedException {
        final var afterCalls = new AtomicInteger();
        final var released = new AtomicInteger();
        final var firstAttemptsFailed = new CountDownLatch(2);
        final var root = Parallel.builder("root").pool(Pool.named("p"));
        for (var index = 0; index < 2; index++) {
            root.step(Sequential.builder("fixture-" + index)
                    .after(Sequential.builder("cleanup")
                            .independent()
                            .step("release", context -> released.incrementAndGet())
                            .step("count", context -> afterCalls.incrementAndGet()))
                    .step(Sequential.builder("flaky")
                            .retry(RetryPolicy.builder()
                                    .maxAttempts(3)
                                    .backoff(Backoff.fixed(Duration.ofSeconds(30)))
                                    .build())
                            .step("attempt", context -> {
                                firstAttemptsFailed.countDown();
                                throw new IllegalStateException("flaky");
                            })));
        }
        final Task definition = root.build();
        final var runner = Runner.builder()
                .listener(Listener.NOOP)
                .configuration(Configuration.of(Map.of(Configuration.SHUTDOWN_GRACE_MILLIS, "5000")))
                .pool(Pool.named("p"), 2)
                .build();
        final List<Result> results = new ArrayList<>();
        final var thread = new Thread(() -> results.add(runner.run(definition)));
        thread.start();
        try {
            assertThat(firstAttemptsFailed.await(10, TimeUnit.SECONDS)).isTrue();
            // Let both failed attempts finish their finalizers so the whole tree is idle in its retry backoff.
            Thread.sleep(200L);
            runner.close();
            thread.join(20_000L);
        } finally {
            runner.close();
        }

        assertThat(thread.isAlive()).isFalse();
        assertThat(results).hasSize(1);
        assertThat(results.get(0).isQuiescent()).isTrue();
        assertThat(results.get(0).status().outcome()).isIn(Outcome.CANCELED, Outcome.FAILED);
        assertThat(afterCalls).as("fixture after callbacks").hasValue(2);
        assertThat(released).as("fixture resource releases").hasValue(2);
    }

    @Test
    @DisplayName("closing the runner during a retry backoff ends the run without waiting out the delay")
    void closeDuringRetryBackoffEndsPromptly() throws InterruptedException {
        final var attempts = new AtomicInteger();
        final var firstAttemptFailed = new CountDownLatch(1);
        final Task definition = Sequential.builder("root")
                .step(Sequential.builder("retried")
                        .retry(RetryPolicy.builder()
                                .maxAttempts(3)
                                .backoff(Backoff.fixed(Duration.ofSeconds(30)))
                                .build())
                        .step("probe", context -> {
                            attempts.incrementAndGet();
                            firstAttemptFailed.countDown();
                            throw new IllegalStateException("always fails");
                        }))
                .build();
        final var runner = runner(2, 2000);
        final List<Result> results = new ArrayList<>();
        final var thread = new Thread(() -> results.add(runner.run(definition)));
        thread.start();
        final long elapsedMillis;
        try {
            assertThat(firstAttemptFailed.await(10, TimeUnit.SECONDS)).isTrue();
            final var closedAt = System.nanoTime();
            runner.close();
            thread.join(20_000L);
            elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - closedAt);
        } finally {
            runner.close();
        }

        assertThat(thread.isAlive()).isFalse();
        assertThat(elapsedMillis).isLessThan(10_000L);
        assertThat(attempts).hasValue(1);
        assertThat(results).hasSize(1);
        final var result = results.get(0);
        assertThat(result.isQuiescent()).isTrue();
        assertThat(result.root().orElseThrow().children().get(0).status().outcome())
                .isIn(Outcome.CANCELED, Outcome.FAILED);
        assertThat(result.exitCode()).isEqualTo(1);
    }
}
