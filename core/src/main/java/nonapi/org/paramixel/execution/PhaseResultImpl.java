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

import java.util.List;
import java.util.Objects;
import org.paramixel.api.Failure;
import org.paramixel.api.PhaseResult;
import org.paramixel.api.Status;
import org.paramixel.api.TaskPhase;

/**
 * The immutable implementation of {@link PhaseResult}.
 */
public final class PhaseResultImpl implements PhaseResult {

    private final TaskPhase phase;
    private final String name;
    private final Status status;
    private final List<Failure> failures;

    /**
     * Creates a phase result.
     *
     * @param phase the phase; must not be {@code null}
     * @param name the phase instance name; must not be {@code null}
     * @param status the status; must not be {@code null}
     * @param failures the failures recorded for the phase; must not be {@code null} or contain {@code null}
     * @throws NullPointerException if any argument or element is {@code null}
     */
    public PhaseResultImpl(
            final TaskPhase phase, final String name, final Status status, final List<Failure> failures) {
        this.phase = Objects.requireNonNull(phase, "phase is null");
        this.name = Objects.requireNonNull(name, "name is null");
        this.status = Objects.requireNonNull(status, "status is null");
        this.failures = List.copyOf(Objects.requireNonNull(failures, "failures is null"));
    }

    @Override
    public TaskPhase phase() {
        return phase;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public Status status() {
        return status;
    }

    @Override
    public List<Failure> failures() {
        return failures;
    }

    @Override
    public String toString() {
        return phase + " " + name + " " + status;
    }
}
