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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

/** Version metadata loading and its documented UNKNOWN fallback. */
class VersionTest {

    @Test
    void malformedUnicodeReturnsUnknownAndClosesTheResource() {
        final var closed = new AtomicBoolean();
        final var stream =
                new ByteArrayInputStream("paramixel.core.version=\\u12G4\n".getBytes(StandardCharsets.US_ASCII)) {
                    @Override
                    public void close() throws IOException {
                        closed.set(true);
                        super.close();
                    }
                };

        assertThat(Version.loadVersion(name -> stream)).isEqualTo(Version.UNKNOWN);
        assertThat(closed).isTrue();
    }

    @Test
    void ioFailureReturnsUnknownAndClosesTheResource() {
        final var closed = new AtomicBoolean();
        final var stream = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("unreadable metadata");
            }

            @Override
            public void close() {
                closed.set(true);
            }
        };

        assertThat(Version.loadVersion(name -> stream)).isEqualTo(Version.UNKNOWN);
        assertThat(closed).isTrue();
    }

    @Test
    void absentOrBlankVersionReturnsUnknown() {
        assertThat(Version.loadVersion(name -> null)).isEqualTo(Version.UNKNOWN);
        for (var text : new String[] {"", "paramixel.core.version=  \n"}) {
            assertThat(Version.loadVersion(name -> new ByteArrayInputStream(text.getBytes(StandardCharsets.US_ASCII))))
                    .isEqualTo(Version.UNKNOWN);
        }
    }

    @Test
    void validVersionIsReadFromTheMetadata() {
        assertThat(Version.loadVersion(name -> new ByteArrayInputStream(
                        "paramixel.core.version=7.0.0-ALPHA-1\n".getBytes(StandardCharsets.US_ASCII))))
                .isEqualTo("7.0.0-ALPHA-1");
    }
}
