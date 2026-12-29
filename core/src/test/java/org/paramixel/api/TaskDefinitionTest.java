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
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.paramixel.api.support.RepeatPolicy;

/**
 * Structural tests for the immutable definition model and the authoring surface.
 */
class TaskDefinitionTest {

    @Test
    @DisplayName("build snapshots are independent of later builder mutation")
    void builderSnapshotIsIndependent() {
        final var builder = Sequential.builder("root").step("one", context -> {});
        final Task first = builder.build();
        builder.step("two", context -> {});
        final Task second = builder.build();

        assertThat(first.children()).hasSize(1);
        assertThat(second.children()).hasSize(2);
        assertThat(first.children().get(0).name()).isEqualTo("one");
    }

    @Test
    @DisplayName("a step builder is snapshotted immediately, so later changes do not reach the parent")
    void stepBuilderIsSnapshottedImmediately() {
        final var child = Sequential.builder("child").step("one", context -> {});
        final var parent = Sequential.builder("parent").step(child);
        child.step("two", context -> {});

        final Task parentTask = parent.build();
        assertThat(parentTask.children()).hasSize(1);
        assertThat(parentTask.children().get(0).children()).hasSize(1);
    }

    @Test
    @DisplayName("reusing one definition materializes distinct occurrences")
    void definitionReuseYieldsDistinctOccurrences() {
        final Task shared =
                Sequential.builder("shared").step("body", context -> {}).build();
        final Task root = Parallel.builder("root")
                .pool(Pool.named("p"))
                .step(shared)
                .step(shared)
                .build();
        final var result = Runner.builder()
                .listener(Listener.NOOP)
                .pool(Pool.named("p"), 2)
                .build()
                .run(root);

        final var children = result.root().orElseThrow().children();
        assertThat(children).hasSize(2);
        assertThat(children.get(0).occurrenceId()).isNotEqualTo(children.get(1).occurrenceId());
        assertThat(children.get(0).definitionId()).isEqualTo(children.get(1).definitionId());
        assertThat(result.status().outcome()).isEqualTo(Outcome.PASSED);
    }

    @Test
    @DisplayName("names, pools, and numeric policies are validated at definition time")
    void definitionTimeValidation() {
        assertThatThrownBy(() -> Sequential.builder(" "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blank");
        assertThatThrownBy(() -> Sequential.builder(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Pool.named("bad name")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Pool.named("4pool")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Sequential.builder("x").timeout(Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Sequential.builder("x").isolated("bad name"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Sequential.builder("x").tags(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RepeatPolicy.builder().build())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("maxIterations");
        assertThatThrownBy(() -> RepeatPolicy.times(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("pool values compare by name and allocate no threads")
    void poolValueEquality() {
        final var before = Thread.activeCount();
        final Pool first = Pool.named("environments");
        final Pool second = Pool.named("environments");
        assertThat(first).isEqualTo(second).hasSameHashCodeAs(second);
        assertThat(Pool.named("Environments")).isNotEqualTo(first);
        assertThat(Thread.activeCount()).isEqualTo(before);
    }

    @Test
    @DisplayName("Task is a sealed interface permitting exactly Sequential and Parallel")
    void taskIsSealedOverTwoNodeKinds() {
        assertThat(Task.class.isSealed()).isTrue();
        assertThat(Task.class.getPermittedSubclasses()).containsExactlyInAnyOrder(Sequential.class, Parallel.class);
    }

    @Test
    @DisplayName("a leaf is created only by a named hook and has no settings")
    void leafRepresentation() {
        final Task task = Sequential.builder("root")
                .before("setup", context -> {})
                .step("work", context -> {})
                .after("cleanup", context -> {})
                .build();
        final Task leaf = task.children().get(0);

        assertThat(leaf).isInstanceOf(Sequential.class);
        assertThat(leaf.name()).isEqualTo("work");
        assertThat(leaf.hook()).isPresent();
        assertThat(leaf.children()).isEmpty();
        assertThat(leaf.before()).isEmpty();
        assertThat(leaf.after()).isEmpty();
        assertThat(leaf.bindings()).isEmpty();
        assertThat(leaf.tags()).isEmpty();
        assertThat(leaf.shuffle()).isFalse();
        assertThat(leaf.onlyIf()).isEmpty();
        assertThat(leaf.timeout()).isEmpty();
        assertThat(leaf.retry()).isEmpty();
        assertThat(leaf.repeat()).isEmpty();
        assertThat(leaf.isolated()).isEmpty();

        assertThat(task.before().orElseThrow().hook()).isPresent();
        assertThat(task.after().orElseThrow().hook()).isPresent();
        assertThat(task.hook()).isEmpty();
        assertThat(((Sequential) task).independent()).isFalse();
        assertThat(((Sequential) leaf).independent()).isFalse();
    }

    @Test
    @DisplayName("definition construction performs no user work")
    void constructionIsSideEffectFree() {
        final AtomicInteger callbackCalls = new AtomicInteger();
        final Task definition = Sequential.builder("group")
                .before("before", context -> callbackCalls.incrementAndGet())
                .step("body", context -> callbackCalls.incrementAndGet())
                .after("after", context -> callbackCalls.incrementAndGet())
                .build();

        assertThat(callbackCalls).hasValue(0);
        assertThat(definition.children()).hasSize(1);
        assertThat(definition.before()).isPresent();
        assertThat(definition.after()).isPresent();
    }

    @Test
    @DisplayName("a shuffle is an opt-in flag with no seed of its own")
    void shuffleIsAFlag() {
        final var task = Sequential.builder("root")
                .shuffle()
                .step("a", context -> {})
                .step("b", context -> {})
                .build();

        assertThat(task.shuffle()).isTrue();
        assertThat(Sequential.builder("root").build().shuffle()).isFalse();
    }

    @Test
    @DisplayName("execution metadata alone does not make a task non-empty")
    void executionMetadataIsNotWork() {
        assertThat(diagnosticsFor(Sequential.builder("lock-only").isolated("db").build()))
                .anySatisfy(diagnostic -> assertThat(diagnostic).contains("EMPTY_TASK"));
        assertThat(diagnosticsFor(Sequential.builder("timeout-only")
                        .timeout(Duration.ofSeconds(1))
                        .build()))
                .anySatisfy(diagnostic -> assertThat(diagnostic).contains("EMPTY_TASK"));
        assertThat(diagnosticsFor(Sequential.builder("tags-only").tags("smoke").build()))
                .anySatisfy(diagnostic -> assertThat(diagnostic).contains("EMPTY_TASK"));
        assertThat(diagnosticsFor(Sequential.builder("with-hook")
                        .step("work", context -> {})
                        .build()))
                .noneMatch(diagnostic -> diagnostic.contains("EMPTY_TASK"));
    }

    private static java.util.List<String> diagnosticsFor(final Task task) {
        return Runner.builder().listener(Listener.NOOP).build().run(task).diagnostics().stream()
                .map(Object::toString)
                .toList();
    }
}
