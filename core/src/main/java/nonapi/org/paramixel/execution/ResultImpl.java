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

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import nonapi.org.paramixel.compiler.DiagnosticImpl;
import org.paramixel.api.Diagnostic;
import org.paramixel.api.Failure;
import org.paramixel.api.Result;
import org.paramixel.api.Status;
import org.paramixel.api.TaskResult;

/**
 * The immutable implementation of {@link Result}.
 */
public final class ResultImpl implements Result {

    private final String runId;
    private final Status status;
    private final int exitCode;
    private final boolean quiescent;
    private final Instant startedAt;
    private final Instant completedAt;
    private final TaskResult root;
    private final List<Failure> failures;
    private final List<Diagnostic> diagnostics;
    private final Map<String, String> configurationSummary;
    private final Long shuffleSeed;
    private final int occurrenceCount;
    private final int attemptCount;
    private final int passedCount;
    private final int failedCount;
    private final int skippedCount;
    private final int abortedCount;
    private final int canceledCount;
    private final int timedOutCount;

    /**
     * Creates a result.
     *
     * @param runId the stable run identifier; must not be {@code null}
     * @param status the semantic aggregate status; must not be {@code null}
     * @param exitCode the process exit code
     * @param quiescent whether the run settled completely
     * @param startedAt the start instant, or {@code null}
     * @param completedAt the completion instant, or {@code null}
     * @param root the root result node, or {@code null} when nothing was executed
     * @param failures the run-level failures; must not be {@code null}
     * @param diagnostics the run-level diagnostics; must not be {@code null}
     * @param configurationSummary the redacted configuration summary; must not be {@code null}
     * @param shuffleSeed the run shuffle seed, or {@code null}
     * @param occurrenceCount the number of task occurrences, excluding attempt nodes
     * @param attemptCount the number of attempt or iteration nodes
     * @param passedCount the passed occurrence count
     * @param failedCount the failed occurrence count
     * @param skippedCount the skipped occurrence count
     * @param abortedCount the aborted occurrence count
     * @param canceledCount the canceled occurrence count
     * @param timedOutCount the timed-out occurrence count
     * @throws NullPointerException if a required argument is {@code null}
     * @throws IllegalArgumentException if a counter is negative or the counters are inconsistent
     */
    public ResultImpl(
            final String runId,
            final Status status,
            final int exitCode,
            final boolean quiescent,
            final Instant startedAt,
            final Instant completedAt,
            final TaskResult root,
            final List<Failure> failures,
            final List<Diagnostic> diagnostics,
            final Map<String, String> configurationSummary,
            final Long shuffleSeed,
            final int occurrenceCount,
            final int attemptCount,
            final int passedCount,
            final int failedCount,
            final int skippedCount,
            final int abortedCount,
            final int canceledCount,
            final int timedOutCount) {
        this.runId = Objects.requireNonNull(runId, "runId is null");
        this.status = Objects.requireNonNull(status, "status is null");
        this.exitCode = exitCode;
        this.quiescent = quiescent;
        this.startedAt = startedAt;
        this.completedAt = completedAt;
        this.root = root;
        this.failures = List.copyOf(Objects.requireNonNull(failures, "failures is null"));
        this.diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics is null"));
        this.configurationSummary = Collections.unmodifiableMap(
                new TreeMap<>(Objects.requireNonNull(configurationSummary, "configurationSummary is null")));
        this.shuffleSeed = shuffleSeed;
        this.occurrenceCount = requireCount("occurrenceCount", occurrenceCount);
        this.attemptCount = requireCount("attemptCount", attemptCount);
        this.passedCount = requireCount("passedCount", passedCount);
        this.failedCount = requireCount("failedCount", failedCount);
        this.skippedCount = requireCount("skippedCount", skippedCount);
        this.abortedCount = requireCount("abortedCount", abortedCount);
        this.canceledCount = requireCount("canceledCount", canceledCount);
        this.timedOutCount = requireCount("timedOutCount", timedOutCount);
        final var statusTotal =
                (long) this.passedCount + this.failedCount + this.skippedCount + this.abortedCount + this.canceledCount;
        if (statusTotal > this.occurrenceCount) {
            throw new IllegalArgumentException(
                    "passedCount + failedCount + skippedCount + abortedCount + canceledCount must not exceed occurrenceCount: "
                            + statusTotal + " > " + this.occurrenceCount);
        }
        if (this.timedOutCount > this.occurrenceCount) {
            throw new IllegalArgumentException("timedOutCount must not exceed occurrenceCount: " + this.timedOutCount
                    + " > " + this.occurrenceCount);
        }
    }

    private static int requireCount(final String name, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must not be negative: " + value);
        }
        return value;
    }

    /**
     * Returns a copy of this result with additional run-level diagnostics appended.
     *
     * @param additional the diagnostics to append; must not be {@code null} or contain {@code null}
     * @return the new result, or this result when nothing is appended; never {@code null}
     */
    public ResultImpl mergeDiagnostics(final List<Diagnostic> additional) {
        Objects.requireNonNull(additional, "additional is null");
        if (additional.isEmpty()) {
            return this;
        }
        final var merged = new ArrayList<>(diagnostics);
        additional.forEach(value -> merged.add(Objects.requireNonNull(value, "diagnostic is null")));
        return copy(exitCode, failures, merged);
    }

    /**
     * Returns a copy with an additional run-level infrastructure failure and a nonzero exit code.
     *
     * @param failure the failure to record; must not be {@code null}
     * @return the new result; never {@code null}
     */
    public ResultImpl attachInfrastructureFailure(final Failure failure) {
        Objects.requireNonNull(failure, "failure is null");
        final var updatedFailures = new ArrayList<>(failures);
        updatedFailures.add(new FailureImpl(
                failure.phase(), failure.message(), failure.throwable().orElse(null), failures.isEmpty()));
        final var updatedDiagnostics = new ArrayList<>(diagnostics);
        updatedDiagnostics.add(DiagnosticImpl.warning(failure.phase(), failure.phase() + ": " + failure.message()));
        return copy(exitCode == 0 ? 1 : exitCode, updatedFailures, updatedDiagnostics);
    }

    private ResultImpl copy(final int code, final List<Failure> runFailures, final List<Diagnostic> runDiagnostics) {
        return new ResultImpl(
                runId,
                status,
                code,
                quiescent,
                startedAt,
                completedAt,
                root,
                runFailures,
                runDiagnostics,
                configurationSummary,
                shuffleSeed,
                occurrenceCount,
                attemptCount,
                passedCount,
                failedCount,
                skippedCount,
                abortedCount,
                canceledCount,
                timedOutCount);
    }

    @Override
    public String runId() {
        return runId;
    }

    @Override
    public Status status() {
        return status;
    }

    @Override
    public int exitCode() {
        return exitCode;
    }

    @Override
    public boolean isQuiescent() {
        return quiescent;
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
    public Optional<TaskResult> root() {
        return Optional.ofNullable(root);
    }

    @Override
    public List<Failure> failures() {
        return failures;
    }

    @Override
    public List<Diagnostic> diagnostics() {
        return diagnostics;
    }

    @Override
    public Map<String, String> configurationSummary() {
        return configurationSummary;
    }

    @Override
    public Optional<Long> shuffleSeed() {
        return Optional.ofNullable(shuffleSeed);
    }

    @Override
    public int occurrenceCount() {
        return occurrenceCount;
    }

    @Override
    public int attemptCount() {
        return attemptCount;
    }

    @Override
    public int passedCount() {
        return passedCount;
    }

    @Override
    public int failedCount() {
        return failedCount;
    }

    @Override
    public int skippedCount() {
        return skippedCount;
    }

    @Override
    public int abortedCount() {
        return abortedCount;
    }

    @Override
    public int canceledCount() {
        return canceledCount;
    }

    @Override
    public int timedOutCount() {
        return timedOutCount;
    }

    @Override
    public String toString() {
        return "Result[" + runId + " " + status + " exit=" + exitCode + " quiescent=" + quiescent + "]";
    }
}
