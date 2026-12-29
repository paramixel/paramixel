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

import org.paramixel.api.Context;
import org.paramixel.api.Paramixel;
import org.paramixel.api.Sequential;
import org.paramixel.api.Task;

/**
 * A factory whose builder tags and annotation tags overlap, proving that annotation tags are appended after builder
 * tags without duplicates.
 */
public final class TagInheritanceFixture {

    private TagInheritanceFixture() {
        // Intentionally empty
    }

    /**
     * Returns a definition with its own tags.
     *
     * @return the definition
     */
    @Paramixel.Tag("shared")
    @Paramixel.Tag("annotation")
    @Paramixel.TaskFactory
    public static Task factory() {
        return Sequential.builder("tagged")
                .tags("own", "shared")
                .step("run", TagInheritanceFixture::run)
                .build();
    }

    /**
     * Records this fixture's execution.
     *
     * @param context the execution context
     */
    private static void run(final Context context) {
        DiscoveryFixtures.RECORDED.add("tagged");
    }
}
