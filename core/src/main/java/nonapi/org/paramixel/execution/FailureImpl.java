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

import java.util.Objects;
import java.util.Optional;
import org.paramixel.api.Failure;

/**
 * The immutable implementation of {@link Failure}.
 */
public final class FailureImpl implements Failure {

    private final String phase;
    private final String message;
    private final Throwable throwable;
    private final boolean primary;

    /**
     * Creates a failure.
     *
     * @param phase the phase that failed; must not be {@code null}
     * @param message the description; must not be {@code null}
     * @param throwable the cause, or {@code null}
     * @param primary whether this is the primary failure of the occurrence
     * @throws NullPointerException if {@code phase} or {@code message} is {@code null}
     */
    public FailureImpl(final String phase, final String message, final Throwable throwable, final boolean primary) {
        this.phase = Objects.requireNonNull(phase, "phase is null");
        this.message = Objects.requireNonNull(message, "message is null");
        this.throwable = throwable;
        this.primary = primary;
    }

    @Override
    public String phase() {
        return phase;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public Optional<Throwable> throwable() {
        return Optional.ofNullable(throwable);
    }

    @Override
    public boolean isPrimary() {
        return primary;
    }

    @Override
    public String toString() {
        return phase + ": " + message + (primary ? " (primary)" : "");
    }
}
