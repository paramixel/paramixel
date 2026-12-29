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
import java.util.Optional;

/**
 * One lifecycle event of one occurrence, delivered to a {@link Listener}.
 *
 * <p>Events carry the run, occurrence, parent, attempt, phase, and a per-run monotonic sequence number. Events for the
 * same occurrence always arrive in legal phase order; events for unrelated parallel branches interleave and imply no
 * relative causality beyond their sequence numbers.
 *
 * <p>The lifecycle position comes from {@link #phase()}. {@link #status()} is present only for events that carry an
 * outcome: {@code ADMITTED} carries none.
 *
 * <p>{@link #elapsed()} carries the occurrence duration for terminal and timeout events so a listener can render timing
 * without tracking admission timestamps itself. Other phases have no elapsed value.
 *
 * <p>This type is read-only; the framework supplies the only implementation.
 */
public interface TaskEvent {

    /**
     * Returns the per-run monotonic sequence number.
     *
     * @return the sequence number
     */
    long sequence();

    /**
     * Returns the run identifier.
     *
     * @return the identifier; never {@code null}
     */
    String runId();

    /**
     * Returns the occurrence identifier.
     *
     * @return the identifier; never {@code null}
     */
    String occurrenceId();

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
     * Returns the display path.
     *
     * @return the path; never {@code null}
     */
    String path();

    /**
     * Returns the phase.
     *
     * @return the phase; never {@code null}
     */
    TaskPhase phase();

    /**
     * Returns the 1-based attempt index.
     *
     * @return the attempt index; at least one
     */
    int attempt();

    /**
     * Returns the status of the phase, or the terminal status for a {@link TaskPhase#TERMINAL} event.
     *
     * @return the status, or an empty optional for an event without an outcome
     */
    Optional<Status> status();

    /**
     * Returns the event instant.
     *
     * @return the instant; never {@code null}
     */
    Instant timestamp();

    /**
     * Returns the occurrence duration for a terminal or timeout event.
     *
     * @return the elapsed duration, or an empty optional for other phases
     */
    Optional<Duration> elapsed();
}
