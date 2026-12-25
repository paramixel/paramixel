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
import java.util.Objects;
import java.util.Optional;
import org.paramixel.api.Status;
import org.paramixel.api.TaskEvent;
import org.paramixel.api.TaskPhase;

/**
 * The immutable implementation of {@link TaskEvent}.
 */
public final class TaskEventImpl implements TaskEvent {

    private final long sequence;
    private final String runId;
    private final String occurrenceId;
    private final String parentOccurrenceId;
    private final String name;
    private final String path;
    private final TaskPhase phase;
    private final int attempt;
    private final Status status;
    private final Instant timestamp;
    private final Duration elapsed;

    /**
     * Creates an event.
     *
     * @param sequence the per-run monotonic sequence number
     * @param runId the run identifier; must not be {@code null}
     * @param occurrenceId the occurrence identifier; must not be {@code null}
     * @param parentOccurrenceId the parent identifier, or {@code null}
     * @param name the display name; must not be {@code null}
     * @param path the display path; must not be {@code null}
     * @param phase the phase; must not be {@code null}
     * @param attempt the 1-based attempt index
     * @param status the status, or {@code null} when the event carries no outcome
     * @param timestamp the event instant; must not be {@code null}
     * @param elapsed the elapsed duration for terminal and timeout events, or {@code null}
     * @throws NullPointerException if a required argument is {@code null}
     */
    public TaskEventImpl(
            final long sequence,
            final String runId,
            final String occurrenceId,
            final String parentOccurrenceId,
            final String name,
            final String path,
            final TaskPhase phase,
            final int attempt,
            final Status status,
            final Instant timestamp,
            final Duration elapsed) {
        this.sequence = sequence;
        this.runId = Objects.requireNonNull(runId, "runId is null");
        this.occurrenceId = Objects.requireNonNull(occurrenceId, "occurrenceId is null");
        this.parentOccurrenceId = parentOccurrenceId;
        this.name = Objects.requireNonNull(name, "name is null");
        this.path = Objects.requireNonNull(path, "path is null");
        this.phase = Objects.requireNonNull(phase, "phase is null");
        this.attempt = attempt;
        this.status = status;
        this.timestamp = Objects.requireNonNull(timestamp, "timestamp is null");
        this.elapsed = elapsed;
    }

    @Override
    public long sequence() {
        return sequence;
    }

    @Override
    public String runId() {
        return runId;
    }

    @Override
    public String occurrenceId() {
        return occurrenceId;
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
    public TaskPhase phase() {
        return phase;
    }

    @Override
    public int attempt() {
        return attempt;
    }

    @Override
    public Optional<Status> status() {
        return Optional.ofNullable(status);
    }

    @Override
    public Instant timestamp() {
        return timestamp;
    }

    @Override
    public Optional<Duration> elapsed() {
        return Optional.ofNullable(elapsed);
    }

    @Override
    public String toString() {
        return "#" + sequence + " " + path + " " + phase + " " + (status == null ? "" : status);
    }
}
