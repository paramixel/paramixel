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

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import org.paramixel.api.support.RepeatPolicy;
import org.paramixel.api.support.RetryPolicy;

/**
 * Authors an immutable {@link Task} node.
 *
 * <p>A builder is a mutable, single-thread-confined authoring surface; it is never a runtime node. {@link #build()}
 * returns a deeply immutable snapshot, so mutating a builder afterwards cannot change a task that was already built,
 * and calling {@code build()} more than once returns equal immutable snapshots.
 *
 * <p>Every task follows one grammar:
 *
 * <pre>
 * bind*  &rarr;  before?  &rarr;  step*  &rarr;  after?
 * </pre>
 *
 * <ul>
 *   <li>{@link #bind(Key, Object) bind} seeds a value that already exists when the plan is built. It may be called any
 *       number of times before the first step; a {@link Binder} contributes values in the same way.</li>
 *   <li>{@link #before(String, Hook) before} is a single slot: a named hook or a task. A value that only exists while
 *       the test runs is created there and stored with {@link Context#put(Key, Object)}.</li>
 *   <li>{@link #step(String, Hook) step} adds a named leaf hook or another task, in declaration order.</li>
 *   <li>{@link #after(String, Hook) after} is a single slot with the same forms; it runs once the task has started,
 *       whatever failed before it, and may be called at any time before {@link #build()}.</li>
 * </ul>
 *
 * <p>The builder chain reads in execution order and the builder enforces it: {@code bind}, {@code before}, and every
 * setting except {@code after} must be called before the first {@code step(...)}. A setting and the {@code before}
 * and {@code after} slots may each be called at most once per builder. Attempting to break either rule throws
 * {@link IllegalStateException} at the call site, naming the method and the task, rather than silently replacing or
 * stacking something.
 *
 * <p>{@code step(TaskSource)}, {@code before(TaskSource)} and {@code after(TaskSource)} snapshot the source
 * immediately by calling {@link TaskSource#toTask()}: changing the source builder afterwards has no effect on this
 * parent, and passing the same builder twice is allowed and yields two equal snapshots.
 *
 * <p>Building performs no work: no factory, hook, or runtime predicate is invoked while a definition is authored,
 * built, or compiled.
 *
 * @param <S> the concrete builder type, used to preserve fluent return types
 */
public abstract class TaskBuilder<S extends TaskBuilder<S>> implements TaskSource {

    static final Pattern VALID_RESOURCE_NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_.-]*");
    static final int MAX_NAME_LENGTH = 512;

    private final TaskState.Kind kind;
    private final String name;
    private boolean independent;
    private Pool pool;
    private Integer parallelism;
    private final Map<String, Key<?>> keysByName = new LinkedHashMap<>();
    private final Map<Key<?>, Object> bindings = new LinkedHashMap<>();
    private final List<Task> steps = new ArrayList<>();
    private boolean stepSeen;
    private Task beforeSlot;
    private boolean beforeSet;
    private Task afterSlot;
    private boolean afterSet;
    private boolean onlyIfSet;
    private Condition condition;
    private boolean tagsSet;
    private final List<String> tags = new ArrayList<>();
    private boolean shuffleSet;
    private boolean shuffle;
    private boolean timeoutSet;
    private Duration timeout;
    private boolean retrySet;
    private RetryPolicy retry;
    private boolean repeatSet;
    private RepeatPolicy repeat;
    private boolean isolatedSet;
    private String isolated;
    private boolean poolSet;
    private boolean parallelismSet;

    /**
     * Creates a builder.
     *
     * @param kind the node kind; must not be {@code null}
     * @param name the display name; must not be {@code null}, blank, or longer than 512 characters
     * @throws NullPointerException if {@code kind} or {@code name} is {@code null}
     * @throws IllegalArgumentException if {@code name} is blank or too long
     */
    TaskBuilder(final TaskState.Kind kind, final String name) {
        this.kind = Objects.requireNonNull(kind, "kind is null");
        this.name = requireName(name);
    }

    /**
     * Returns this builder as its concrete type.
     *
     * @return this builder; never {@code null}
     */
    abstract S self();

    /**
     * Validates a task, step, before, or after name.
     *
     * @param name the name; must not be {@code null}, blank, or longer than 512 characters
     * @return the name; never {@code null}
     * @throws NullPointerException if {@code name} is {@code null}
     * @throws IllegalArgumentException if {@code name} is blank or too long
     */
    static String requireName(final String name) {
        Objects.requireNonNull(name, "name is null");
        if (name.isBlank()) {
            throw new IllegalArgumentException("Task name is blank");
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Task name is longer than " + MAX_NAME_LENGTH + " characters: " + name);
        }
        return name;
    }

    // ------------------------------------------------------------------------------------------------------------
    // Bindings
    // ------------------------------------------------------------------------------------------------------------

    /**
     * Binds a value that already exists when the plan is built.
     *
     * <p>The value is captured now, at authoring time, and is in the node's scope before its {@code before} task
     * runs, so the steps, the {@code after} task, and every descendant see it. A descendant that binds the same name
     * shadows this value inside its own subtree only.
     *
     * <p>Bind names must be unique per node: binding a key whose name is already bound on this node throws
     * {@link IllegalArgumentException}, even when the two keys have different types.
     *
     * <p>Bound values are reported as plan parameters; runtime context entries are never reported.
     *
     * @param <T> the value type
     * @param key the typed key; must not be {@code null}
     * @param value the value; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the key name is already bound on this node
     * @throws IllegalStateException if {@code step(...)} has already been called on this builder
     */
    public <T> S bind(final Key<T> key, final T value) {
        Objects.requireNonNull(key, "key is null");
        Objects.requireNonNull(value, "value is null");
        requireSettingAllowed("bind", true);
        if (keysByName.containsKey(key.name())) {
            throw new IllegalArgumentException("Duplicate bind name on task '" + name + "': " + key.name());
        }
        keysByName.put(key.name(), key);
        bindings.put(key, value);
        return self();
    }

    /**
     * Contributes values through a binder, immediately.
     *
     * <p>{@code binder.bindTo(...)} is called inside this call, so the values exist when the plan is built and an
     * exception the binder throws propagates unchanged. Every rule of {@link #bind(Key, Object)} applies to the
     * individual bindings the binder makes.
     *
     * @param binder the binder; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if {@code binder} is {@code null}
     * @throws IllegalArgumentException if the binder binds a duplicate key name on this node
     * @throws IllegalStateException if {@code step(...)} has already been called on this builder
     */
    public S bind(final Binder binder) {
        Objects.requireNonNull(binder, "binder is null");
        requireSettingAllowed("bind", true);
        binder.bindTo(new Bindings() {
            @Override
            public <T> Bindings bind(final Key<T> key, final T value) {
                TaskBuilder.this.bind(key, value);
                return this;
            }
        });
        return self();
    }

    // ------------------------------------------------------------------------------------------------------------
    // before / after
    // ------------------------------------------------------------------------------------------------------------

    /**
     * Sets this node's {@code before} slot to a leaf task that runs the supplied hook.
     *
     * <p>The slot is a task: the hook is stored as a leaf {@link Sequential} named {@code name}, and the leaf is
     * executed and reported as a child result whose slot is {@link TaskResult.Slot#BEFORE}. Several setup phases
     * compose into one task: {@code .before(Sequential.builder("setup").step("a", Hooks::a).step("b", Hooks::b))}.
     *
     * @param name the leaf task name; must not be {@code null}, blank, or longer than 512 characters
     * @param hook the hook; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if {@code name} is blank or too long
     * @throws IllegalStateException if {@code before(...)} was called already, or if {@code step(...)} was called
     */
    public S before(final String name, final Hook hook) {
        Objects.requireNonNull(hook, "hook is null");
        requireSettingAllowed("before", true);
        beforeSlot = leaf(name, hook);
        beforeSet = true;
        return self();
    }

    /**
     * Sets this node's {@code before} slot to a task.
     *
     * <p>The source is snapshotted immediately: changing the source builder afterwards has no effect on this builder.
     * The task runs as part of this node's sequential chain for {@link Context} scoping, so a value the task
     * {@code put}s inside a {@link Sequential} is visible to this node's steps and {@code after} task; a value written
     * inside a {@link Parallel} branch of the task stays in that branch. A task failure counts as this node's
     * {@code before} failing.
     *
     * @param task the before task source; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if {@code task} is {@code null}
     * @throws IllegalStateException if {@code before(...)} was called already, or if {@code step(...)} was called
     */
    public S before(final TaskSource task) {
        Objects.requireNonNull(task, "task is null");
        requireSettingAllowed("before", true);
        beforeSlot = snapshot(task);
        beforeSet = true;
        return self();
    }

    /**
     * Sets this node's {@code after} slot to a leaf task that runs the supplied hook.
     *
     * <p>The slot runs once the node has started, whatever failed before it. It may be called at most once and may be
     * called at any time before {@link #build()}, including after the first {@code step(...)}. Several cleanup phases
     * compose into one task; because a {@link Sequential} cleanup task is dependent by default, a failing cleanup step
     * skips the later ones, so a cleanup that must always complete declares
     * {@code .after(Sequential.builder("cleanup").independent().step("b", Hooks::b).step("a", Hooks::a))}.
     *
     * @param name the leaf task name; must not be {@code null}, blank, or longer than 512 characters
     * @param hook the hook; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if {@code name} is blank or too long
     * @throws IllegalStateException if {@code after(...)} was called already
     */
    public S after(final String name, final Hook hook) {
        Objects.requireNonNull(hook, "hook is null");
        requireSettingAllowed("after", false);
        afterSlot = leaf(name, hook);
        afterSet = true;
        return self();
    }

    /**
     * Sets this node's {@code after} slot to a task.
     *
     * <p>It runs once the node has started, whatever failed before it, and it runs completely under its own
     * {@link Sequential} or {@link Parallel} semantics. The source is snapshotted immediately. It may be called at
     * most once and at any time before {@link #build()}.
     *
     * @param task the after task source; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if {@code task} is {@code null}
     * @throws IllegalStateException if {@code after(...)} was called already
     */
    public S after(final TaskSource task) {
        Objects.requireNonNull(task, "task is null");
        requireSettingAllowed("after", false);
        afterSlot = snapshot(task);
        afterSet = true;
        return self();
    }

    // ------------------------------------------------------------------------------------------------------------
    // steps
    // ------------------------------------------------------------------------------------------------------------

    /**
     * Adds a step that runs the supplied hook.
     *
     * <p>The step is a leaf task named {@code name} whose {@link Task#hook()} is present; it has no children, no
     * before or after slot, and no settings. Sibling step names do not need to be unique.
     *
     * @param name the leaf task name; must not be {@code null}, blank, or longer than 512 characters
     * @param hook the hook; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if {@code name} is blank or too long
     */
    public S step(final String name, final Hook hook) {
        Objects.requireNonNull(hook, "hook is null");
        steps.add(leaf(name, hook));
        stepSeen = true;
        return self();
    }

    /**
     * Adds a step from a task source.
     *
     * <p>The source is snapshotted immediately: changing the source builder afterwards has no effect on this parent.
     * Passing the same builder twice is allowed and yields two equal snapshots. The compiler materializes a distinct
     * execution occurrence at each placement, so the same definition may be reused under several parents.
     *
     * @param task the step task source; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if {@code task} is {@code null}
     */
    public S step(final TaskSource task) {
        Objects.requireNonNull(task, "task is null");
        steps.add(snapshot(task));
        stepSeen = true;
        return self();
    }

    // ------------------------------------------------------------------------------------------------------------
    // Settings
    // ------------------------------------------------------------------------------------------------------------

    /**
     * Gates this task's normal work behind a runtime condition.
     *
     * <p>A {@code false} or throwing condition skips or fails the task before its {@code before} task runs, and its
     * {@code after} task still runs. The condition is evaluated once per attempt on a worker thread.
     *
     * @param condition the runtime condition; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if {@code condition} is {@code null}
     * @throws IllegalStateException if {@code onlyIf(...)} was called already, or if {@code step(...)} was called
     */
    public S onlyIf(final Condition condition) {
        Objects.requireNonNull(condition, "condition is null");
        requireSettingAllowed("onlyIf", true);
        onlyIfSet = true;
        this.condition = condition;
        return self();
    }

    /**
     * Adds tags to the task for runtime context and result metadata.
     *
     * @param tags the tag values; must not be {@code null} and must not contain {@code null} or blank values
     * @return this builder
     * @throws NullPointerException if {@code tags} or an element is {@code null}
     * @throws IllegalArgumentException if a tag is blank
     * @throws IllegalStateException if {@code tags(...)} was called already, or if {@code step(...)} was called
     */
    public S tags(final String... tags) {
        Objects.requireNonNull(tags, "tags is null");
        for (String tag : tags) {
            Objects.requireNonNull(tag, "tag is null");
            if (tag.isBlank()) {
                throw new IllegalArgumentException("Tag is blank");
            }
        }
        requireSettingAllowed("tags", true);
        tagsSet = true;
        this.tags.addAll(List.of(tags));
        return self();
    }

    /**
     * Requests that this task's direct children be shuffled.
     *
     * <p>Shuffling is an opt-in flag with no seed of its own. The single run seed comes from
     * {@link Runner.Builder#shuffle(long)} or is generated randomly, is reported in {@link Result#shuffleSeed()}, and
     * reproduces the same order for every shuffled task in the run.
     *
     * @return this builder
     * @throws IllegalStateException if {@code shuffle(...)} was called already, or if {@code step(...)} was called
     */
    public S shuffle() {
        requireSettingAllowed("shuffle", true);
        shuffleSet = true;
        this.shuffle = true;
        return self();
    }

    /**
     * Sets a cooperative timeout for this task and its subtree.
     *
     * <p>The timeout is measured with a monotonic clock. When it expires, cancellation is requested for the subtree and
     * interruption is delivered to hooks that are actually running. Cleanup of started owners runs only after their
     * hooks have quiesced; a hook that ignores interruption leaves the run non-quiescent, which the result reports
     * explicitly.
     *
     * @param timeout the timeout; must be positive
     * @return this builder
     * @throws NullPointerException if {@code timeout} is {@code null}
     * @throws IllegalArgumentException if {@code timeout} is zero or negative
     * @throws IllegalStateException if {@code timeout(...)} was called already, or if {@code step(...)} was called
     */
    public S timeout(final Duration timeout) {
        Objects.requireNonNull(timeout, "timeout is null");
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout must be positive: " + timeout);
        }
        requireSettingAllowed("timeout", true);
        timeoutSet = true;
        this.timeout = timeout;
        return self();
    }

    /**
     * Sets a bounded retry policy for this task.
     *
     * <p>Retry re-attempts a non-success outcome named by the policy, never concurrently, and never for run
     * cancellation or assumption abort. A task may not be both retried and repeated; the compiler rejects that
     * combination with {@code RETRY_AND_REPEAT}.
     *
     * @param policy the policy; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if {@code policy} is {@code null}
     * @throws IllegalStateException if {@code retry(...)} was called already, or if {@code step(...)} was called
     */
    public S retry(final RetryPolicy policy) {
        Objects.requireNonNull(policy, "policy is null");
        requireSettingAllowed("retry", true);
        retrySet = true;
        this.retry = policy;
        return self();
    }

    /**
     * Sets a bounded repetition policy for this task.
     *
     * <p>Repetition replays the task a bounded number of times, never concurrently. A task may not be both retried and
     * repeated; the compiler rejects that combination with {@code RETRY_AND_REPEAT}.
     *
     * @param policy the policy; must not be {@code null}
     * @return this builder
     * @throws NullPointerException if {@code policy} is {@code null}
     * @throws IllegalStateException if {@code repeat(...)} was called already, or if {@code step(...)} was called
     */
    public S repeat(final RepeatPolicy policy) {
        Objects.requireNonNull(policy, "policy is null");
        requireSettingAllowed("repeat", true);
        repeatSet = true;
        this.repeat = policy;
        return self();
    }

    /**
     * Makes this task the exclusive holder of a named logical lock for its whole lifetime.
     *
     * <p>A lock is distinct from a pool permit. A task waiting for a lock does not occupy a worker thread, and the
     * compiler rejects provable acquisition-order cycles and unbounded lock nesting.
     *
     * @param lockName the lock name; must match {@code [A-Za-z][A-Za-z0-9_.-]*}
     * @return this builder
     * @throws NullPointerException if {@code lockName} is {@code null}
     * @throws IllegalArgumentException if the name is invalid
     * @throws IllegalStateException if {@code isolated(...)} was called already, or if {@code step(...)} was called
     */
    public S isolated(final String lockName) {
        Objects.requireNonNull(lockName, "lockName is null");
        if (!VALID_RESOURCE_NAME.matcher(lockName).matches()) {
            throw new IllegalArgumentException(
                    "Invalid lock name '" + lockName + "': must match [A-Za-z][A-Za-z0-9_.-]*");
        }
        requireSettingAllowed("isolated", true);
        isolatedSet = true;
        this.isolated = lockName;
        return self();
    }

    // ------------------------------------------------------------------------------------------------------------
    // Concrete-builder settings
    // ------------------------------------------------------------------------------------------------------------

    final void setIndependent() {
        requireSettingAllowed("independent", true);
        independent = true;
    }

    final void setPool(final Pool pool) {
        Objects.requireNonNull(pool, "pool is null");
        if (poolSet) {
            throw alreadyCalled("pool");
        }
        if (parallelismSet) {
            throw new IllegalStateException("Task '" + name + "': pool(...) cannot be combined with parallelism(...)");
        }
        requireBeforeStep("pool");
        poolSet = true;
        this.pool = pool;
    }

    final void setParallelism(final int parallelism) {
        if (parallelism < 1) {
            throw new IllegalArgumentException("parallelism must be at least 1: " + parallelism);
        }
        if (parallelismSet) {
            throw alreadyCalled("parallelism");
        }
        if (poolSet) {
            throw new IllegalStateException("Task '" + name + "': parallelism(...) cannot be combined with pool(...)");
        }
        requireBeforeStep("parallelism");
        parallelismSet = true;
        this.parallelism = parallelism;
    }

    // ------------------------------------------------------------------------------------------------------------
    // Build
    // ------------------------------------------------------------------------------------------------------------

    /**
     * Builds an immutable, deeply frozen snapshot of this definition.
     *
     * <p>The builder may be built repeatedly; each build returns a separate immutable snapshot equal to the others,
     * and later mutation of the builder does not alter an earlier snapshot.
     *
     * @return the immutable task; never {@code null}
     */
    public abstract Task build();

    /**
     * Builds the task snapshot.
     *
     * @return the immutable task; never {@code null}
     */
    @Override
    public final Task toTask() {
        return build();
    }

    /**
     * Materializes the immutable state for this builder.
     *
     * @return the immutable state; never {@code null}
     */
    final TaskState toState() {
        final var parameters = new LinkedHashMap<String, String>();
        bindings.forEach((key, value) -> parameters.put(key.name(), TaskState.renderParameter(value)));
        return new TaskState(
                kind,
                name,
                independent,
                pool,
                parallelism,
                steps,
                null,
                beforeSlot,
                afterSlot,
                bindings,
                parameters,
                tags,
                shuffle,
                condition,
                timeout,
                retry,
                repeat,
                isolated);
    }

    /**
     * Creates the built node for this builder kind.
     *
     * @param state the immutable node state; must not be {@code null}
     * @return the built node; never {@code null}
     */
    abstract Task newTask(TaskState state);

    private static Task leaf(final String name, final Hook hook) {
        return new Sequential(new TaskState(
                TaskState.Kind.SEQUENTIAL,
                requireName(name),
                false,
                null,
                null,
                List.of(),
                Objects.requireNonNull(hook, "hook is null"),
                null,
                null,
                Map.of(),
                Map.of(),
                List.of(),
                false,
                null,
                null,
                null,
                null,
                null));
    }

    private static Task snapshot(final TaskSource source) {
        final var task = source.toTask();
        if (task == null) {
            throw new NullPointerException("task.toTask() returned null");
        }
        return task;
    }

    final String builderName() {
        return name;
    }

    private void requireSettingAllowed(final String method, final boolean beforeStep) {
        switch (method) {
            case "before" -> {
                if (beforeSet) {
                    throw alreadyCalled(method);
                }
            }
            case "after" -> {
                if (afterSet) {
                    throw alreadyCalled(method);
                }
            }
            case "onlyIf" -> {
                if (onlyIfSet) {
                    throw alreadyCalled(method);
                }
            }
            case "tags" -> {
                if (tagsSet) {
                    throw alreadyCalled(method);
                }
            }
            case "shuffle" -> {
                if (shuffleSet) {
                    throw alreadyCalled(method);
                }
            }
            case "timeout" -> {
                if (timeoutSet) {
                    throw alreadyCalled(method);
                }
            }
            case "retry" -> {
                if (retrySet) {
                    throw alreadyCalled(method);
                }
            }
            case "repeat" -> {
                if (repeatSet) {
                    throw alreadyCalled(method);
                }
            }
            case "isolated" -> {
                if (isolatedSet) {
                    throw alreadyCalled(method);
                }
            }
            case "independent" -> {
                if (independent) {
                    throw alreadyCalled(method);
                }
            }
            default -> {
                // bind: no once-only rule
            }
        }
        if (beforeStep) {
            requireBeforeStep(method);
        }
    }

    private void requireBeforeStep(final String method) {
        if (stepSeen) {
            throw new IllegalStateException(
                    "Task '" + name + "': " + method + "(...) must be called before the first step(...)");
        }
    }

    private IllegalStateException alreadyCalled(final String method) {
        return new IllegalStateException("Task '" + name + "': " + method + "(...) has already been called");
    }
}
