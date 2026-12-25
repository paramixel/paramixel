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

package nonapi.org.paramixel.compiler;

import java.util.Objects;
import java.util.Optional;
import org.paramixel.api.Diagnostic;

/**
 * The immutable implementation of {@link Diagnostic}.
 *
 * <p>Diagnostics are collected rather than thrown one at a time, so a single definition review can list every
 * independent problem. An error prevents execution; a warning does not.
 */
public final class DiagnosticImpl implements Diagnostic {

    private final Severity severity;
    private final String code;
    private final String message;
    private final String path;
    private final String hint;

    /**
     * Creates a diagnostic.
     *
     * @param severity the severity; must not be {@code null}
     * @param code the stable rule identifier; must not be {@code null}
     * @param path the task path, or an empty string for a run-level diagnostic; must not be {@code null}
     * @param message the description; must not be {@code null}
     * @param hint a concrete repair hint, or {@code null}
     * @throws NullPointerException if a required argument is {@code null}
     */
    public DiagnosticImpl(
            final Severity severity, final String code, final String path, final String message, final String hint) {
        this.severity = Objects.requireNonNull(severity, "severity is null");
        this.code = Objects.requireNonNull(code, "code is null");
        this.message = Objects.requireNonNull(message, "message is null");
        this.path = Objects.requireNonNull(path, "path is null");
        this.hint = hint;
    }

    /**
     * Creates an error.
     *
     * @param code the stable rule identifier; must not be {@code null}
     * @param path the task path; must not be {@code null}
     * @param message the description; must not be {@code null}
     * @param hint a concrete repair hint, or {@code null}
     * @return the diagnostic; never {@code null}
     */
    public static DiagnosticImpl error(final String code, final String path, final String message, final String hint) {
        return new DiagnosticImpl(Severity.ERROR, code, path, message, hint);
    }

    /**
     * Creates a warning.
     *
     * @param code the stable rule identifier; must not be {@code null}
     * @param path the task path, or an empty string; must not be {@code null}
     * @param message the description; must not be {@code null}
     * @param hint a concrete review hint, or {@code null}
     * @return the diagnostic; never {@code null}
     */
    public static DiagnosticImpl warning(
            final String code, final String path, final String message, final String hint) {
        return new DiagnosticImpl(Severity.WARNING, code, path, message, hint);
    }

    /**
     * Creates a run-level warning with an empty path.
     *
     * @param code the stable rule identifier; must not be {@code null}
     * @param message the description; must not be {@code null}
     * @return the diagnostic; never {@code null}
     */
    public static DiagnosticImpl warning(final String code, final String message) {
        return new DiagnosticImpl(Severity.WARNING, code, "", message, null);
    }

    @Override
    public Severity severity() {
        return severity;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public String path() {
        return path;
    }

    @Override
    public Optional<String> hint() {
        return Optional.ofNullable(hint);
    }

    @Override
    public String toString() {
        return severity + " [" + code + "] " + path + ": " + message + (hint == null ? "" : " — " + hint);
    }
}
