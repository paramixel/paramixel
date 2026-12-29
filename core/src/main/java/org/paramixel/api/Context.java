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

import java.util.List;
import java.util.Optional;

/**
 * Execution metadata and the typed state store of one occurrence's scope.
 *
 * <p>A context belongs to one execution occurrence of one run. It exposes stable identity, the effective configuration,
 * and the typed entries of the scope the occurrence belongs to. A scope is created at the run root, at every direct
 * child of a {@code Parallel} task, and at every task carrying {@code retry} or {@code repeat}; sequential descendants
 * share the nearest one, and parallel siblings never see each other's entries.
 *
 * <p>Reads resolve from the current scope and then each enclosing scope, nearest first. Writes land in the scope of the
 * nearest scope-owning self-or-ancestor, and a write from an attempt that has been superseded is discarded.
 *
 * <p>The framework never closes a stored value and never probes for {@link AutoCloseable}: release is authored in an
 * {@code after} task, with {@link #find(Key)} for whatever a partial {@code before} managed to store. A context must
 * not be retained after its hook returns.
 *
 * <p>This interface is not for implementation by users: the framework supplies the only implementations.
 */
public interface Context {

    /**
     * Returns the effective configuration of the run.
     *
     * @return the configuration; never {@code null}
     */
    Configuration configuration();

    /**
     * Returns the stable identifier of the run.
     *
     * @return the run identifier; never {@code null}
     */
    String runId();

    /**
     * Returns the stable identifier of this occurrence within the run.
     *
     * <p>The identifier is derived from the compiled structure, not from completion order, thread identity, or object
     * identity.
     *
     * @return the occurrence identifier; never {@code null}
     */
    String occurrenceId();

    /**
     * Returns the identifier of the parent occurrence.
     *
     * @return the parent identifier, or an empty optional for the root occurrence
     */
    Optional<String> parentOccurrenceId();

    /**
     * Returns the display name of this occurrence.
     *
     * @return the name; never {@code null}
     */
    String name();

    /**
     * Returns the display-name path from the run root to this occurrence.
     *
     * <p>Framework scaffolding added by factory discovery is excluded, so a discovered factory's path starts at the
     * factory name. Use {@link #occurrenceId()} for stable identity.
     *
     * @return the path; never {@code null}
     */
    String path();

    /**
     * Returns the tags of this occurrence, including factory annotation tags on a discovered root task.
     *
     * @return the immutable tags; never {@code null}
     */
    List<String> tags();

    /**
     * Returns the cancellation reason, when cancellation was requested for this occurrence or an ancestor.
     *
     * <p>Cancellation is cooperative. Paramixel can request interruption and stop admitting new work, but it cannot
     * forcibly stop a hook that ignores interruption. An empty optional means cancellation was not requested.
     *
     * @return the reason, or an empty optional
     */
    Optional<String> cancellationReason();

    /**
     * Returns the value bound under the key, searching this scope, enclosing scopes, and {@code bind} declarations.
     *
     * @param <T> the value type
     * @param key the typed key; must not be {@code null}
     * @return the value; never {@code null}
     * @throws NullPointerException if {@code key} is {@code null}
     * @throws org.paramixel.api.exception.ContextException if the entry is absent or holds a different type
     */
    <T> T require(Key<T> key);

    /**
     * Returns the value under the key, when available.
     *
     * <p>This is the teardown form: an {@code after} task can release whatever a partially completed {@code before}
     * task managed to store, without masking the original failure.
     *
     * @param <T> the value type
     * @param key the typed key; must not be {@code null}
     * @return the value, or an empty optional when the entry is absent
     * @throws NullPointerException if {@code key} is {@code null}
     * @throws org.paramixel.api.exception.ContextException if the name exists with a different type
     */
    <T> Optional<T> find(Key<T> key);

    /**
     * Stores a value in the typed state of the scope this occurrence belongs to.
     *
     * <p>This is the runtime half of the two-way split. A value that must be created while the test runs — a started
     * container, a client, a temporary directory — is created in a {@code before} hook and stored here. A value that
     * already exists when the plan is built is declared with {@code bind} instead; it is then a plan parameter and
     * appears in report files.
     *
     * <p>A scope is created at the run root, at every direct child of a {@code Parallel} task, and at every task
     * carrying {@code retry} or {@code repeat}. Sequential descendants share the nearest enclosing scope, so a value
     * stored by one step is visible to the next sibling and to the enclosing group's {@code after} task; parallel
     * siblings never see each other's entries. A scope is cleared when its owner finishes.
     *
     * <p>A name that is already bound by {@code bind} in the visible scope is an error: {@code put} throws
     * {@link org.paramixel.api.exception.ContextException} rather than overriding a plan parameter. Overwriting an
     * earlier {@code put} of the same key is allowed.
     *
     * <p>The framework never closes a stored value: it does not test for {@link AutoCloseable} and offers no release
     * hook. Close a resource in an {@code after} task and drop the reference with {@link #remove(Key)} when the scope
     * outlives the object's usefulness; anything left when the scope ends is dropped for you.
     *
     * <p>A write from an attempt that has already been superseded — after a timeout, a cancellation, or a hook that
     * ignored interruption — is discarded, so an abandoned hook cannot contaminate the next attempt.
     *
     * @param <T> the value type
     * @param key the typed key; must not be {@code null}
     * @param value the value; must not be {@code null}
     * @throws NullPointerException if an argument is {@code null}
     * @throws org.paramixel.api.exception.ContextException if the key name is already bound by {@code bind} in scope,
     *     or holds a value stored under a different key type
     */
    <T> void put(Key<T> key, T value);

    /**
     * Removes a stored entry from the typed state of the scope this occurrence belongs to.
     *
     * <p>Removing is independent of releasing: the framework does not close the value, and removing an entry that is
     * not present is not an error. A value declared with {@code bind} is a plan parameter rather than an entry, so it
     * cannot be removed: removing a bound name throws {@link org.paramixel.api.exception.ContextException}.
     *
     * @param key the typed key; must not be {@code null}
     * @throws NullPointerException if {@code key} is {@code null}
     * @throws org.paramixel.api.exception.ContextException if the key name refers to a bound value
     */
    void remove(Key<?> key);
}
