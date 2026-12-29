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

/**
 * A write-only target that a {@link Binder} contributes values to.
 *
 * <p>Bindings expose no read, remove, or contains operation: a binder declares what it owns and cannot inspect or
 * replace the values contributed by others.
 */
public interface Bindings {

    /**
     * Binds a value under the key.
     *
     * @param <T> the value type
     * @param key the key; must not be {@code null}
     * @param value the value; must not be {@code null}
     * @return these bindings
     * @throws NullPointerException if {@code key} or {@code value} is {@code null}
     * @throws IllegalArgumentException if the key name is already bound on the node
     */
    <T> Bindings bind(Key<T> key, T value);
}
