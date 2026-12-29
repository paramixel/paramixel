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

package nonapi.org.paramixel;

import java.util.Objects;
import org.paramixel.api.Configuration;

/**
 * Internal helpers for reading {@link Configuration} values.
 */
public final class ConfigurationSupport {

    private ConfigurationSupport() {
        // Intentionally empty
    }

    /**
     * Parses a Paramixel boolean value.
     *
     * @param value the value, or {@code null}
     * @return {@code true} only when the trimmed value is {@code "true"} ignoring case
     */
    public static boolean parseBoolean(final String value) {
        return value != null && "true".equalsIgnoreCase(value.strip());
    }

    /**
     * Parses a Paramixel boolean value with a default.
     *
     * @param value the value, or {@code null}
     * @param defaultValue the value to use when {@code value} is {@code null}
     * @return the parsed value, or {@code defaultValue}
     */
    public static boolean parseBoolean(final String value, final boolean defaultValue) {
        return value == null ? defaultValue : parseBoolean(value);
    }

    /**
     * Returns the configuration key that sizes the named pool.
     *
     * @param pool the pool name; must not be {@code null}
     * @return {@code paramixel.parallelism.<pool>}; never {@code null}
     * @throws NullPointerException if {@code pool} is {@code null}
     */
    public static String poolKey(final String pool) {
        return Configuration.PARALLELISM_POOL_PREFIX + Objects.requireNonNull(pool, "pool is null");
    }
}
