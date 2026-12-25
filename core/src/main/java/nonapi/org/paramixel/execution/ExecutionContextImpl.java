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
import java.util.Optional;
import org.paramixel.api.Configuration;
import org.paramixel.api.Context;
import org.paramixel.api.Key;
import org.paramixel.api.exception.ContextException;

/**
 * The {@link Context} view handed to user hooks.
 *
 * <p>A context is bound to one occurrence and one attempt. It exposes identity, cancellation state, and typed entries;
 * it never exposes a mutable execution handle.
 */
final class ExecutionContextImpl implements Context {

    private final ExecutionEngine engine;
    private final OccurrenceState state;
    private final OccurrenceState.Attempt writerAttempt;
    private final OccurrenceState.Attempt scope;

    ExecutionContextImpl(final ExecutionEngine engine, final OccurrenceState state) {
        this.engine = Objects.requireNonNull(engine, "engine is null");
        this.state = Objects.requireNonNull(state, "state is null");
        this.writerAttempt = state.attempt;
        this.scope = state.scopeAttempt();
    }

    @Override
    public Configuration configuration() {
        return engine.configuration();
    }

    @Override
    public String runId() {
        return engine.runId();
    }

    @Override
    public String occurrenceId() {
        return state.id;
    }

    @Override
    public Optional<String> parentOccurrenceId() {
        return Optional.ofNullable(state.parent == null ? null : state.parent.id);
    }

    @Override
    public String name() {
        return state.name;
    }

    @Override
    public String path() {
        return state.path;
    }

    @Override
    public List<String> tags() {
        return state.compiled.tags();
    }

    @Override
    public Optional<String> cancellationReason() {
        return Optional.ofNullable(state.cancellationReason());
    }

    @Override
    public <T> T require(final Key<T> key) {
        Objects.requireNonNull(key, "key is null");
        final var entry = state.findEntry(key.name());
        if (entry == null) {
            throw new ContextException(
                    key.name(), state.path, "No context entry named \"" + key.name() + "\" at " + state.path);
        }
        requireType(key, entry);
        return key.type().cast(entry.value());
    }

    @Override
    public <T> Optional<T> find(final Key<T> key) {
        Objects.requireNonNull(key, "key is null");
        final var entry = state.findEntry(key.name());
        if (entry == null) {
            return Optional.empty();
        }
        requireType(key, entry);
        return Optional.of(key.type().cast(entry.value()));
    }

    @Override
    public <T> void put(final Key<T> key, final T value) {
        Objects.requireNonNull(key, "key is null");
        Objects.requireNonNull(value, "value is null");
        if (state.isBoundName(key.name())) {
            throw new ContextException(
                    key.name(),
                    state.path,
                    "Context entry \"" + key.name() + "\" at " + state.path
                            + " is bound by bind(...) and cannot be overwritten by put(...)");
        }
        final var target = writableScope();
        if (target != null) {
            final var existing = target.context.get(key.name());
            if (existing != null) {
                requireType(key, existing);
            }
            target.context.put(key.name(), new OccurrenceState.Entry(key, value));
        }
    }

    @Override
    public void remove(final Key<?> key) {
        Objects.requireNonNull(key, "key is null");
        if (state.isBoundName(key.name())) {
            throw new ContextException(
                    key.name(),
                    state.path,
                    "Context entry \"" + key.name() + "\" at " + state.path
                            + " is bound by bind(...) and cannot be removed");
        }
        final var target = writableScope();
        if (target != null) {
            target.context.remove(key.name());
        }
    }

    private void requireType(final Key<?> key, final OccurrenceState.Entry entry) {
        if (!entry.key().type().equals(key.type())) {
            throw new ContextException(
                    key.name(),
                    state.path,
                    "Context entry \"" + key.name() + "\" at " + state.path + " holds "
                            + entry.key().type().getName() + " but "
                            + key.type().getName() + " was requested");
        }
    }

    /**
     * Returns the attempt this context may write to, or {@code null} when the write must be discarded.
     *
     * <p>A write is discarded when the writer's own attempt has been superseded (a timeout, a cancellation, or a hook
     * that ignored interruption), when the scope owner has moved on to another attempt, or when the scope was already
     * closed and cleared. Without this, an abandoned hook could contaminate the next attempt.
     *
     * @return the writable attempt, or {@code null}
     */
    private OccurrenceState.Attempt writableScope() {
        if (scope == null || scope.contextClosed) {
            return null;
        }
        if (state.attempt != writerAttempt) {
            return null;
        }
        if (state.scopeAttempt() != scope) {
            return null;
        }
        return scope;
    }
}
