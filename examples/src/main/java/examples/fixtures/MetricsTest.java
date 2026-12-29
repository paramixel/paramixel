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

package examples.fixtures;

import static org.assertj.core.api.Assertions.assertThat;

import org.paramixel.api.Context;
import org.paramixel.api.Key;
import org.paramixel.api.Parallel;
import org.paramixel.api.Paramixel;
import org.paramixel.api.Sequential;
import org.paramixel.api.Task;

/**
 * The fixture-per-environment shape a real suite uses.
 *
 * <p>One parallel task names the pool that bounds the live fixtures, and every enabled environment becomes one branch.
 * The environment is published with {@code bind}, the fixture is built by the branch's {@code before} hook and stored in
 * the branch's scope, and each step reads it back by key — no lambda captures it and no method reference carries it.
 *
 * <p>{@code parallelism(2)} bounds how many fixtures are alive at once. An environment that is not supported is
 * filtered out while the tree is built, and a failing step does not stop the other environments because each fixture
 * is its own branch of the parallel task.
 */
public final class MetricsTest {

    private static final Key<Environment> ENVIRONMENT = Key.of("environment", Environment.class);
    private static final Key<MetricsFixture> FIXTURE = Key.of("fixture", MetricsFixture.class);

    private MetricsTest() {
        // Intentionally empty
    }

    /**
     * Builds the definition.
     *
     * @return the definition
     */
    @Paramixel.TaskFactory
    public static Task factory() {
        final var root = Parallel.builder("MetricsTest").parallelism(2);
        for (final var environment : Environment.supported()) {
            root.step(Sequential.builder(environment.name())
                    .bind(ENVIRONMENT, environment)
                    .before("setUp", MetricsTest::setUpHook)
                    .step(Sequential.builder("tests")
                            .step("testHealthy", MetricsTest::testHealthy)
                            .step("testDefaultTextMetrics", MetricsTest::testDefaultTextMetrics)
                            .step("testNamedMetrics", MetricsTest::testNamedMetrics)
                            .step("verifyLifecycle", MetricsTest::verifyLifecycleHook))
                    .after("tearDown", MetricsTest::tearDownHook));
        }
        return root.build();
    }

    /**
     * Builds this branch's fixture and runs its setup.
     *
     * @param context the execution context
     */
    private static void setUpHook(final Context context) {
        final var fixture = new MetricsFixture(context.require(ENVIRONMENT));
        context.put(FIXTURE, fixture);
        fixture.setUp();
    }

    /**
     * Checks the healthy endpoint.
     *
     * @param context the execution context
     */
    private static void testHealthy(final Context context) {
        context.require(FIXTURE).check("healthy");
    }

    /**
     * Checks the default text metrics.
     *
     * @param context the execution context
     */
    private static void testDefaultTextMetrics(final Context context) {
        context.require(FIXTURE).check("text-metrics");
    }

    /**
     * Checks the named metrics.
     *
     * @param context the execution context
     */
    private static void testNamedMetrics(final Context context) {
        context.require(FIXTURE).check("named");
    }

    /**
     * Verifies the lifecycle the fixture recorded.
     *
     * @param context the execution context
     */
    private static void verifyLifecycleHook(final Context context) {
        verifyLifecycle(context.require(FIXTURE));
    }

    /**
     * Tears the fixture down, if it was created.
     *
     * @param context the execution context
     */
    private static void tearDownHook(final Context context) {
        context.find(FIXTURE).ifPresent(MetricsFixture::tearDown);
    }

    private static void verifyLifecycle(final MetricsFixture fixture) {
        assertThat(fixture.calls()).containsExactly("setUp", "healthy", "text-metrics", "named");
        assertThat(fixture.environment().enabled()).isTrue();
    }
}
