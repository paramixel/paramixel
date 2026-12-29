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
import java.util.Objects;
import java.util.Optional;
import org.paramixel.api.support.RepeatPolicy;
import org.paramixel.api.support.RetryPolicy;

/**
 * The immutable implementation shared by {@link Sequential} and {@link Parallel}.
 *
 * <p>It deliberately does not implement {@link Task}: {@code Task} is sealed to the two node types, so a shared base
 * cannot be a permitted subtype. A subclass implements {@code Task} and inherits these {@code public} methods as the
 * interface implementation, which keeps the accessor logic in one place without adding a third node type.
 */
abstract class AbstractTask {

    private final TaskState state;

    AbstractTask(final TaskState state) {
        this.state = Objects.requireNonNull(state, "state is null");
    }

    /**
     * Returns the display name.
     *
     * @return the name; never {@code null} or blank
     */
    public String name() {
        return state.name();
    }

    /**
     * Returns the direct children in resolved order.
     *
     * @return the immutable ordered children; never {@code null}
     */
    public List<Task> children() {
        return state.children();
    }

    /**
     * Returns the hook of a leaf task.
     *
     * @return the hook, or an empty optional for a non-leaf task
     */
    public Optional<Hook> hook() {
        return Optional.ofNullable(state.hook());
    }

    /**
     * Returns the {@code before} task of this node.
     *
     * @return the slot, or an empty optional when the node declares no {@code before}
     */
    public Optional<Task> before() {
        return Optional.ofNullable(state.before());
    }

    /**
     * Returns the {@code after} task of this node.
     *
     * @return the slot, or an empty optional when the node declares no {@code after}
     */
    public Optional<Task> after() {
        return Optional.ofNullable(state.after());
    }

    /**
     * Returns the values seeded into this task's scope at the start of every attempt.
     *
     * @return the immutable bindings, in declaration order; never {@code null}
     */
    public Map<Key<?>, Object> bindings() {
        return state.bindings();
    }

    /**
     * Returns the rendered plan parameters of this node.
     *
     * @return the immutable rendered parameters, in declaration order; never {@code null}
     */
    public Map<String, String> parameters() {
        return state.parameters();
    }

    /**
     * Returns the declared tags.
     *
     * @return the immutable tags; never {@code null}
     */
    public List<String> tags() {
        return state.tags();
    }

    /**
     * Returns whether this task's direct children are shuffled.
     *
     * @return {@code true} when the direct children are shuffled
     */
    public boolean shuffle() {
        return state.shuffle();
    }

    /**
     * Returns the runtime condition that gates this task's normal work.
     *
     * @return the condition, or an empty optional
     */
    public Optional<Condition> onlyIf() {
        return Optional.ofNullable(state.onlyIf());
    }

    /**
     * Returns the cooperative timeout of this task and its subtree.
     *
     * @return the timeout, or an empty optional
     */
    public Optional<Duration> timeout() {
        return Optional.ofNullable(state.timeout());
    }

    /**
     * Returns the retry policy.
     *
     * @return the policy, or an empty optional
     */
    public Optional<RetryPolicy> retry() {
        return Optional.ofNullable(state.retry());
    }

    /**
     * Returns the repetition policy.
     *
     * @return the policy, or an empty optional
     */
    public Optional<RepeatPolicy> repeat() {
        return Optional.ofNullable(state.repeat());
    }

    /**
     * Returns the exclusive lock name this task acquires for its whole lifetime.
     *
     * @return the lock name, or an empty optional
     */
    public Optional<String> isolated() {
        return Optional.ofNullable(state.isolated());
    }

    final TaskState state() {
        return state;
    }

    @Override
    public String toString() {
        return state.kind().name().charAt(0)
                + state.kind().name().substring(1).toLowerCase(java.util.Locale.ROOT)
                + "Task[" + state.name() + ", children=" + state.children().size() + "]";
    }

    @Override
    public boolean equals(final Object obj) {
        if (this == obj) {
            return true;
        }
        if (obj == null || getClass() != obj.getClass()) {
            return false;
        }
        final var other = ((AbstractTask) obj).state;
        return state.kind() == other.kind()
                && state.name().equals(other.name())
                && state.independent() == other.independent()
                && Objects.equals(state.pool(), other.pool())
                && Objects.equals(state.parallelism(), other.parallelism())
                && state.children().equals(other.children())
                && state.hook() == other.hook()
                && Objects.equals(state.before(), other.before())
                && Objects.equals(state.after(), other.after())
                && state.bindings().equals(other.bindings())
                && state.parameters().equals(other.parameters())
                && state.tags().equals(other.tags())
                && state.shuffle() == other.shuffle()
                && state.onlyIf() == other.onlyIf()
                && Objects.equals(state.timeout(), other.timeout())
                && Objects.equals(state.retry(), other.retry())
                && Objects.equals(state.repeat(), other.repeat())
                && Objects.equals(state.isolated(), other.isolated());
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                state.kind(),
                state.name(),
                state.independent(),
                state.pool(),
                state.parallelism(),
                state.children(),
                state.tags(),
                state.shuffle(),
                Objects.hashCode(state.timeout()),
                Objects.hashCode(state.retry()),
                Objects.hashCode(state.repeat()),
                Objects.hashCode(state.isolated()));
    }
}
