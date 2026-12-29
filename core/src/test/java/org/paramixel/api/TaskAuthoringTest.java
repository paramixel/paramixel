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
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.paramixel.api.support.RepeatPolicy;
import org.paramixel.api.support.RetryPolicy;

/**
 * The authoring grammar and the builder rules: null checks, names, snapshots, once-only settings, ordering, binding
 * uniqueness, binder timing, parallel capacity, retry/repeat, and immutable builds.
 */
class TaskAuthoringTest {

    private static final Key<String> NAME = Key.of("name", String.class);
    private static final Key<String> VALUE = Key.of("value", String.class);

    @BeforeEach
    void clearEvents() {
        Events.RECORDED.clear();
    }

    private static Result run(final TaskSource definition) {
        return Runner.builder().listener(Listener.NOOP).build().run(definition);
    }

    private static Hook record(final String value) {
        return context -> Events.RECORDED.add(value);
    }

    // ---------------------------------------------------------------------------------------------
    // Rule 1: null checks
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("BUILDER-01: every argument is checked for null and the message names the parameter")
    void nullArgumentsAreRejected() {
        final var builder = Sequential.builder("root");
        assertThatThrownBy(() -> builder.bind(null, "v"))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("key is null");
        assertThatThrownBy(() -> builder.bind(NAME, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("value is null");
        assertThatThrownBy(() -> builder.bind((Binder) null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("binder is null");
        assertThatThrownBy(() -> builder.before(null, context -> {}))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("name is null");
        assertThatThrownBy(() -> builder.before("b", null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("hook is null");
        assertThatThrownBy(() -> builder.before((TaskSource) null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("task is null");
        assertThatThrownBy(() -> builder.after(null, context -> {}))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("name is null");
        assertThatThrownBy(() -> builder.after("a", null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("hook is null");
        assertThatThrownBy(() -> builder.after((TaskSource) null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("task is null");
        assertThatThrownBy(() -> builder.step(null, context -> {}))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("name is null");
        assertThatThrownBy(() -> builder.step("s", null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("hook is null");
        assertThatThrownBy(() -> builder.step((TaskSource) null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("task is null");
        assertThatThrownBy(() -> builder.onlyIf(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("condition is null");
        assertThatThrownBy(() -> builder.tags((String[]) null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("tags is null");
        assertThatThrownBy(() -> builder.tags("ok", null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("tag is null");
        assertThatThrownBy(() -> builder.timeout(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("timeout is null");
        assertThatThrownBy(() -> builder.retry(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("policy is null");
        assertThatThrownBy(() -> builder.repeat(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("policy is null");
        assertThatThrownBy(() -> builder.isolated(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("lockName is null");
        assertThatThrownBy(() -> Parallel.builder("root").pool(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("pool is null");
    }

    // ---------------------------------------------------------------------------------------------
    // Rule 2: names
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("BUILDER-02: hook names use the task-name validation, and sibling names need not be unique")
    void hookNamesAreValidated() {
        assertThatThrownBy(() -> Sequential.builder("root").step(" ", context -> {}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blank");
        assertThatThrownBy(() -> Sequential.builder("root").before(" ", context -> {}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blank");
        assertThatThrownBy(() -> Sequential.builder("root").after(" ", context -> {}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blank");
        final var tooLong = "x".repeat(513);
        assertThatThrownBy(() -> Sequential.builder("root").step(tooLong, context -> {}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("512");
        assertThatThrownBy(() -> Sequential.builder(tooLong))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("512");

        final var task = Sequential.builder("root")
                .step("same", record("one"))
                .step("same", record("two"))
                .build();
        assertThat(task.children()).hasSize(2);
        assertThat(task.children().get(0).name()).isEqualTo("same");
        assertThat(run(task).status().isPassed()).isTrue();
        assertThat(Events.RECORDED).containsExactly("one", "two");
    }

    // ---------------------------------------------------------------------------------------------
    // Rule 3: snapshots
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("BUILDER-03: step, before, and after snapshot the source immediately")
    void sourcesAreSnapshottedImmediately() {
        final var child = Sequential.builder("child").step("one", record("one"));
        final var root = Sequential.builder("root").step(child);
        child.step("two", record("two"));

        final var task = root.build();
        assertThat(task.children()).hasSize(1);
        assertThat(task.children().get(0).children()).hasSize(1);

        assertThat(run(task).status().isPassed()).isTrue();
        assertThat(Events.RECORDED).containsExactly("one");
    }

    @Test
    @DisplayName("BUILDER-03: passing the same builder twice is allowed and yields two equal snapshots")
    void sameBuilderTwiceYieldsEqualSnapshots() {
        final var shared = Sequential.builder("shared").step("work", record("work"));
        final var task = Sequential.builder("root").step(shared).step(shared).build();

        assertThat(task.children()).hasSize(2);
        assertThat(task.children().get(0)).isEqualTo(task.children().get(1));
        assertThat(task.children().get(0)).isNotSameAs(task.children().get(1));
        assertThat(run(task).status().isPassed()).isTrue();
        assertThat(Events.RECORDED).containsExactly("work", "work");
    }

    // ---------------------------------------------------------------------------------------------
    // Rule 4: once-only
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("BUILDER-04: each single-call setting may be called at most once")
    void settingsAreOnceOnly() {
        final var hook = (Hook) context -> {};
        assertOnceOnly(() -> Sequential.builder("suite").before("b", hook).before("b", hook), "before");
        assertOnceOnly(() -> Sequential.builder("suite").after("a", hook).after("a", hook), "after");
        assertOnceOnly(() -> Sequential.builder("suite").onlyIf(context -> true).onlyIf(context -> true), "onlyIf");
        assertOnceOnly(() -> Sequential.builder("suite").tags("a").tags("b"), "tags");
        assertOnceOnly(() -> Sequential.builder("suite").shuffle().shuffle(), "shuffle");
        assertOnceOnly(
                () -> Sequential.builder("suite").timeout(Duration.ofSeconds(1)).timeout(Duration.ofSeconds(1)),
                "timeout");
        assertOnceOnly(
                () -> Sequential.builder("suite").retry(RetryPolicy.attempts(2)).retry(RetryPolicy.attempts(2)),
                "retry");
        assertOnceOnly(
                () -> Sequential.builder("suite").repeat(RepeatPolicy.times(2)).repeat(RepeatPolicy.times(2)),
                "repeat");
        assertOnceOnly(() -> Sequential.builder("suite").isolated("l").isolated("l"), "isolated");
        assertOnceOnly(() -> Sequential.builder("suite").independent().independent(), "independent");
        assertOnceOnly(() -> Parallel.builder("suite").pool(Pool.named("p")).pool(Pool.named("p")), "pool");
        assertOnceOnly(() -> Parallel.builder("suite").parallelism(2).parallelism(2), "parallelism");
    }

    private static void assertOnceOnly(final Runnable call, final String method) {
        assertThatThrownBy(call::run)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Task 'suite'")
                .hasMessageContaining(method + "(...)")
                .hasMessageContaining("already");
    }

    // ---------------------------------------------------------------------------------------------
    // Rule 5: ordering
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("BUILDER-05: bind, before, and settings other than after must precede the first step")
    void settingsMustPrecedeFirstStep() {
        final var hook = (Hook) context -> {};
        assertOrdering(builder -> builder.bind(NAME, "v"), "bind");
        assertOrdering(builder -> builder.before("b", hook), "before");
        assertOrdering(builder -> builder.onlyIf(context -> true), "onlyIf");
        assertOrdering(builder -> builder.tags("t"), "tags");
        assertOrdering(builder -> builder.shuffle(), "shuffle");
        assertOrdering(builder -> builder.timeout(Duration.ofSeconds(1)), "timeout");
        assertOrdering(builder -> builder.retry(RetryPolicy.attempts(2)), "retry");
        assertOrdering(builder -> builder.repeat(RepeatPolicy.times(2)), "repeat");
        assertOrdering(builder -> builder.isolated("l"), "isolated");

        assertThatThrownBy(() -> {
                    final var sequential = Sequential.builder("suite").step("s", hook);
                    sequential.independent();
                })
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Task 'suite': independent(...) must be called before the first step(...)");
        assertThatThrownBy(() -> {
                    final var parallel = Parallel.builder("suite").step("s", hook);
                    parallel.parallelism(2);
                })
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Task 'suite': parallelism(...) must be called before the first step(...)");
        assertThatThrownBy(() -> {
                    final var parallel = Parallel.builder("suite").step("s", hook);
                    parallel.pool(Pool.named("p"));
                })
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Task 'suite': pool(...) must be called before the first step(...)");
    }

    private static void assertOrdering(
            final java.util.function.Consumer<SequentialBuilder> setting, final String method) {
        assertThatThrownBy(() -> {
                    final var builder = Sequential.builder("suite").step("s", context -> {});
                    setting.accept(builder);
                })
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Task 'suite': " + method + "(...) must be called before the first step(...)");
    }

    @Test
    @DisplayName("BUILDER-05: after may be called at any time, including after the first step")
    void afterMayBeCalledAnyTime() {
        final var task = Sequential.builder("root")
                .step("work", record("work"))
                .after("cleanup", record("cleanup"))
                .build();

        assertThat(run(task).status().isPassed()).isTrue();
        assertThat(Events.RECORDED).containsExactly("work", "cleanup");
    }

    // ---------------------------------------------------------------------------------------------
    // Rule 6 & 7: bindings and binders
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("BUILDER-06: binding the same key name twice on one node throws")
    void duplicateBindNameThrows() {
        final var builder = Sequential.builder("root").bind(NAME, "one");

        assertThatThrownBy(() -> builder.bind(NAME, "two"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate bind name on task 'root'")
                .hasMessageContaining("name");
        assertThatThrownBy(() -> builder.bind(Key.of("name", Integer.class), 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate bind name on task 'root'");
    }

    @Test
    @DisplayName("BUILDER-06/07: a binder contributes values immediately, and duplicates across bind and binder throw")
    void binderIsImmediateAndChecked() {
        final var called = new AtomicBoolean();
        final var binder = (Binder) bindings -> {
            called.set(true);
            bindings.bind(NAME, "from-binder");
        };
        final var builder = Sequential.builder("root").bind(binder);
        assertThat(called).isTrue();
        assertThat(builder.build().bindings()).containsEntry(NAME, "from-binder");

        assertThatThrownBy(() -> Sequential.builder("root").bind(NAME, "direct").bind(binder))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate bind name on task 'root'");
        final var duplicateBinder = (Binder) bindings -> {
            bindings.bind(NAME, "one");
            bindings.bind(NAME, "two");
        };
        assertThatThrownBy(() -> Sequential.builder("root").bind(duplicateBinder))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate bind name on task 'root'");
    }

    @Test
    @DisplayName("BUILDER-07: an exception thrown by a binder propagates unchanged")
    void binderExceptionPropagates() {
        final var boom = new IllegalStateException("binder boom");
        final var binder = (Binder) bindings -> {
            throw boom;
        };

        assertThatThrownBy(() -> Sequential.builder("root").bind(binder)).isSameAs(boom);
    }

    @Test
    @DisplayName("BUILDER-06: two keys with the same name but different types are a duplicate")
    void sameNameDifferentTypeIsDuplicate() {
        final var first = Key.of("shared", String.class);
        final var second = Key.of("shared", Integer.class);

        assertThatThrownBy(() -> Sequential.builder("root").bind(first, "a").bind(second, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate bind name on task 'root'");
    }

    // ---------------------------------------------------------------------------------------------
    // Rule 8: parallel capacity
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("BUILDER-08: pool and parallelism are mutually exclusive, and parallelism must be at least one")
    void parallelCapacityRules() {
        assertThatThrownBy(() -> Parallel.builder("suite").pool(Pool.named("p")).parallelism(2))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Task 'suite'")
                .hasMessageContaining("parallelism(...)")
                .hasMessageContaining("pool(...)");
        assertThatThrownBy(() -> Parallel.builder("suite").parallelism(2).pool(Pool.named("p")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Task 'suite'")
                .hasMessageContaining("pool(...)")
                .hasMessageContaining("parallelism(...)");
        assertThatThrownBy(() -> Parallel.builder("suite").parallelism(0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("parallelism");
        assertThatThrownBy(() -> Parallel.builder("suite").parallelism(-1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---------------------------------------------------------------------------------------------
    // Rule 9: retry + repeat
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("BUILDER-09: a builder may declare both retry and repeat; the compiler rejects the combination")
    void retryAndRepeatAreRejectedByTheCompiler() {
        final var task = Sequential.builder("root")
                .repeat(RepeatPolicy.times(2))
                .retry(RetryPolicy.attempts(2))
                .step("work", context -> {})
                .build();

        assertThatThrownBy(() -> run(task))
                .isInstanceOf(org.paramixel.api.exception.CompilationException.class)
                .hasMessageContaining("RETRY_AND_REPEAT");
    }

    // ---------------------------------------------------------------------------------------------
    // Rule 10: immutable builds
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("BUILDER-10: build may be called repeatedly and returns equal immutable snapshots")
    void buildsAreEqualImmutableSnapshots() {
        final var builder = Sequential.builder("root").bind(NAME, "value").step("work", record("work"));
        final var first = builder.build();
        final var second = builder.build();

        assertThat(first).isEqualTo(second).hasSameHashCodeAs(second);
        builder.step("more", record("more"));
        assertThat(builder.build().children()).hasSize(2);
        assertThat(first.children()).hasSize(1);
        assertThatThrownBy(() -> first.children().add(Sequential.builder("x").build()))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> first.bindings().put(NAME, "x")).isInstanceOf(UnsupportedOperationException.class);
    }

    // ---------------------------------------------------------------------------------------------
    // Authoring and execution
    // ---------------------------------------------------------------------------------------------

    @Test
    @DisplayName("AUTH-03: before, step, and after accept a hook or a task with the same execution")
    void hookAndTaskFormsExecuteTheSameWay() {
        final var byHook = Sequential.builder("root")
                .before("before", record("before"))
                .step("check", record("check"))
                .after("after", record("after"))
                .build();
        assertThat(run(byHook).status().isPassed()).isTrue();
        final var fromHooks = List.copyOf(Events.RECORDED);

        Events.RECORDED.clear();
        final var byTask = Sequential.builder("root")
                .before(Sequential.builder("setup").step("hook", record("before")))
                .step(Sequential.builder("check").step("hook", record("check")))
                .after(Sequential.builder("cleanup").step("hook", record("after")))
                .build();
        assertThat(run(byTask).status().isPassed()).isTrue();

        assertThat(fromHooks).containsExactly("before", "check", "after");
        assertThat(Events.RECORDED).isEqualTo(fromHooks);
    }

    @Test
    @DisplayName(
            "AUTH-06: bound values reach before, steps, after, and descendants, and a child rebinding wins only there")
    void boundValuesAndChildRebinding() {
        final var result = run(Sequential.builder("root")
                .bind(NAME, "root-value")
                .before("assertName", context -> Events.RECORDED.add(context.require(NAME)))
                .step(Sequential.builder("child")
                        .bind(NAME, "child-value")
                        .step("assertName", context -> Events.RECORDED.add(context.require(NAME)))
                        .after("assertName", context -> Events.RECORDED.add(context.require(NAME))))
                .after("assertName", context -> Events.RECORDED.add(context.require(NAME)))
                .build());

        assertThat(result.status().isPassed()).isTrue();
        assertThat(Events.RECORDED).containsExactly("root-value", "child-value", "child-value", "root-value");
    }

    @Test
    @DisplayName("AUTH-08: a value put before the steps reaches the owning steps")
    void sequentialBeforeStateReachesSteps() {
        final var result = run(Sequential.builder("root")
                .before("setup", context -> context.put(VALUE, "set"))
                .step("requireValue", context -> Events.RECORDED.add(context.require(VALUE)))
                .build());

        assertThat(result.status().isPassed()).isTrue();
        assertThat(Events.RECORDED).containsExactly("set");
    }

    @Test
    @DisplayName("AUTH-09: a value put inside a parallel branch of a before task never leaves that branch")
    void parallelBranchOfBeforeTaskIsIsolated() {
        final var result = run(Sequential.builder("root")
                .before(Parallel.builder("setup")
                        .step(Sequential.builder("branch")
                                .step("putValue", context -> context.put(VALUE, "set"))
                                .step("requireValue", context -> Events.RECORDED.add(context.require(VALUE)))))
                .step(
                        "requireNoValue",
                        context -> assertThat(context.find(VALUE)).isEmpty())
                .build());

        assertThat(result.status().isPassed()).isTrue();
        assertThat(Events.RECORDED).containsExactly("set");
    }

    @Test
    @DisplayName("AUTH-10: a failing before task skips the steps and still runs after")
    void failingBeforeTaskSkipsStepsAndRunsAfter() {
        final var result = run(Sequential.builder("root")
                .before(Sequential.builder("setup").step("boom", context -> {
                    throw new IllegalStateException("setup failed");
                }))
                .step("unreachable", record("step"))
                .after(Sequential.builder("cleanup").step("closed", record("after")))
                .build());

        assertThat(result.status().isFailed()).isTrue();
        assertThat(Events.RECORDED).containsExactly("after");
        final var root = result.root().orElseThrow();
        final var step = root.children().stream()
                .filter(child -> child.name().equals("unreachable"))
                .findFirst()
                .orElseThrow();
        assertThat(step.status().isSkipped()).isTrue();
    }

    @Test
    @DisplayName("AUTH-11: a dependent after task stops at the first failing cleanup step")
    void dependentAfterTaskStopsAtFirstFailure() {
        final var result = run(Sequential.builder("root")
                .step("work", context -> {})
                .after(Sequential.builder("cleanup")
                        .step("first", record("first"))
                        .step("boom", context -> {
                            throw new IllegalStateException("cleanup failed");
                        })
                        .step("last", record("last")))
                .build());

        assertThat(result.status().isFailed()).isTrue();
        assertThat(Events.RECORDED).containsExactly("first");
    }

    @Test
    @DisplayName("AUTH-12: an independent after task attempts every cleanup step")
    void independentAfterTaskRunsEveryStep() {
        final var result = run(Sequential.builder("root")
                .step("work", context -> {})
                .after(Sequential.builder("cleanup")
                        .independent()
                        .step("first", record("first"))
                        .step("boom", context -> {
                            throw new IllegalStateException("cleanup failed");
                        })
                        .step("last", record("last")))
                .build());

        assertThat(result.status().isFailed()).isTrue();
        assertThat(Events.RECORDED).containsExactly("first", "last");
    }

    @Test
    @DisplayName("AUTH-13: before and after tasks are reported under their owner, labelled by phase")
    void phaseTasksAppearInTheResultTree() {
        final var result = run(Sequential.builder("root")
                .before(Sequential.builder("setup").step("prepare", context -> {}))
                .step("work", context -> {})
                .after(Sequential.builder("cleanup").step("release", context -> {}))
                .build());

        final var root = result.root().orElseThrow();
        assertThat(root.children()).extracting(TaskResult::name).containsExactly("setup", "work", "cleanup");
        assertThat(root.children())
                .extracting(TaskResult::slot)
                .containsExactly(TaskResult.Slot.BEFORE, TaskResult.Slot.CHILD, TaskResult.Slot.AFTER);
        final var setup = root.children().get(0);
        assertThat(setup.children()).extracting(TaskResult::name).containsExactly("prepare");
        assertThat(setup.path()).isEqualTo("root > setup");
    }

    @Test
    @DisplayName("AUTH-13: a hook in a before or after slot is a leaf reported with the phase slot")
    void leafSlotsAreReportedWithTheirSlot() {
        final var result = run(Sequential.builder("root")
                .before("prepare", record("before"))
                .step("work", record("work"))
                .after("release", record("after"))
                .build());

        final var root = result.root().orElseThrow();
        assertThat(root.children()).extracting(TaskResult::name).containsExactly("prepare", "work", "release");
        assertThat(root.children())
                .extracting(TaskResult::slot)
                .containsExactly(TaskResult.Slot.BEFORE, TaskResult.Slot.CHILD, TaskResult.Slot.AFTER);
        final var prepare = root.children().get(0);
        assertThat(prepare.nodeType()).isEqualTo(TaskResult.NodeType.TASK);
        assertThat(prepare.children()).isEmpty();
        assertThat(prepare.phases())
                .anySatisfy(phase -> assertThat(phase.phase()).isEqualTo(TaskPhase.CHILDREN));
        assertThat(Events.RECORDED).containsExactly("before", "work", "after");
    }

    @Test
    @DisplayName("AUTH-14: Runner.run(TaskSource) accepts a builder and a task equivalently")
    void runnerAcceptsABuilderDirectly() {
        final var builder = Sequential.builder("root").step("work", context -> {});

        final var fromBuilder = run(builder);
        final var fromTask = run(builder.build());

        assertThat(fromBuilder.status().outcome()).isEqualTo(fromTask.status().outcome());
        assertThat(fromBuilder.root().orElseThrow().name()).isEqualTo("root");
        assertThat(fromBuilder.occurrenceCount()).isEqualTo(fromTask.occurrenceCount());
        assertThat(fromBuilder.status().isPassed()).isTrue();
    }

    @Test
    void falseConditionTerminalizesBeforeTask() {
        final var result = run(Sequential.builder("root")
                .onlyIf(context -> false)
                .before("prepare", record("before"))
                .step("work", record("body"))
                .after("finish", record("after"))
                .build());

        assertThat(result.status().isSkipped()).isTrue();
        assertThat(Events.RECORDED).containsExactly("after");
        assertThat(result.root().orElseThrow().children())
                .filteredOn(child -> child.slot() != TaskResult.Slot.AFTER)
                .isNotEmpty()
                .allSatisfy(child -> assertThat(child.status().isSkipped()).isTrue());
        assertThat(result.root().orElseThrow().children())
                .filteredOn(child -> child.slot() == TaskResult.Slot.AFTER)
                .singleElement()
                .satisfies(child -> assertThat(child.status().isPassed()).isTrue());
        assertThat(result.skippedCount()).isEqualTo(result.occurrenceCount() - 1);
    }

    @Test
    void throwingConditionTerminalizesBeforeTask() {
        final var result = run(Sequential.builder("root")
                .onlyIf(context -> {
                    throw new IllegalStateException("condition failed");
                })
                .before("prepare", record("before"))
                .step("work", record("body"))
                .after(Sequential.builder("cleanup").step("release", record("after")))
                .build());

        assertThat(result.status().isFailed()).isTrue();
        assertThat(Events.RECORDED).containsExactly("after");
        final var children = result.root().orElseThrow().children();
        assertThat(children.get(0).status().isSkipped()).isTrue();
        assertThat(children.get(1).status().isSkipped()).isTrue();
        assertThat(children.get(2).status().isPassed()).isTrue();
        assertThat(result.passedCount() + result.failedCount() + result.skippedCount())
                .isEqualTo(result.occurrenceCount());
    }

    /**
     * Records hook invocations; each test starts from an empty list.
     */
    static final class Events {

        static final List<String> RECORDED = new ArrayList<>();

        private Events() {
            // Intentionally empty
        }
    }
}
