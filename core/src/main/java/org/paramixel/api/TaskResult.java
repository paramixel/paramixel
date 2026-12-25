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
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The immutable result node of one execution occurrence.
 *
 * <p>This type is read-only; the framework supplies the only implementation. An occurrence is either a task node or
 * an attempt node of a retried or repeated task. Attempt nodes are history: they are retained in the tree so a report
 * describes every attempt, while counters count each logical occurrence once.
 */
public interface TaskResult {

    /**
     * Whether a result node is a task occurrence or an attempt of a retried or repeated task.
     */
    enum NodeType {

        /** A logical task occurrence. */
        TASK,

        /** One attempt or iteration of a retried or repeated task. */
        ATTEMPT
    }

    /**
     * Where a result node sits in its parent's lifecycle.
     */
    enum Slot {

        /** An ordinary child of the parent. */
        CHILD,

        /** The {@code before} task of the parent. */
        BEFORE,

        /** The {@code after} task of the parent. */
        AFTER
    }

    /**
     * Returns the node type.
     *
     * @return the node type; never {@code null}
     */
    NodeType nodeType();

    /**
     * Returns the stable occurrence identifier.
     *
     * @return the identifier; never {@code null}
     */
    String occurrenceId();

    /**
     * Returns the stable definition identifier of the underlying definition node.
     *
     * @return the definition identifier; never {@code null}
     */
    String definitionId();

    /**
     * Returns the parent occurrence identifier.
     *
     * @return the parent identifier, or an empty optional for the root
     */
    Optional<String> parentOccurrenceId();

    /**
     * Returns the display name.
     *
     * @return the name; never {@code null}
     */
    String name();

    /**
     * Returns the display-name path from the run root.
     *
     * <p>Framework scaffolding added by factory discovery (the synthetic root, the hook-gating group, and the factory
     * group) is excluded, so a factory occurrence's path starts at the factory name instead of repeating a constant
     * framework prefix. Stable identity always comes from {@link #occurrenceId()}, not from the path.
     *
     * @return the path; never {@code null}
     */
    String path();

    /**
     * Returns the plan parameters declared on this node.
     *
     * <p>A parameter is a value the node declared with {@code bind}, rendered once when the plan was built with
     * {@link Object#toString()} and truncated to 256 characters plus {@code …}. Parameters belong to the node that
     * declared them: they are never copied onto descendants, and a value stored at runtime with
     * {@link Context#put(Key, Object)} is never reported.
     *
     * @return the immutable rendered parameters, in declaration order; never {@code null}
     */
    Map<String, String> parameters();

    /**
     * Returns where this node sits in its parent's lifecycle.
     *
     * @return the slot; never {@code null}
     */
    Slot slot();

    /**
     * Returns the occurrence tags, including factory annotation tags on a discovered root task and its attempts.
     *
     * @return the immutable tags; never {@code null}
     */
    List<String> tags();

    /**
     * Returns the named pool of a parallel task.
     *
     * <p>An anonymous pool reports an empty optional.
     *
     * @return the pool name, or an empty optional
     */
    Optional<String> pool();

    /**
     * Returns the exclusive lock name.
     *
     * @return the lock name, or an empty optional
     */
    Optional<String> isolated();

    /**
     * Returns the child names in effective execution order.
     *
     * @return the immutable ordered names; never {@code null}
     */
    List<String> executionOrder();

    /**
     * Returns the aggregate status.
     *
     * @return the status; never {@code null}
     */
    Status status();

    /**
     * Returns the phase results in phase order.
     *
     * @return the immutable phase results; never {@code null}
     */
    List<PhaseResult> phases();

    /**
     * Returns the child results in structural order.
     *
     * <p>For a retried or repeated occurrence the children are the {@link NodeType#ATTEMPT} nodes of that occurrence.
     *
     * @return the immutable children; never {@code null}
     */
    List<TaskResult> children();

    /**
     * Returns this occurrence's recorded failures in deterministic order.
     *
     * @return the immutable failures; never {@code null}
     */
    List<Failure> failures();

    /**
     * Returns the explicit reason for a skip, cancellation, or timeout.
     *
     * @return the reason, or an empty optional
     */
    Optional<String> reason();

    /**
     * Returns the 1-based attempt or iteration index of an {@link NodeType#ATTEMPT} node.
     *
     * @return the attempt index, or zero for a task node
     */
    int attempt();

    /**
     * Returns when the occurrence became ready.
     *
     * @return the instant, or an empty optional
     */
    Optional<Instant> queuedAt();

    /**
     * Returns when the occurrence was admitted.
     *
     * @return the instant, or an empty optional
     */
    Optional<Instant> admittedAt();

    /**
     * Returns when the occurrence started executing user work.
     *
     * @return the instant, or an empty optional
     */
    Optional<Instant> startedAt();

    /**
     * Returns when the occurrence reached its terminal status.
     *
     * @return the instant, or an empty optional
     */
    Optional<Instant> completedAt();

    /**
     * Returns the admission wait.
     *
     * @return the wait, or an empty optional
     */
    Optional<Duration> waitDuration();

    /**
     * Returns the execution duration before finalization started.
     *
     * @return the duration, or an empty optional
     */
    Optional<Duration> executionDuration();

    /**
     * Returns the finalization duration of the {@code after} phase.
     *
     * @return the duration, or an empty optional
     */
    Optional<Duration> finalizationDuration();

    /**
     * Returns whether a timeout expired for this occurrence.
     *
     * @return {@code true} when the timeout expired
     */
    boolean timedOut();
}
