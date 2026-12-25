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

import java.util.Objects;

/**
 * A typed context key: a name paired with the exact type of the value bound under it.
 *
 * <p>Keys replace string-keyed context access with a checked, reusable constant. Two keys are equal only when both
 * their name and their type are equal, while {@link #toString()} returns just the name so messages stay readable.
 * Names must not be blank; bind names are unique per node, and two keys with the same name are a duplicate on one node
 * even when their types differ.
 *
 * @param <T> the type of the value the key names
 */
public final class Key<T> {

    private final String name;
    private final Class<T> type;

    private Key(final String name, final Class<T> type) {
        this.name = name;
        this.type = type;
    }

    /**
     * Returns the key with the supplied name and type.
     *
     * @param <T> the value type
     * @param name the key name; must not be {@code null} or blank
     * @param type the value type; must not be {@code null}
     * @return the key; never {@code null}
     * @throws NullPointerException if {@code name} or {@code type} is {@code null}
     * @throws IllegalArgumentException if {@code name} is blank
     */
    public static <T> Key<T> of(final String name, final Class<T> type) {
        Objects.requireNonNull(name, "name is null");
        Objects.requireNonNull(type, "type is null");
        if (name.isBlank()) {
            throw new IllegalArgumentException("Key name is blank");
        }
        return new Key<>(name, type);
    }

    /**
     * Returns the key name.
     *
     * @return the name; never {@code null} or blank
     */
    public String name() {
        return name;
    }

    /**
     * Returns the value type.
     *
     * @return the type; never {@code null}
     */
    public Class<T> type() {
        return type;
    }

    @Override
    public boolean equals(final Object obj) {
        if (this == obj) {
            return true;
        }
        return obj instanceof Key<?> other && name.equals(other.name) && type.equals(other.type);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, type);
    }

    @Override
    public String toString() {
        return name;
    }
}
