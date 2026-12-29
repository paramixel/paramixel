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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.paramixel.api.support.RepeatPolicy;
import org.paramixel.api.support.RetryPolicy;

/**
 * The immutable state shared by every {@link Task} node.
 *
 * <p>This type is the implementation seam between {@link TaskBuilder} and the two built node types. It is package
 * private on purpose: authors see {@link Task} and its accessors, never the storage shape, so the accessors can be
 * widened without changing the authoring surface.
 */
final class TaskState {

    /**
     * The maximum number of characters of a rendered plan parameter; longer renderings are truncated.
     */
    static final int MAX_PARAMETER_LENGTH = 256;

    /**
     * The character appended to a truncated plan parameter.
     */
    static final String TRUNCATION_MARKER = "\u2026";

    /**
     * The kind of node this state describes.
     */
    enum Kind {
        SEQUENTIAL,
        PARALLEL
    }

    private final Kind kind;
    private final String name;
    private final boolean independent;
    private final Pool pool;
    private final Integer parallelism;
    private final List<Task> children;
    private final Hook hook;
    private final Task before;
    private final Task after;
    private final Map<Key<?>, Object> bindings;
    private final Map<String, String> parameters;
    private final List<String> tags;
    private final boolean shuffle;
    private final Condition onlyIf;
    private final Duration timeout;
    private final RetryPolicy retry;
    private final RepeatPolicy repeat;
    private final String isolated;

    TaskState(
            final Kind kind,
            final String name,
            final boolean independent,
            final Pool pool,
            final Integer parallelism,
            final List<Task> children,
            final Hook hook,
            final Task before,
            final Task after,
            final Map<Key<?>, Object> bindings,
            final Map<String, String> parameters,
            final List<String> tags,
            final boolean shuffle,
            final Condition onlyIf,
            final Duration timeout,
            final RetryPolicy retry,
            final RepeatPolicy repeat,
            final String isolated) {
        this.kind = Objects.requireNonNull(kind, "kind is null");
        this.name = Objects.requireNonNull(name, "name is null");
        this.independent = independent;
        this.pool = pool;
        this.parallelism = parallelism;
        this.children = List.copyOf(Objects.requireNonNull(children, "children is null"));
        this.hook = hook;
        this.before = before;
        this.after = after;
        this.bindings =
                Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(bindings, "bindings is null")));
        this.parameters = Collections.unmodifiableMap(
                new LinkedHashMap<>(Objects.requireNonNull(parameters, "parameters is null")));
        this.tags = List.copyOf(Objects.requireNonNull(tags, "tags is null"));
        this.shuffle = shuffle;
        this.onlyIf = onlyIf;
        this.timeout = timeout;
        this.retry = retry;
        this.repeat = repeat;
        this.isolated = isolated;
    }

    /**
     * Renders one bound value as a report parameter.
     *
     * <p>The rendering happens once, when the definition is built, so a report describes the plan that actually ran.
     * A rendering longer than {@value #MAX_PARAMETER_LENGTH} characters is truncated and marked with {@code …}.
     *
     * @param value the bound value; must not be {@code null}
     * @return the rendered parameter; never {@code null}
     */
    static String renderParameter(final Object value) {
        final var text = String.valueOf(value);
        if (text.length() <= MAX_PARAMETER_LENGTH) {
            return text;
        }
        return text.substring(0, MAX_PARAMETER_LENGTH) + TRUNCATION_MARKER;
    }

    Kind kind() {
        return kind;
    }

    String name() {
        return name;
    }

    boolean independent() {
        return independent;
    }

    Pool pool() {
        return pool;
    }

    Integer parallelism() {
        return parallelism;
    }

    List<Task> children() {
        return children;
    }

    Hook hook() {
        return hook;
    }

    Task before() {
        return before;
    }

    Task after() {
        return after;
    }

    Map<Key<?>, Object> bindings() {
        return bindings;
    }

    Map<String, String> parameters() {
        return parameters;
    }

    List<String> tags() {
        return tags;
    }

    boolean shuffle() {
        return shuffle;
    }

    Condition onlyIf() {
        return onlyIf;
    }

    Duration timeout() {
        return timeout;
    }

    RetryPolicy retry() {
        return retry;
    }

    RepeatPolicy repeat() {
        return repeat;
    }

    String isolated() {
        return isolated;
    }
}
