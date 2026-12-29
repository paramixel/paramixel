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

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.paramixel.api.exception.FailException;
import org.paramixel.api.support.RetryPolicy;

/**
 * Context scope semantics: sharing along a sequential chain, isolation across a parallel boundary, per-attempt reset,
 * typed keys, binding precedence, and the absence of any close or leak behaviour.
 */
class ContextStateTest {

    private static final Key<String> VALUE = Key.of("value", String.class);
    private static final Key<String> SEEDED = Key.of("seeded", String.class);
    private static final Key<Integer> INDEX = Key.of("index", Integer.class);
    private static final Key<String> MARKER = Key.of("marker", String.class);
    private static final Key<Integer> OTHER = Key.of("value", Integer.class);

    private static java.util.List<Failure> allFailures(final TaskResult node) {
        final var failures = new java.util.ArrayList<Failure>(node.failures());
        for (final var child : node.children()) {
            failures.addAll(allFailures(child));
        }
        return failures;
    }

    private static Result run(final Task definition) {
        return Runner.builder()
                .listener(Listener.NOOP)
                .pool(Pool.named("p"), 2)
                .build()
                .run(definition);
    }

    @Test
    @DisplayName("CTX-01: sequential siblings share one scope")
    void sequentialSiblingsShareState() {
        final var result = run(Sequential.builder("root")
                .step("storeValue", Hooks::storeValue)
                .step("readValue", Hooks::readValue)
                .build());

        assertThat(result.status().isPassed()).isTrue();
    }

    @Test
    @DisplayName("CTX-02: an enclosing scope is readable from a nested group")
    void nestedGroupReadsEnclosingScope() {
        final var result = run(Sequential.builder("root")
                .step("storeValue", Hooks::storeValue)
                .step(Sequential.builder("group").step("readValue", Hooks::readValue))
                .build());

        assertThat(result.status().isPassed()).isTrue();
    }

    @Test
    @DisplayName("CTX-03: parallel siblings do not see each other's entries")
    void parallelSiblingsAreIsolated() {
        final var result = run(Parallel.builder("root")
                .pool(Pool.named("p"))
                .step(Sequential.builder("branchA").step("storeValue", Hooks::storeValue))
                .step(Sequential.builder("branchB").step("readNothing", Hooks::readNothing))
                .build());

        assertThat(result.status().isPassed()).isTrue();
    }

    @Test
    @DisplayName("CTX-04: bind seeds the scope before the first hook")
    void bindSeedsScope() {
        final var result = run(Sequential.builder("root")
                .bind(SEEDED, "value")
                .step("readSeeded", Hooks::readSeeded)
                .build());

        assertThat(result.status().isPassed()).isTrue();
    }

    @Test
    @DisplayName("CTX-05: remove drops an entry, and removing an absent entry is not an error")
    void removeDropsEntry() {
        final var result = run(Sequential.builder("root")
                .step("storeValue", Hooks::storeValue)
                .step("removeAndCheckGone", Hooks::removeAndCheckGone)
                .build());

        assertThat(result.status().isPassed()).isTrue();
    }

    @Test
    @DisplayName("CTX-06: a type mismatch names both types")
    void typeMismatchIsPrecise() {
        final var result = run(Sequential.builder("root")
                .step("storeValue", Hooks::storeValue)
                .step("requireWrongType", Hooks::requireWrongType)
                .build());

        assertThat(result.status().isPassed()).isFalse();
        assertThat(allFailures(result.root().orElseThrow()))
                .anySatisfy(failure -> assertThat(failure.message())
                        .contains("java.lang.String")
                        .contains("java.lang.Integer"));
    }

    @Test
    @DisplayName("CTX-07: find rejects a wrong type as a lookup mismatch")
    void findRejectsWrongType() {
        final var result = run(Sequential.builder("root")
                .step("storeValue", Hooks::storeValue)
                .step("findWrongType", Hooks::findWrongType)
                .build());

        assertThat(result.status().isPassed()).isFalse();
        assertThat(allFailures(result.root().orElseThrow()))
                .anySatisfy(failure -> assertThat(failure.message())
                        .contains("java.lang.String")
                        .contains("java.lang.Integer"));
    }

    @Test
    @DisplayName("CTX-08: null values are rejected")
    void nullValuesAreRejected() {
        final var result =
                run(Sequential.builder("root").step("putNull", Hooks::putNull).build());

        assertThat(result.status().isPassed()).isFalse();
        assertThat(allFailures(result.root().orElseThrow()))
                .anySatisfy(failure -> assertThat(failure.message()).contains("value is null"));
    }

    @Test
    @DisplayName("CTX-09: a duplicate bind name on one task is an authoring error")
    void duplicateBindOnOneTaskIsRejected() {
        assertThatThrownBy(() -> Sequential.builder("root").bind(SEEDED, "a").bind(Key.of("seeded", Integer.class), 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate bind name");
    }

    @Test
    @DisplayName("CTX-09b: sibling tasks in a sequential chain may bind the same name")
    void siblingBindsAreAllowed() {
        final var root = Sequential.builder("root");
        for (var i = 0; i < 3; i++) {
            root.step(Sequential.builder("branch-" + i).bind(INDEX, i).step("requireIndex", Hooks::requireIndex));
        }
        assertThat(run(root.build()).status().isPassed()).isTrue();
    }

    @Test
    @DisplayName("CTX-10: the same bind name in two parallel branches is allowed")
    void duplicateBindAcrossScopesIsAllowed() {
        final var result = run(Parallel.builder("root")
                .pool(Pool.named("p"))
                .step(Sequential.builder("a").bind(SEEDED, "a"))
                .step(Sequential.builder("b").bind(SEEDED, "b"))
                .build());

        assertThat(result.status().isPassed()).isTrue();
    }

    @Test
    @DisplayName("CTX-11: a retried task starts every attempt with an empty scope")
    void retryResetsScope() {
        Hooks.RETRY_CALLS.set(0);

        final var result = run(Sequential.builder("retrying")
                .retry(RetryPolicy.builder().maxAttempts(2).build())
                .step("putOnceThenFail", Hooks::putOnceThenFail)
                .build());

        assertThat(result.status().isPassed()).isTrue();
    }

    @Test
    @DisplayName("CTX-12: put on a bound name is an error, not an override")
    void putOnBoundNameFails() {
        final var result = run(Sequential.builder("root")
                .bind(SEEDED, "bound")
                .step("putSeeded", Hooks::putSeeded)
                .build());

        assertThat(result.status().isPassed()).isFalse();
        assertThat(allFailures(result.root().orElseThrow()))
                .anySatisfy(failure ->
                        assertThat(failure.message()).contains("seeded").contains("bind"));
    }

    @Test
    @DisplayName("CTX-13: remove on a bound name is an error")
    void removeOnBoundNameFails() {
        final var result = run(Sequential.builder("root")
                .bind(SEEDED, "bound")
                .step("removeSeeded", Hooks::removeSeeded)
                .build());

        assertThat(result.status().isPassed()).isFalse();
        assertThat(allFailures(result.root().orElseThrow()))
                .anySatisfy(failure ->
                        assertThat(failure.message()).contains("seeded").contains("bind"));
    }

    @Test
    @DisplayName("CTX-14: overwriting an earlier put of the same key is allowed")
    void putOverwritesSameKey() {
        final var result = run(Sequential.builder("root")
                .step("storeValue", Hooks::storeValue)
                .step("overwriteValue", Hooks::overwriteValue)
                .step("readOverwritten", Hooks::readOverwritten)
                .build());

        assertThat(result.status().isPassed()).isTrue();
    }

    @Test
    @DisplayName("CTX-15: a context key is validated eagerly")
    void keyValidation() {
        assertThatThrownBy(() -> Key.of(null, String.class)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Key.of("x", null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Key.of(" ", String.class)).isInstanceOf(IllegalArgumentException.class);
        assertThat(Key.of("same", String.class)).isEqualTo(Key.of("same", String.class));
        assertThat(Key.of("same", String.class)).isNotEqualTo(Key.of("same", Integer.class));
        assertThat(Key.of("named", String.class).toString()).isEqualTo("named");
    }

    /**
     * Hook methods for the scope cases.
     */
    private static final class Hooks {

        static final AtomicInteger RETRY_CALLS = new AtomicInteger();

        private Hooks() {
            // Intentionally empty
        }

        private static void storeValue(final Context context) {
            context.put(VALUE, "stored");
        }

        private static void overwriteValue(final Context context) {
            context.put(VALUE, "overwritten");
        }

        private static void readOverwritten(final Context context) {
            assertThat(context.require(VALUE)).isEqualTo("overwritten");
        }

        private static void readValue(final Context context) {
            assertThat(context.require(VALUE)).isEqualTo("stored");
        }

        private static void readNothing(final Context context) {
            assertThat(context.find(VALUE)).isEmpty();
        }

        private static void readSeeded(final Context context) {
            assertThat(context.require(SEEDED)).isEqualTo("value");
        }

        private static void removeAndCheckGone(final Context context) {
            context.remove(VALUE);
            context.remove(Key.of("never-stored", String.class));
            assertThat(context.find(VALUE)).isEmpty();
        }

        private static void requireWrongType(final Context context) {
            context.require(OTHER);
        }

        private static void findWrongType(final Context context) {
            context.find(OTHER);
        }

        private static void putNull(final Context context) {
            context.put(VALUE, null);
        }

        private static void requireIndex(final Context context) {
            assertThat(context.require(INDEX)).isGreaterThanOrEqualTo(0);
        }

        private static void putOnceThenFail(final Context context) {
            if (RETRY_CALLS.incrementAndGet() == 1) {
                context.put(MARKER, "first attempt");
                throw FailException.fail("first attempt fails");
            }
            assertThat(context.find(MARKER)).isEmpty();
        }

        private static void putSeeded(final Context context) {
            context.put(SEEDED, "runtime");
        }

        private static void removeSeeded(final Context context) {
            context.remove(SEEDED);
        }
    }
}
