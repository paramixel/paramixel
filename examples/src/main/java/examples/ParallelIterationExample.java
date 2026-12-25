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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;
import org.paramixel.api.Context;
import org.paramixel.api.Key;
import org.paramixel.api.Parallel;
import org.paramixel.api.Paramixel;
import org.paramixel.api.Runner;
import org.paramixel.api.Sequential;
import org.paramixel.api.Task;

/**
 * Demonstrates parallel fixtures whose subtrees contain several steps, showing that a permit is held for the whole
 * subtree, not just for one step.
 */
public class ParallelIterationExample {

    private static final Key<ParallelIterationExample> FIXTURE = Key.of("fixture", ParallelIterationExample.class);

    private static final int ARGUMENT_COUNT = 5;
    private static final int TEST_COUNT_PER_ARGUMENT = 3;

    /** The parallelism configured on the parallel group below. */
    private static final int CONFIGURED_CAPACITY = 4;

    private static final AtomicInteger testCount = new AtomicInteger();
    private static final AtomicInteger concurrentCount = new AtomicInteger();
    private static final AtomicInteger maxConcurrentCount = new AtomicInteger();

    /**
     * Runs the factory and exits the JVM.
     *
     * @param args command-line arguments (ignored)
     */
    public static void main(final String[] args) {
        resetCounts();
        System.exit(Runner.builder().build().run(factory()).exitCode());
    }

    /**
     * Builds the definition.
     *
     * @return the definition for this test
     */
    @Paramixel.TaskFactory
    public static Task factory() {
        resetCounts();
        final var root = Parallel.builder("ParallelIterationExample").parallelism(CONFIGURED_CAPACITY);
        for (var i = 0; i < ARGUMENT_COUNT; i++) {
            final var value = "string-" + i;
            root.step(Sequential.builder(value)
                    .before("before", ParallelIterationExample::beforeHook)
                    .step(Sequential.builder("tests")
                            .step("test", ParallelIterationExample::testHook)
                            .step("test", ParallelIterationExample::testHook)
                            .step("test", ParallelIterationExample::testHook))
                    .after("after", ParallelIterationExample::afterHook));
        }
        return root.after("validate", ParallelIterationExample::validateHook).build();
    }

    /**
     * No-argument constructor used by the framework.
     */
    public ParallelIterationExample() {
        // Intentionally empty
    }

    /**
     * Builds this branch's fixture and records fixture entry.
     *
     * @param context the execution context
     */
    private static void beforeHook(final Context context) {
        final var fixture = new ParallelIterationExample();
        context.put(FIXTURE, fixture);
        fixture.before();
    }

    /**
     * Runs one test body of this branch.
     *
     * @param context the execution context
     */
    private static void testHook(final Context context) throws InterruptedException {
        context.require(FIXTURE).test();
    }

    /**
     * Records fixture exit, if the fixture was created.
     *
     * @param context the execution context
     */
    private static void afterHook(final Context context) {
        context.find(FIXTURE).ifPresent(ParallelIterationExample::after);
    }

    /**
     * Verifies the aggregate expectations.
     *
     * @param context the execution context
     */
    private static void validateHook(final Context context) {
        validate();
    }

    /**
     * Records fixture entry.
     */
    public void before() {
        final var current = concurrentCount.incrementAndGet();
        maxConcurrentCount.accumulateAndGet(current, Math::max);
    }

    /**
     * Test body.
     */
    public void test() throws InterruptedException {
        testCount.incrementAndGet();
        Thread.sleep(5L);
    }

    /**
     * Records fixture exit.
     */
    public void after() {
        concurrentCount.decrementAndGet();
    }

    /**
     * Verifies the aggregate expectations.
     */
    public static void validate() {
        assertThat(testCount.get()).isEqualTo(ARGUMENT_COUNT * TEST_COUNT_PER_ARGUMENT);
        assertThat(concurrentCount.get()).isZero();
        assertThat(maxConcurrentCount.get()).isBetween(1, CONFIGURED_CAPACITY);
    }

    private static void resetCounts() {
        testCount.set(0);
        concurrentCount.set(0);
        maxConcurrentCount.set(0);
    }
}
