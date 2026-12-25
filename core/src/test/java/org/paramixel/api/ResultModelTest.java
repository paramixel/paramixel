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
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import nonapi.org.paramixel.compiler.DiagnosticImpl;
import nonapi.org.paramixel.execution.ResultImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.paramixel.api.exception.AbortException;
import org.paramixel.api.exception.SkipException;
import org.paramixel.api.support.RetryPolicy;

/**
 * The immutable result model: identity, counters, aggregation, and exit policy.
 */
class ResultModelTest {

    private static ResultImpl result(
            final int occurrenceCount,
            final int attemptCount,
            final int passedCount,
            final int failedCount,
            final int skippedCount,
            final int abortedCount,
            final int canceledCount,
            final int timedOutCount) {
        return new ResultImpl(
                "result",
                Status.passed(),
                0,
                true,
                Instant.now(),
                Instant.now(),
                null,
                List.of(),
                List.of(),
                Map.of(),
                null,
                occurrenceCount,
                attemptCount,
                passedCount,
                failedCount,
                skippedCount,
                abortedCount,
                canceledCount,
                timedOutCount);
    }

    private static Result run(final TaskSource definition) {
        return Runner.builder().listener(Listener.NOOP).build().run(definition);
    }

    @Test
    void deliberateSkipExposesItsExplicitReason() {
        final var reason = "fixture unavailable";
        final var definition = Sequential.builder("root")
                .step("skipped", context -> {
                    throw SkipException.skip(reason);
                })
                .build();
        final var result = run(definition);

        assertThat(result.root().orElseThrow().children()).singleElement().satisfies(skipped -> {
            assertThat(skipped.status().outcome()).isEqualTo(Outcome.SKIPPED);
            assertThat(skipped.reason()).hasValue(reason);
        });
    }

    @Test
    @DisplayName("execution and finalization durations end at the occurrence's completion, not at projection")
    void durationsEndAtCompletion() {
        final var definition = Sequential.builder("root")
                .step(Sequential.builder("quick").step("work", context -> {}).after("after", context -> {}))
                .step(Sequential.builder("slow").step("work", context -> Thread.sleep(600L)))
                .build();

        final var quick = run(definition).root().orElseThrow().children().get(0);

        assertThat(quick.executionDuration())
                .hasValueSatisfying(duration -> assertThat(duration).isLessThan(Duration.ofMillis(300)));
        assertThat(quick.finalizationDuration())
                .hasValueSatisfying(duration -> assertThat(duration).isLessThan(Duration.ofMillis(300)));
    }

    @Test
    @DisplayName("result trees are immutable snapshots with stable identity")
    void resultIsImmutableSnapshot() {
        final var definition =
                Sequential.builder("root").step("one", context -> {}).build();
        final var first = run(definition);
        final var second = run(definition);

        assertThat(first.runId()).isNotEqualTo(second.runId());
        assertThat(first.root().orElseThrow().occurrenceId()).isEqualTo("0");
        assertThatThrownBy(() -> first.root().orElseThrow().children().add(null))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> first.diagnostics().add(null)).isInstanceOf(UnsupportedOperationException.class);
        assertThat(first.root().orElseThrow().path()).isEqualTo("root");
        assertThat(first.root().orElseThrow().children().get(0).path()).isEqualTo("root > one");
    }

    @Test
    @DisplayName("display paths separate levels with ' > ' so slashes inside names stay within one level")
    void displayPathSeparatesLevelsWithGreaterThan() {
        final var definition = Sequential.builder("root")
                .step(Sequential.builder("apache/kafka:3.7.2").step("produce()", context -> {}))
                .build();
        final var image = run(definition).root().orElseThrow().children().get(0);

        assertThat(image.path()).isEqualTo("root > apache/kafka:3.7.2");
        assertThat(image.children().get(0).path()).isEqualTo("root > apache/kafka:3.7.2 > produce()");
    }

    @Test
    @DisplayName("counters count occurrences once regardless of phases")
    void countersCountOccurrencesOnce() {
        final var definition = Parallel.builder("root")
                .pool(Pool.named("p"))
                .step("pass", context -> {})
                .step("skip", context -> {
                    throw SkipException.skip("no");
                })
                .step("abort", context -> {
                    throw AbortException.abort("assumption");
                })
                .step("fail", context -> {
                    throw new IllegalStateException("boom");
                })
                .build();

        final var result = Runner.builder()
                .listener(Listener.NOOP)
                .pool(Pool.named("p"), 4)
                .build()
                .run(definition);

        assertThat(result.occurrenceCount()).isEqualTo(5);
        assertThat(result.passedCount()).isEqualTo(1);
        assertThat(result.skippedCount()).isEqualTo(1);
        assertThat(result.abortedCount()).isEqualTo(1);
        assertThat(result.failedCount()).isEqualTo(2);
        assertThat(result.attemptCount()).isZero();
        assertThat(result.status().outcome()).isEqualTo(Outcome.FAILED);
        assertThat(result.passedCount()
                        + result.failedCount()
                        + result.skippedCount()
                        + result.abortedCount()
                        + result.canceledCount())
                .isEqualTo(result.occurrenceCount());
    }

    @Test
    @DisplayName("severity aggregation follows FAILED > CANCELED > ABORTED > SKIPPED > PASSED")
    void severityOrdering() {
        assertThat(Outcome.PASSED.severity()).isEqualTo(1);
        assertThat(Outcome.SKIPPED.severity()).isEqualTo(2);
        assertThat(Outcome.ABORTED.severity()).isEqualTo(3);
        assertThat(Outcome.CANCELED.severity()).isEqualTo(4);
        assertThat(Outcome.FAILED.severity()).isEqualTo(5);
        assertThat(Outcome.mostSevere(List.of(Outcome.PASSED, Outcome.SKIPPED))).isEqualTo(Outcome.SKIPPED);
        assertThat(Outcome.mostSevere(List.of(Outcome.SKIPPED, Outcome.ABORTED)))
                .isEqualTo(Outcome.ABORTED);
        assertThat(Outcome.mostSevere(List.of(Outcome.ABORTED, Outcome.CANCELED)))
                .isEqualTo(Outcome.CANCELED);
        assertThat(Outcome.mostSevere(List.of(Outcome.CANCELED, Outcome.FAILED)))
                .isEqualTo(Outcome.FAILED);
        assertThat(Outcome.mostSevere(List.of())).isEqualTo(Outcome.PASSED);

        assertThat(Status.mostSevere(List.of(Status.passed(), Status.skipped("s")))
                        .outcome())
                .isEqualTo(Outcome.SKIPPED);
        assertThat(Status.mostSevere(List.of(Status.skipped("s"), Status.aborted("a")))
                        .outcome())
                .isEqualTo(Outcome.ABORTED);
        assertThat(Status.mostSevere(List.of(Status.aborted("a"), Status.canceled("c")))
                        .outcome())
                .isEqualTo(Outcome.CANCELED);
        assertThat(Status.mostSevere(List.of(Status.canceled("c"), Status.failed("f")))
                        .outcome())
                .isEqualTo(Outcome.FAILED);
        assertThat(Status.mostSevere(List.of()).outcome()).isEqualTo(Outcome.PASSED);
        assertThat(Status.passed().toString()).isEqualTo("PASSED");
        assertThat(Status.failed("boom").toString()).isEqualTo("FAILED (boom)");
        assertThat(Status.failed("boom")).isEqualTo(Status.failed("boom"));
    }

    @Test
    @DisplayName("a retried-and-passed run is a passing run")
    void retriedRunPasses() {
        final var definition = Sequential.builder("root")
                .step(Sequential.builder("retried")
                        .retry(RetryPolicy.attempts(2))
                        .step("probe", context -> {}))
                .build();

        final var result = run(definition);

        assertThat(result.status().outcome()).isEqualTo(Outcome.PASSED);
        assertThat(result.exitCode()).isZero();
        assertThat(result.failedCount()).isZero();
    }

    @Test
    @DisplayName("a successful retry does not count historical attempt failures as occurrences")
    void retriedAttemptsAreNotCountedAsFailures() {
        final var attempts = new AtomicInteger();
        final var definition = Sequential.builder("root")
                .step(Sequential.builder("retried")
                        .retry(RetryPolicy.attempts(3))
                        .step("probe", context -> {
                            if (attempts.incrementAndGet() < 3) {
                                throw new IllegalStateException("not yet");
                            }
                        }))
                .build();

        final var result = run(definition);

        assertThat(attempts).hasValue(3);
        assertThat(result.status().outcome()).isEqualTo(Outcome.PASSED);
        assertThat(result.occurrenceCount()).isEqualTo(3);
        assertThat(result.failedCount()).isZero();
        assertThat(result.passedCount()).isEqualTo(3);
        assertThat(result.attemptCount()).isEqualTo(3);
        // Historical failures stay visible in the tree even though they are not counted as occurrences.
        final var retried = result.root().orElseThrow().children().get(0);
        assertThat(retried.children()).hasSize(3);
        assertThat(retried.children())
                .allSatisfy(attempt -> assertThat(attempt.nodeType()).isEqualTo(TaskResult.NodeType.ATTEMPT));
        assertThat(retried.children().get(0).attempt()).isEqualTo(1);
        assertThat(retried.children().get(0).status().outcome()).isEqualTo(Outcome.FAILED);
        assertThat(retried.children().get(2).status().outcome()).isEqualTo(Outcome.PASSED);
    }

    @Test
    @DisplayName("exit code honors failureOnAbort and failureOnSkip configuration")
    void exitCodeConfiguration() {
        final Task aborted = Sequential.builder("root")
                .step("abort", context -> {
                    throw AbortException.abort("assumption");
                })
                .build();
        assertThat(run(aborted).exitCode()).isEqualTo(1);

        final var permissive = Runner.builder()
                .listener(Listener.NOOP)
                .configuration(Configuration.of(
                        Map.of(Configuration.FAILURE_ON_ABORT, " FaLsE ", Configuration.FAIL_FAST, " TrUe ")))
                .build()
                .run(aborted);
        assertThat(permissive.status().outcome()).isEqualTo(Outcome.ABORTED);
        assertThat(permissive.exitCode()).isZero();
    }

    @Test
    @DisplayName("diagnostics and configuration summary expose redacted run metadata")
    void diagnosticsAndSummary() {
        final var result = Runner.builder()
                .listener(Listener.NOOP)
                .configuration(Configuration.of(Map.of(
                        "paramixel.ansi", "false",
                        "paramixel.token", "super-secret",
                        "unrelated.key", "ignored")))
                .build()
                .run(Sequential.builder("root").step("work", context -> {}).build());

        assertThat(result.configurationSummary()).containsEntry("paramixel.ansi", "false");
        assertThat(result.configurationSummary()).containsEntry("paramixel.token", "***");
        assertThat(result.configurationSummary()).doesNotContainKey("unrelated.key");
    }

    @Test
    @DisplayName("result counters and status are stable after a later run")
    void laterRunDoesNotMutateEarlierResult() {
        final var definition =
                Sequential.builder("root").step("work", context -> {}).build();
        final var first = run(definition);
        final var firstSnapshot = first.root().orElseThrow();
        run(definition);

        assertThat(firstSnapshot.status().outcome()).isEqualTo(Outcome.PASSED);
        assertThat(first.root().orElseThrow()).isSameAs(firstSnapshot);
    }

    @Test
    @DisplayName("failure precedence puts the operation failure first")
    void failurePrecedence() {
        final var definition = Sequential.builder("root")
                .after("cleanup", context -> {
                    throw new IllegalStateException("cleanup failed");
                })
                .step("body", context -> {
                    throw new IllegalStateException("operation failed");
                })
                .build();

        final var result = run(definition);
        final var root = result.root().orElseThrow();
        final var body = root.children().stream()
                .filter(child -> child.name().equals("body"))
                .findFirst()
                .orElseThrow();
        final var cleanup = root.children().stream()
                .filter(child -> child.slot() == TaskResult.Slot.AFTER)
                .findFirst()
                .orElseThrow();

        assertThat(body.failures().get(0).message()).contains("operation failed");
        assertThat(body.failures().get(0).isPrimary()).isTrue();
        assertThat(cleanup.failures().get(0).message()).contains("cleanup failed");
        assertThat(root.phases())
                .filteredOn(phase -> phase.phase() == TaskPhase.AFTER)
                .allSatisfy(phase -> assertThat(phase.status().isFailed()).isTrue());
    }

    @Test
    @DisplayName("counters round-trip through accessors and diagnostic merges")
    void namedCountersRoundTrip() {
        final var result = result(10, 4, 5, 2, 1, 1, 1, 2);
        final var merged = result.mergeDiagnostics(List.of(DiagnosticImpl.warning("LATE", "late diagnostic")));

        for (Result value : List.of(result, merged)) {
            assertThat(value.occurrenceCount()).isEqualTo(10);
            assertThat(value.attemptCount()).isEqualTo(4);
            assertThat(value.passedCount()).isEqualTo(5);
            assertThat(value.failedCount()).isEqualTo(2);
            assertThat(value.skippedCount()).isEqualTo(1);
            assertThat(value.abortedCount()).isEqualTo(1);
            assertThat(value.canceledCount()).isEqualTo(1);
            assertThat(value.timedOutCount()).isEqualTo(2);
        }
        assertThat(merged.diagnostics())
                .singleElement()
                .satisfies(diagnostic -> assertThat(diagnostic.toString()).contains("late diagnostic"));
    }

    @Test
    @DisplayName("inconsistent or negative counters are rejected")
    void inconsistentCountersAreRejected() {
        assertThatThrownBy(() -> result(10, 0, 99, 0, 0, 0, 0, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("occurrenceCount");
        assertThatThrownBy(() -> result(3, 0, 2, 2, 0, 0, 0, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("occurrenceCount");
        assertThatThrownBy(() -> result(1, 0, 0, 0, 0, 0, 0, 2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("timedOutCount");
        assertThatThrownBy(() -> result(0, 0, 0, -1, 0, 0, 0, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("failedCount");
    }

    @Test
    @DisplayName("engine counters satisfy the result consistency rules for a mixed run")
    void engineCountersAreConsistent() {
        final var definition = Sequential.builder("root")
                .independent()
                .step("passes", context -> {})
                .step("fails", context -> {
                    throw new IllegalStateException("boom");
                })
                .step("skips", context -> {
                    throw SkipException.skip("not applicable");
                })
                .build();

        final var result = run(definition);

        assertThat(result.passedCount()
                        + result.failedCount()
                        + result.skippedCount()
                        + result.abortedCount()
                        + result.canceledCount())
                .isEqualTo(result.occurrenceCount());
        assertThat(result.passedCount()).isEqualTo(1);
        assertThat(result.failedCount()).isEqualTo(2);
        assertThat(result.skippedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("a named pool is reported; an anonymous pool is reported as empty")
    void poolAndIsolatedReporting() {
        final var named = Sequential.builder("root")
                .step(Parallel.builder("named")
                        .pool(Pool.named("shared"))
                        .isolated("lock")
                        .step("w", context -> {}))
                .build();
        final var anonymous = Sequential.builder("root")
                .step(Parallel.builder("anonymous").parallelism(2).step("w", context -> {}))
                .build();

        final var namedResult = Runner.builder()
                .listener(Listener.NOOP)
                .pool(Pool.named("shared"), 1)
                .build()
                .run(named);
        final var anonymousResult = run(anonymous);

        final var namedParallel = namedResult.root().orElseThrow().children().get(0);
        assertThat(namedParallel.pool()).contains("shared");
        assertThat(namedParallel.isolated()).contains("lock");
        final var anonymousParallel =
                anonymousResult.root().orElseThrow().children().get(0);
        assertThat(anonymousParallel.pool()).isEmpty();
    }
}
