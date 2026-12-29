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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.paramixel.api.support.RepeatPolicy;
import org.paramixel.api.support.RetryPolicy;

/**
 * An immutable, reusable task definition: one node of an ordered containment tree.
 *
 * <p>A task is exactly one of two kinds, each a public type with a static {@code builder} factory:
 *
 * <ul>
 *   <li>{@link Sequential} — direct children run one at a time in resolved order
 *       ({@link Sequential#builder(String)});</li>
 *   <li>{@link Parallel} — direct children are eligible concurrently within a pool
 *       ({@link Parallel#builder(String)}).</li>
 * </ul>
 *
 * <p>Every task follows the same grammar:
 *
 * <pre>
 * bind*  &rarr;  before?  &rarr;  step*  &rarr;  after?
 * </pre>
 *
 * <p>A step is either a named hook ({@code step("name", MyTest::method)}), represented by a leaf task whose
 * {@link #hook()} is present, or another task. A leaf runs its hook where a non-leaf runs its children. The
 * {@code before} and {@code after} slots are always tasks; a hook in a slot is stored as a leaf task.
 *
 * <p><strong>This type is a definition, not an execution.</strong> It holds no status, no fixture, no timestamps, and
 * no builder methods. Building or compiling a definition never invokes a factory, a lifecycle hook, or a runtime
 * predicate. A definition may be reused: each inclusion under a parent is compiled into a distinct execution
 * occurrence with its own identity and scope.
 *
 * <p><strong>Bound values are plan parameters.</strong> A value passed to {@code bind} already exists when the plan is
 * built, is seeded into the node's scope before its {@code before} task runs, and is reported as a plan parameter. A
 * value that only exists while the test runs — a started container, a client, a temporary directory — is created in a
 * {@code before} task and stored with {@link Context#put(Key, Object)}; runtime context entries are never reported.
 *
 * <p>User-provided objects are opaque to Paramixel: callers are responsible for the thread safety of anything they
 * capture or share.
 *
 * @see Sequential
 * @see Parallel
 * @see TaskBuilder
 */
public sealed interface Task extends TaskSource permits Sequential, Parallel {

    /**
     * Returns the display name.
     *
     * <p>Names are nonblank but not unique: the same name may appear under one parent, and identity always comes from
     * the compiler-assigned occurrence identifier, never from the name.
     *
     * @return the name; never {@code null} or blank
     */
    String name();

    /**
     * Returns the direct children in resolved order.
     *
     * <p>Phase tasks are not children: a task given to {@code before} or {@code after} belongs to that node's before
     * or after slot and is reported there.
     *
     * @return the immutable ordered children; never {@code null}
     */
    List<Task> children();

    /**
     * Returns the hook of a leaf task.
     *
     * <p>The hook is present only on a leaf created by {@code step(name, hook)}, {@code before(name, hook)}, or
     * {@code after(name, hook)}. A leaf has no children, no before or after slot, and no settings.
     *
     * @return the hook, or an empty optional for a non-leaf task
     */
    Optional<Hook> hook();

    /**
     * Returns the {@code before} task of this node.
     *
     * @return the slot, or an empty optional when the node declares no {@code before}
     */
    Optional<Task> before();

    /**
     * Returns the {@code after} task of this node.
     *
     * <p>The slot runs once the node has started, whatever failed before it. An {@code after} task runs completely
     * under its own semantics; a {@link Sequential} cleanup task is dependent by default, so a failing cleanup step
     * skips the later ones. Use {@link SequentialBuilder#independent()} when every cleanup step must run.
     *
     * @return the slot, or an empty optional when the node declares no {@code after}
     */
    Optional<Task> after();

    /**
     * Returns the values seeded into this task's scope at the start of every attempt.
     *
     * <p>A bound value is captured when the definition is authored, so the same object is handed to every attempt. A
     * value that must be re-created per attempt belongs in a {@code before} task with
     * {@link Context#put(Key, Object)}, not here.
     *
     * @return the immutable bindings, in declaration order; never {@code null}
     */
    Map<Key<?>, Object> bindings();

    /**
     * Returns the rendered plan parameters of this node.
     *
     * <p>Each bound value is rendered once, when the definition is built, with {@link Object#toString()} and truncated
     * to 256 characters plus {@code …}. Parameters describe a plan, so they are recorded on the node that declared
     * them, are never copied onto descendants, and never describe runtime context entries.
     *
     * @return the immutable rendered parameters, in declaration order; never {@code null}
     */
    Map<String, String> parameters();

    /**
     * Returns the declared tags.
     *
     * @return the immutable tags; never {@code null}
     */
    List<String> tags();

    /**
     * Returns whether this task's direct children are shuffled.
     *
     * <p>Shuffling is an opt-in flag with no seed of its own; the single run seed is reported in
     * {@link Result#shuffleSeed()}.
     *
     * @return {@code true} when the direct children are shuffled
     */
    boolean shuffle();

    /**
     * Returns the runtime condition that gates this task's normal work.
     *
     * @return the condition, or an empty optional
     */
    Optional<Condition> onlyIf();

    /**
     * Returns the cooperative timeout of this task and its subtree.
     *
     * @return the timeout, or an empty optional
     */
    Optional<Duration> timeout();

    /**
     * Returns the retry policy.
     *
     * @return the policy, or an empty optional
     */
    Optional<RetryPolicy> retry();

    /**
     * Returns the repetition policy.
     *
     * @return the policy, or an empty optional
     */
    Optional<RepeatPolicy> repeat();

    /**
     * Returns the exclusive lock name this task acquires for its whole lifetime.
     *
     * @return the lock name, or an empty optional
     */
    Optional<String> isolated();

    /**
     * Returns this task as a task source.
     *
     * @return this task; never {@code null}
     */
    @Override
    default Task toTask() {
        return this;
    }
}
