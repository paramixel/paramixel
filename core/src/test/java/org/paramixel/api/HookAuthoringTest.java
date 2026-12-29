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

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.paramixel.api.exception.AbortException;
import org.paramixel.api.exception.FailException;
import org.paramixel.api.exception.SkipException;
import org.paramixel.api.support.Backoff;
import org.paramixel.api.support.RepeatPolicy;

/**
 * Method-reference and lambda hooks: execution order, checked exceptions, classification, conditions, repeat
 * predicates, and phase labels.
 */
class HookAuthoringTest {

    @BeforeEach
    void clearEvents() {
        Records.EVENTS.clear();
    }

    private static Result run(final TaskSource definition) {
        return Runner.builder().listener(Listener.NOOP).build().run(definition);
    }

    private static List<Failure> allFailures(final TaskResult node) {
        final var failures = new ArrayList<Failure>(node.failures());
        for (final var child : node.children()) {
            failures.addAll(allFailures(child));
        }
        return failures;
    }

    @Test
    @DisplayName("HOOK-01: method-reference hooks run in lifecycle order, and before/after labels name the hook")
    void hooksRunInOrder() {
        final var result = run(Sequential.builder("root")
                .before("first", Hooks::first)
                .step("work", Hooks::work)
                .after("last", Hooks::last)
                .build());

        assertThat(result.status().isPassed()).isTrue();
        assertThat(Records.EVENTS).containsExactly("first", "work", "last");
        final var root = result.root().orElseThrow();
        assertThat(root.phases())
                .anySatisfy(phase -> assertThat(phase.name()).isEqualTo("before[first]"))
                .anySatisfy(phase -> assertThat(phase.name()).isEqualTo("after[last]"));
        final var step = root.children().stream()
                .filter(child -> child.name().equals("work"))
                .findFirst()
                .orElseThrow();
        assertThat(step.phases()).anySatisfy(phase -> assertThat(phase.name()).isEqualTo("hook[work]"));
    }

    @Test
    @DisplayName("HOOK-02: a hook may declare checked exceptions")
    void checkedExceptionsAreAllowed() {
        final var result = run(Sequential.builder("root")
                .step("throwsChecked", Hooks::throwsChecked)
                .build());

        assertThat(result.status().isFailed()).isTrue();
        assertThat(allFailures(result.root().orElseThrow()))
                .anySatisfy(failure -> assertThat(failure.message()).contains("boom"));
    }

    @Test
    @DisplayName("HOOK-03: a lambda hook has the same execution as a method reference")
    void lambdaHooksWork() {
        final var result = run(Sequential.builder("root")
                .step("lambda", context -> Records.EVENTS.add("lambda:" + context.name()))
                .build());

        assertThat(result.status().isPassed()).isTrue();
        assertThat(Records.EVENTS).containsExactly("lambda:lambda");
    }

    @Test
    @DisplayName("HOOK-04: FailException, SkipException, and AbortException keep their classification")
    void hookExceptionClassification() {
        final var failed =
                run(Sequential.builder("root").step("fails", Hooks::fails).build());
        assertThat(failed.status().isFailed()).isTrue();

        final var skipped =
                run(Sequential.builder("root").step("skips", Hooks::skips).build());
        assertThat(skipped.status().isSkipped()).isTrue();
        assertThat(allFailures(skipped.root().orElseThrow()))
                .anySatisfy(failure -> assertThat(failure.message()).contains("not now"));

        final var aborted =
                run(Sequential.builder("root").step("aborts", Hooks::aborts).build());
        assertThat(aborted.status().isAborted()).isTrue();
    }

    @Test
    @DisplayName("HOOK-05: an until predicate is a RepeatCondition that receives context and status")
    void repeatConditionStopsIteration() {
        final var result = run(Sequential.builder("again")
                .repeat(RepeatPolicy.builder()
                        .maxIterations(3)
                        .until(Hooks::converged)
                        .build())
                .step("count", Hooks::count)
                .build());

        assertThat(result.status().isPassed()).isTrue();
        assertThat(result.attemptCount()).isEqualTo(2);
        assertThat(Records.EVENTS).containsExactly("count", "count");
    }

    @Test
    @DisplayName("HOOK-06: a repeat with a backoff delays between iterations")
    void repeatBackoffDelaysBetweenIterations() {
        final var result = run(Sequential.builder("again")
                .repeat(RepeatPolicy.builder()
                        .maxIterations(2)
                        .backoff(Backoff.fixed(java.time.Duration.ofMillis(1)))
                        .build())
                .step("count", Hooks::count)
                .build());

        assertThat(result.status().isPassed()).isTrue();
        assertThat(result.attemptCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("HOOK-07: onlyIf is a Condition evaluated before the before task")
    void onlyIfConditionGatesWork() {
        var calls = new ArrayList<String>();
        final var result = run(Sequential.builder("root")
                .onlyIf(context -> {
                    calls.add("condition");
                    return true;
                })
                .before("before", context -> calls.add("before"))
                .step("work", context -> calls.add("work"))
                .build());

        assertThat(result.status().isPassed()).isTrue();
        assertThat(calls).containsExactly("condition", "before", "work");
    }

    /**
     * Records hook invocations; cleared by each test that asserts on it.
     */
    static final class Records {

        static final List<String> EVENTS = new ArrayList<>();

        private Records() {
            // Intentionally empty
        }
    }

    /**
     * Hook methods for the passing cases.
     */
    static final class Hooks {

        private Hooks() {
            // Intentionally empty
        }

        private static void first(final Context context) {
            Records.EVENTS.add("first");
        }

        private static void work(final Context context) {
            Records.EVENTS.add("work");
        }

        private static void last(final Context context) {
            Records.EVENTS.add("last");
        }

        private static void throwsChecked(final Context context) throws IOException {
            throw new IOException("boom");
        }

        private static void fails(final Context context) {
            throw FailException.fail("hook failure");
        }

        private static void skips(final Context context) {
            throw SkipException.skip("not now");
        }

        private static void aborts(final Context context) {
            throw AbortException.abort("stop");
        }

        private static void count(final Context context) {
            Records.EVENTS.add("count");
        }

        private static boolean converged(final Context context, final Status status) {
            return Records.EVENTS.size() >= 2;
        }
    }
}
