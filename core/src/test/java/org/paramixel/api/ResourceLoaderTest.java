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

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import nonapi.org.paramixel.support.ResourceLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Class-loader fallback boundaries for configuration resources. */
class ResourceLoaderTest {

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void systemLoaderIsConsultedWhenTheDefiningLoaderCannotFindAResource(final boolean explicitLoader)
            throws Exception {
        final byte[] bytes;
        try (var source = ResourceLoader.class.getResourceAsStream("ResourceLoader.class")) {
            assertThat(source).isNotNull();
            bytes = source.readAllBytes();
        }
        final var name = ResourceLoader.class.getName();
        final var loader = new ClassLoader(null) {
            @Override
            protected Class<?> findClass(final String className) throws ClassNotFoundException {
                if (className.equals(name)) {
                    return defineClass(className, bytes, 0, bytes.length);
                }
                throw new ClassNotFoundException(className);
            }

            @Override
            public InputStream getResourceAsStream(final String resource) {
                return null;
            }
        };
        final var isolated = loader.loadClass(name);
        final var thread = Thread.currentThread();
        final var original = thread.getContextClassLoader();
        thread.setContextClassLoader(loader);
        try {
            final InputStream stream;
            if (explicitLoader) {
                stream = (InputStream) isolated.getMethod("getResourceAsStream", String.class, ClassLoader.class)
                        .invoke(null, "java/lang/Object.class", loader);
            } else {
                stream = (InputStream)
                        isolated.getMethod("getResourceAsStream", String.class).invoke(null, "java/lang/Object.class");
            }
            try (stream) {
                assertThat(stream).isNotNull();
                assertThat(stream.read()).isEqualTo(0xCA);
            }
        } finally {
            thread.setContextClassLoader(original);
        }
    }

    @Test
    void missingResourceReturnsNullAfterEveryFallback() {
        assertThat(ResourceLoader.getResourceAsStream("paramixel-review-missing-resource"))
                .isNull();
    }
}
