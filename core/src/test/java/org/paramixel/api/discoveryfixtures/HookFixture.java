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

package org.paramixel.api.discoveryfixtures;

import org.paramixel.api.Configuration;
import org.paramixel.api.Context;
import org.paramixel.api.Key;
import org.paramixel.api.Paramixel;
import org.paramixel.api.Sequential;
import org.paramixel.api.Task;

/**
 * Run-level hooks used by discovery tests.
 *
 * <p>The three definitions share one hook method and one step name. Each binds its own name, so the hook branches on
 * data instead of on a method reference, and every definition keeps the exact shape (and path) the discovery assertions
 * expect.
 */
public final class HookFixture {

    private static final Key<String> HOOK = Key.of("hook", String.class);

    private HookFixture() {
        // Intentionally empty
    }

    /**
     * Runs before the discovered factories.
     *
     * @return the hook definition
     */
    @Paramixel.BeforeRun
    public static Task beforeRun(final Configuration configuration) {
        DiscoveryFixtures.beforeRunConfiguration = configuration;
        return Sequential.builder("beforeRun")
                .bind(HOOK, "beforeRun")
                .step("run", HookFixture::run)
                .build();
    }

    /**
     * Runs after the discovered factories.
     *
     * @return the hook definition
     */
    @Paramixel.AfterRun
    public static Task afterRun(final Configuration configuration) {
        DiscoveryFixtures.afterRunConfiguration = configuration;
        return Sequential.builder("afterRun")
                .bind(HOOK, "afterRun")
                .step("run", HookFixture::run)
                .build();
    }

    /**
     * Runs before the normal after-all hook when the failure scenario is enabled.
     *
     * @return the failing hook definition, or {@code null}
     */
    @Paramixel.AfterRun
    public static Task failingAfterRun() {
        if (!DiscoveryFixtures.failAfterRun) {
            return null;
        }
        return Sequential.builder("failingAfterRun")
                .bind(HOOK, "failingAfterRun")
                .step("run", HookFixture::run)
                .build();
    }

    /**
     * Runs one of the three hook definitions.
     *
     * @param context the execution context
     */
    private static void run(final Context context) {
        final var name = context.require(HOOK);
        DiscoveryFixtures.RECORDED.add(name);
        if ("beforeRun".equals(name) && DiscoveryFixtures.failBeforeRun) {
            throw new IllegalStateException("beforeRun failed");
        }
        if ("failingAfterRun".equals(name)) {
            throw new IllegalStateException("afterRun failed");
        }
    }
}
