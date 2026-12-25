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

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The immutable outcome of one Paramixel run.
 *
 * <p>{@link #status()} is the semantic aggregate status of the run and is never rewritten to reflect exit-code policy.
 * {@link #exitCode()} applies the configured mapping ({@code failureOnSkip}, {@code failureOnAbort},
 * {@code failIfNoTests}) and accounts for infrastructure failures such as incomplete listener reporting. It is the
 * single authority for a process exit code.
 *
 * <p>{@link #isQuiescent()} is the honesty flag for timeouts. It is {@code true} for a normally settled run, where no
 * framework worker, permit, or finalizer remains active. It is {@code false} when a hook ignored cooperative
 * cancellation past the shutdown grace period: user work may still be running, finalizers were deliberately withheld
 * to avoid touching resources that the stuck hook is still mutating, and permits may still be held. A non-quiescent
 * run never reports clean finalization, and its exit code is non-zero. Task quiescence is independent of listener
 * delivery: a stalled reporting callback can outlive a quiescent task run.
 *
 * <p>This type is read-only; the framework supplies the only implementation.
 */
public interface Result {

    /**
     * Returns the stable run identifier.
     *
     * @return the identifier; never {@code null}
     */
    String runId();

    /**
     * Returns the semantic aggregate status.
     *
     * @return the status; never {@code null}
     */
    Status status();

    /**
     * Returns the process exit code implied by this result and the effective configuration.
     *
     * @return zero for a clean pass, non-zero otherwise
     */
    int exitCode();

    /**
     * Returns whether the run settled completely.
     *
     * @return {@code true} when no task worker, permit, finalizer, or hook remains active
     */
    boolean isQuiescent();

    /**
     * Returns when the run started.
     *
     * @return the start instant, or an empty optional
     */
    Optional<Instant> startedAt();

    /**
     * Returns when the run completed.
     *
     * @return the completion instant, or an empty optional
     */
    Optional<Instant> completedAt();

    /**
     * Returns the root result node.
     *
     * @return the root, or an empty optional when nothing was executed
     */
    Optional<TaskResult> root();

    /**
     * Returns run-level failures: infrastructure defects and listener failures that are not attributable to one test.
     *
     * @return the immutable failures; never {@code null}
     */
    List<Failure> failures();

    /**
     * Returns run-level diagnostics, including warnings and infrastructure notes, in delivery order.
     *
     * @return the immutable diagnostics; never {@code null}
     */
    List<Diagnostic> diagnostics();

    /**
     * Returns a redacted summary of the effective configuration.
     *
     * @return the immutable summary; never {@code null}
     */
    Map<String, String> configurationSummary();

    /**
     * Returns the single run shuffle seed.
     *
     * <p>The seed comes from {@link Runner.Builder#shuffle(long)} or is generated randomly; it reproduces the same
     * order for every shuffled task in the run.
     *
     * @return the seed, or an empty optional when no seed is recorded
     */
    Optional<Long> shuffleSeed();

    /**
     * Returns the number of executed task occurrences, excluding attempt nodes.
     *
     * @return the occurrence count
     */
    int occurrenceCount();

    /**
     * Returns the number of attempt or iteration nodes.
     *
     * @return the attempt count
     */
    int attemptCount();

    /**
     * Returns the number of passed task occurrences.
     *
     * <p>Counters include container occurrences: a task whose children all pass is itself passed. The status counters
     * therefore sum to {@link #occurrenceCount()} for a terminal run. Counters count each logical occurrence once, so a
     * successful retry contributes one passed occurrence and {@link #attemptCount()} increments, while the failed inner
     * steps of an earlier attempt remain visible only as {@code ATTEMPT} nodes in the result tree.
     *
     * @return the passed count
     */
    int passedCount();

    /**
     * Returns the number of failed task occurrences.
     *
     * @return the failed count
     */
    int failedCount();

    /**
     * Returns the number of skipped task occurrences.
     *
     * @return the skipped count
     */
    int skippedCount();

    /**
     * Returns the number of aborted task occurrences.
     *
     * @return the aborted count
     */
    int abortedCount();

    /**
     * Returns the number of canceled task occurrences.
     *
     * @return the canceled count
     */
    int canceledCount();

    /**
     * Returns the number of task occurrences whose timeout expired.
     *
     * @return the timeout count
     */
    int timedOutCount();
}
