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

package nonapi.org.paramixel.execution;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.paramixel.api.Failure;
import org.paramixel.api.PhaseResult;
import org.paramixel.api.Status;
import org.paramixel.api.TaskResult;

/**
 * The immutable implementation of {@link TaskResult}.
 */
public final class TaskResultImpl implements TaskResult {

    private final NodeType nodeType;
    private final String occurrenceId;
    private final String definitionId;
    private final String parentOccurrenceId;
    private final String name;
    private final String path;
    private final Map<String, String> parameters;
    private final Slot slot;
    private final List<String> tags;
    private final String pool;
    private final String isolated;
    private final List<String> executionOrder;
    private final Status status;
    private final List<PhaseResult> phases;
    private final List<TaskResult> children;
    private final List<Failure> failures;
    private final String reason;
    private final int attempt;
    private final Instant queuedAt;
    private final Instant admittedAt;
    private final Instant startedAt;
    private final Instant completedAt;
    private final Duration waitDuration;
    private final Duration executionDuration;
    private final Duration finalizationDuration;
    private final boolean timedOut;

    private TaskResultImpl(final Builder builder) {
        this.nodeType = builder.nodeType;
        this.occurrenceId = builder.identity.occurrenceId();
        this.definitionId = builder.identity.definitionId();
        this.parentOccurrenceId = builder.identity.parentOccurrenceId();
        this.name = builder.identity.name();
        this.path = builder.identity.path();
        this.parameters = Collections.unmodifiableMap(new LinkedHashMap<>(builder.parameters));
        this.slot = builder.slot;
        this.tags = List.copyOf(builder.tags);
        this.pool = builder.attributes.pool();
        this.isolated = builder.attributes.isolated();
        this.executionOrder = List.copyOf(builder.attributes.executionOrder());
        this.status = builder.status;
        this.phases = List.copyOf(builder.phases);
        this.children = List.copyOf(builder.children);
        this.failures = List.copyOf(builder.failures);
        this.reason = builder.reason;
        this.attempt = builder.attempt;
        this.queuedAt = builder.timings.queuedAt();
        this.admittedAt = builder.timings.admittedAt();
        this.startedAt = builder.timings.startedAt();
        this.completedAt = builder.timings.completedAt();
        this.waitDuration = builder.timings.waitDuration();
        this.executionDuration = builder.timings.executionDuration();
        this.finalizationDuration = builder.timings.finalizationDuration();
        this.timedOut = builder.timedOut;
    }

    /**
     * Returns a new builder.
     *
     * @return a builder; never {@code null}
     */
    public static Builder builder() {
        return new Builder();
    }

    @Override
    public NodeType nodeType() {
        return nodeType;
    }

    @Override
    public String occurrenceId() {
        return occurrenceId;
    }

    @Override
    public String definitionId() {
        return definitionId;
    }

    @Override
    public Optional<String> parentOccurrenceId() {
        return Optional.ofNullable(parentOccurrenceId);
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public String path() {
        return path;
    }

    @Override
    public Map<String, String> parameters() {
        return parameters;
    }

    @Override
    public Slot slot() {
        return slot;
    }

    @Override
    public List<String> tags() {
        return tags;
    }

    @Override
    public Optional<String> pool() {
        return Optional.ofNullable(pool);
    }

    @Override
    public Optional<String> isolated() {
        return Optional.ofNullable(isolated);
    }

    @Override
    public List<String> executionOrder() {
        return executionOrder;
    }

    @Override
    public Status status() {
        return status;
    }

    @Override
    public List<PhaseResult> phases() {
        return phases;
    }

    @Override
    public List<TaskResult> children() {
        return children;
    }

    @Override
    public List<Failure> failures() {
        return failures;
    }

    @Override
    public Optional<String> reason() {
        return Optional.ofNullable(reason);
    }

    @Override
    public int attempt() {
        return attempt;
    }

    @Override
    public Optional<Instant> queuedAt() {
        return Optional.ofNullable(queuedAt);
    }

    @Override
    public Optional<Instant> admittedAt() {
        return Optional.ofNullable(admittedAt);
    }

    @Override
    public Optional<Instant> startedAt() {
        return Optional.ofNullable(startedAt);
    }

    @Override
    public Optional<Instant> completedAt() {
        return Optional.ofNullable(completedAt);
    }

    @Override
    public Optional<Duration> waitDuration() {
        return Optional.ofNullable(waitDuration);
    }

    @Override
    public Optional<Duration> executionDuration() {
        return Optional.ofNullable(executionDuration);
    }

    @Override
    public Optional<Duration> finalizationDuration() {
        return Optional.ofNullable(finalizationDuration);
    }

    @Override
    public boolean timedOut() {
        return timedOut;
    }

    @Override
    public String toString() {
        return nodeType + "[" + occurrenceId + " " + path + " " + status + "]";
    }

    /** The identity values a {@link Builder} collects through {@link Builder#identity}. */
    private record Identity(
            String occurrenceId, String definitionId, String parentOccurrenceId, String name, String path) {}

    /** The scheduling attributes a {@link Builder} collects through {@link Builder#attributes}. */
    private record Attributes(String pool, String isolated, List<String> executionOrder) {}

    /** The timing values a {@link Builder} collects through {@link Builder#timings}. */
    private record Timings(
            Instant queuedAt,
            Instant admittedAt,
            Instant startedAt,
            Instant completedAt,
            Duration waitDuration,
            Duration executionDuration,
            Duration finalizationDuration) {}

    /**
     * Builds immutable {@link TaskResultImpl} instances.
     */
    public static final class Builder {

        private NodeType nodeType = NodeType.TASK;
        private Identity identity = new Identity(null, null, null, null, null);
        private Map<String, String> parameters = new LinkedHashMap<>();
        private Slot slot = Slot.CHILD;
        private List<String> tags = new ArrayList<>();
        private Attributes attributes = new Attributes(null, null, List.of());
        private Status status;
        private List<PhaseResult> phases = new ArrayList<>();
        private List<TaskResult> children = new ArrayList<>();
        private List<Failure> failures = new ArrayList<>();
        private String reason;
        private int attempt;
        private Timings timings = new Timings(null, null, null, null, null, null, null);
        private boolean timedOut;

        private Builder() {
            // Intentionally empty
        }

        /**
         * Sets the node type.
         *
         * @param nodeType the node type; must not be {@code null}
         * @return this builder
         */
        public Builder nodeType(final NodeType nodeType) {
            this.nodeType = Objects.requireNonNull(nodeType, "nodeType is null");
            return this;
        }

        /**
         * Sets the attempt index.
         *
         * @param attempt the 1-based attempt index, or zero for a task node
         * @return this builder
         */
        public Builder attempt(final int attempt) {
            this.attempt = attempt;
            return this;
        }

        /**
         * Sets identity fields.
         *
         * @param occurrenceId the occurrence identifier; must not be {@code null}
         * @param definitionId the definition identifier; must not be {@code null}
         * @param parentOccurrenceId the parent identifier, or {@code null}
         * @param name the display name; must not be {@code null}
         * @param path the display path; must not be {@code null}
         * @return this builder
         */
        public Builder identity(
                final String occurrenceId,
                final String definitionId,
                final String parentOccurrenceId,
                final String name,
                final String path) {
            this.identity = new Identity(occurrenceId, definitionId, parentOccurrenceId, name, path);
            return this;
        }

        /**
         * Sets the rendered plan parameters.
         *
         * @param values the parameters; must not be {@code null}
         * @return this builder
         */
        public Builder parameters(final Map<String, String> values) {
            this.parameters = new LinkedHashMap<>(Objects.requireNonNull(values, "parameters is null"));
            return this;
        }

        /**
         * Sets where this node sits in its parent's lifecycle.
         *
         * @param value the slot; must not be {@code null}
         * @return this builder
         */
        public Builder slot(final Slot value) {
            this.slot = Objects.requireNonNull(value, "slot is null");
            return this;
        }

        /**
         * Sets the tags.
         *
         * @param values the tags; must not be {@code null}
         * @return this builder
         */
        public Builder tags(final List<String> values) {
            this.tags = new ArrayList<>(values);
            return this;
        }

        /**
         * Sets the structural attributes.
         *
         * @param pool the named pool, or {@code null}
         * @param isolated the lock name, or {@code null}
         * @param executionOrder the resolved child order; must not be {@code null}
         * @return this builder
         */
        public Builder attributes(final String pool, final String isolated, final List<String> executionOrder) {
            this.attributes = new Attributes(pool, isolated, new ArrayList<>(executionOrder));
            return this;
        }

        /**
         * Sets the status.
         *
         * @param status the aggregate status; must not be {@code null}
         * @return this builder
         */
        public Builder status(final Status status) {
            this.status = status;
            return this;
        }

        /**
         * Sets the phase results.
         *
         * @param values the phase results; must not be {@code null}
         * @return this builder
         */
        public Builder phases(final List<PhaseResult> values) {
            this.phases = new ArrayList<>(values);
            return this;
        }

        /**
         * Sets the children.
         *
         * @param values the child results; must not be {@code null}
         * @return this builder
         */
        public Builder children(final List<TaskResult> values) {
            this.children = new ArrayList<>(values);
            return this;
        }

        /**
         * Sets the failures.
         *
         * @param values the failures; must not be {@code null}
         * @return this builder
         */
        public Builder failures(final List<Failure> values) {
            this.failures = new ArrayList<>(values);
            return this;
        }

        /**
         * Sets the reason.
         *
         * @param reason the reason, or {@code null}
         * @return this builder
         */
        public Builder reason(final String reason) {
            this.reason = reason;
            return this;
        }

        /**
         * Sets the timing fields.
         *
         * @param queuedAt the ready instant, or {@code null}
         * @param admittedAt the admission instant, or {@code null}
         * @param startedAt the start instant, or {@code null}
         * @param completedAt the completion instant, or {@code null}
         * @param waitDuration the admission wait, or {@code null}
         * @param executionDuration the execution duration, or {@code null}
         * @param finalizationDuration the finalization duration, or {@code null}
         * @return this builder
         */
        public Builder timings(
                final Instant queuedAt,
                final Instant admittedAt,
                final Instant startedAt,
                final Instant completedAt,
                final Duration waitDuration,
                final Duration executionDuration,
                final Duration finalizationDuration) {
            this.timings = new Timings(
                    queuedAt,
                    admittedAt,
                    startedAt,
                    completedAt,
                    waitDuration,
                    executionDuration,
                    finalizationDuration);
            return this;
        }

        /**
         * Sets whether a timeout expired.
         *
         * @param timedOut whether the timeout expired
         * @return this builder
         */
        public Builder timedOut(final boolean timedOut) {
            this.timedOut = timedOut;
            return this;
        }

        /**
         * Builds the snapshot.
         *
         * @return the immutable result node; never {@code null}
         * @throws NullPointerException if a required field is missing
         */
        public TaskResultImpl build() {
            Objects.requireNonNull(identity.occurrenceId(), "occurrenceId is null");
            Objects.requireNonNull(identity.definitionId(), "definitionId is null");
            Objects.requireNonNull(identity.name(), "name is null");
            Objects.requireNonNull(identity.path(), "path is null");
            Objects.requireNonNull(status, "status is null");
            Objects.requireNonNull(slot, "slot is null");
            return new TaskResultImpl(this);
        }
    }
}
