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

package examples;

import org.paramixel.api.Context;
import org.paramixel.api.Paramixel;
import org.paramixel.api.Sequential;
import org.paramixel.api.Task;

/**
 * Demonstrates run-level before and after hooks.
 *
 * <p>Hooks are ordinary task definitions: {@code BeforeRun} runs before the discovered factories and gates them, and
 * {@code AfterRun} runs after the started run even when a discovered factory failed. Both are discovered globally, not
 * by the package selector, because they wrap the whole run.
 */
public final class ParamixelHooks {

    private ParamixelHooks() {
        // Intentionally empty
    }

    /**
     * Runs once before all discovered factories.
     *
     * @return the hook definition
     */
    @Paramixel.BeforeRun
    public static Task beforeRun() {
        return Sequential.builder(ParamixelHooks.class.getSimpleName() + ".beforeRun")
                .step("run-before", ParamixelHooks::runBefore)
                .build();
    }

    /**
     * Runs once after all discovered factories.
     *
     * @return the hook definition
     */
    @Paramixel.AfterRun
    public static Task afterRun() {
        return Sequential.builder(ParamixelHooks.class.getSimpleName() + ".afterRun")
                .step("run-after", ParamixelHooks::runAfter)
                .build();
    }

    /**
     * Prints the before-run line.
     *
     * @param context the execution context
     */
    private static void runBefore(final Context context) {
        System.out.println(ParamixelHooks.class.getSimpleName() + ".beforeRun");
    }

    /**
     * Prints the after-run line.
     *
     * @param context the execution context
     */
    private static void runAfter(final Context context) {
        System.out.println(ParamixelHooks.class.getSimpleName() + ".afterRun");
    }
}
