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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.paramixel.api.exception.AbortException;
import org.paramixel.api.exception.SkipException;

/**
 * Failure continuation and status aggregation for sequential groups.
 */
class SequentialPolicyTest {

    private static Result run(final Task definition) {
        return Runner.builder().listener(Listener.NOOP).build().run(definition);
    }

    @Test
    @DisplayName("FAIL-01: dependent sequence stops after a failure with an explicit reason")
    void dependentStopsAfterFailure() {
        final AtomicInteger later = new AtomicInteger();
        final Task definition = Sequential.builder("root")
                .step("a", context -> {
                    throw new IllegalStateException("boom");
                })
                .step("b", context -> later.incrementAndGet())
                .step("c", context -> later.incrementAndGet())
                .build();

        final var result = run(definition);
        final var children = result.root().orElseThrow().children();

        assertThat(later).hasValue(0);
        assertThat(children.get(0).status().outcome()).isEqualTo(Outcome.FAILED);
        assertThat(children.get(1).status().outcome()).isEqualTo(Outcome.SKIPPED);
        assertThat(children.get(1).reason().orElseThrow()).contains("dependency");
        assertThat(children.get(2).status().outcome()).isEqualTo(Outcome.SKIPPED);
        assertThat(result.status().outcome()).isEqualTo(Outcome.FAILED);
    }

    @Test
    @DisplayName("FAIL-02: independent sequence attempts every child and still aggregates failure")
    void independentContinuesAfterFailure() {
        final List<String> calls = new ArrayList<>();
        final Task definition = Sequential.builder("root")
                .independent()
                .step("a", context -> {
                    calls.add("a");
                    throw new IllegalStateException("boom");
                })
                .step("b", context -> calls.add("b"))
                .build();

        final var result = run(definition);

        assertThat(calls).containsExactly("a", "b");
        assertThat(result.status().outcome()).isEqualTo(Outcome.FAILED);
        assertThat(result.root().orElseThrow().children().get(1).status().outcome())
                .isEqualTo(Outcome.PASSED);
    }

    @Test
    @DisplayName("FAIL-03: a dependent sequence stops after an assumption abort")
    void dependentStopsAfterAbort() {
        final AtomicInteger later = new AtomicInteger();
        final Task definition = Sequential.builder("root")
                .step("a", context -> {
                    throw AbortException.abort("assumption failed");
                })
                .step("b", context -> later.incrementAndGet())
                .build();

        final var result = run(definition);
        final var children = result.root().orElseThrow().children();

        assertThat(later).hasValue(0);
        assertThat(children.get(0).status().outcome()).isEqualTo(Outcome.ABORTED);
        assertThat(children.get(1).status().outcome()).isEqualTo(Outcome.SKIPPED);
        assertThat(result.status().outcome()).isEqualTo(Outcome.ABORTED);
    }

    @Test
    @DisplayName("FAIL-04: independent sequences continue after an abort or a skip")
    void independentContinuesAfterAbortAndSkip() {
        final List<String> calls = new ArrayList<>();
        final Task definition = Sequential.builder("root")
                .independent()
                .step("abort", context -> {
                    calls.add("abort");
                    throw AbortException.abort("assumption failed");
                })
                .step("skip", context -> {
                    calls.add("skip");
                    throw SkipException.skip("not applicable");
                })
                .step("pass", context -> calls.add("pass"))
                .build();

        final var result = run(definition);

        assertThat(calls).containsExactly("abort", "skip", "pass");
        assertThat(result.status().outcome()).isEqualTo(Outcome.ABORTED);
    }

    @Test
    @DisplayName("FAIL-06: a passed hook with a failed child reports the task as failed")
    void hookPassesButChildFails() {
        final Task definition = Sequential.builder("task")
                .step("body", context -> {})
                .step("child", context -> {
                    throw new IllegalStateException("child failed");
                })
                .build();

        final var result = run(definition);
        final var node = result.root().orElseThrow();
        final var body = node.children().get(0);

        assertThat(node.status().outcome()).isEqualTo(Outcome.FAILED);
        assertThat(body.status().outcome()).isEqualTo(Outcome.PASSED);
        assertThat(body.phases()).anySatisfy(phase -> assertThat(phase.phase()).isEqualTo(TaskPhase.CHILDREN));
        assertThat(result.exitCode()).isEqualTo(1);
    }

    @Test
    @DisplayName("FAIL-07: an independent inner group does not make the outer sequence independent")
    void innerIndependentDoesNotAffectOuter() {
        final AtomicInteger outer = new AtomicInteger();
        final Task definition = Sequential.builder("outer")
                .step(Sequential.builder("inner")
                        .independent()
                        .step("a", context -> {
                            throw new IllegalStateException("boom");
                        })
                        .step("b", context -> {}))
                .step("outer-next", context -> outer.incrementAndGet())
                .build();

        final var result = run(definition);

        assertThat(outer).hasValue(0);
        assertThat(result.root().orElseThrow().children().get(1).status().outcome())
                .isEqualTo(Outcome.SKIPPED);
    }

    @Test
    @DisplayName("FAIL-08: mixed passed and skipped children aggregate to skipped")
    void skippedIsNotPassing() {
        final Task definition = Sequential.builder("root")
                .independent()
                .step("pass", context -> {})
                .step("skip", context -> {
                    throw SkipException.skip("not applicable");
                })
                .build();

        final var result = run(definition);

        assertThat(result.status().outcome()).isEqualTo(Outcome.SKIPPED);
        assertThat(result.exitCode()).isEqualTo(1);
    }

    @Test
    @DisplayName("skip and abort map to the configured exit code without rewriting the status")
    void exitPolicyIsSeparateFromStatus() {
        final Task skipped = Sequential.builder("root")
                .step("skip", context -> {
                    throw SkipException.skip("not applicable");
                })
                .build();

        final var defaultRun = run(skipped);
        assertThat(defaultRun.status().outcome()).isEqualTo(Outcome.SKIPPED);
        assertThat(defaultRun.exitCode()).isEqualTo(1);

        final var permissive = Runner.builder()
                .listener(Listener.NOOP)
                .configuration(Configuration.of(Map.of(
                        Configuration.FAILURE_ON_SKIP, "false",
                        Configuration.FAILURE_ON_ABORT, "false")))
                .build()
                .run(skipped);
        assertThat(permissive.status().outcome()).isEqualTo(Outcome.SKIPPED);
        assertThat(permissive.exitCode()).isZero();
    }

    @Test
    @DisplayName("an empty named task passes and is reported as a no-op")
    void emptyTaskPasses() {
        final var result = run(Sequential.builder("empty").build());

        assertThat(result.status().outcome()).isEqualTo(Outcome.PASSED);
        assertThat(result.diagnostics())
                .anySatisfy(diagnostic -> assertThat(diagnostic.toString()).contains("EMPTY_TASK"));
    }
}
