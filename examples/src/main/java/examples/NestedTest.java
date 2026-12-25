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

import java.util.ArrayList;
import java.util.List;
import org.paramixel.api.Context;
import org.paramixel.api.Key;
import org.paramixel.api.Parallel;
import org.paramixel.api.Paramixel;
import org.paramixel.api.Runner;
import org.paramixel.api.Sequential;
import org.paramixel.api.SequentialBuilder;
import org.paramixel.api.Task;

/**
 * Demonstrates the same lifecycle shape running in two independent branches of one parallel group.
 *
 * <p>Both branches are built from the same hooks and differ only in their names. Each branch is a direct child of the
 * parallel group, so each owns a context scope: the fixture and its call-order list are per branch, and parallel
 * execution cannot corrupt either one. That is what replaces a base class with overridable hooks — the hooks are
 * shared, the state is not.
 *
 * <p>A test with its own lifecycle is a child group whose {@code before} and {@code after} hooks wrap the test step.
 */
public class NestedTest {

    private static final Key<Fixture> FIXTURE = Key.of("fixture", Fixture.class);

    /**
     * Runs the factory and exits the JVM.
     *
     * @param args command-line arguments (ignored)
     */
    public static void main(final String[] args) {
        System.exit(Runner.builder().build().run(factory()).exitCode());
    }

    /**
     * Builds the definition.
     *
     * @return the definition for this test
     */
    @Paramixel.TaskFactory
    public static Task factory() {
        return Parallel.builder("NestedTest")
                .parallelism(2)
                .step(branch("Nested1"))
                .step(branch("Nested2"))
                .build();
    }

    /**
     * Builds one branch: the same hooks, a name of its own, and therefore a scope of its own.
     *
     *
     * @param name the branch name
     * @return the branch definition
     */
    private static SequentialBuilder branch(final String name) {
        return Sequential.builder(name)
                .before("create", NestedTest::create)
                .step(Sequential.builder("testOne")
                        .before("beforeEach", NestedTest::beforeEach)
                        .step("test", NestedTest::testOne)
                        .after("afterEach", NestedTest::afterEach))
                .step(Sequential.builder("testTwo")
                        .before("beforeEach", NestedTest::beforeEach)
                        .step("test", NestedTest::testTwo)
                        .after("afterEach", NestedTest::afterEach))
                .after("tearDown", NestedTest::tearDown);
    }

    /**
     * Creates the branch fixture and records the outer setup.
     *
     * @param context the execution context
     */
    private static void create(final Context context) {
        final var fixture = new Fixture();
        context.put(FIXTURE, fixture);
        fixture.staticSetUp();
        fixture.setUp();
    }

    /**
     * Records per-test setup.
     *
     * @param context the execution context
     */
    private static void beforeEach(final Context context) {
        context.require(FIXTURE).beforeEach();
    }

    /**
     * Runs the first test body.
     *
     * @param context the execution context
     */
    private static void testOne(final Context context) {
        context.require(FIXTURE).testOne();
    }

    /**
     * Runs the second test body.
     *
     * @param context the execution context
     */
    private static void testTwo(final Context context) {
        context.require(FIXTURE).testTwo();
    }

    /**
     * Records per-test cleanup.
     *
     * @param context the execution context
     */
    private static void afterEach(final Context context) {
        context.require(FIXTURE).afterEach();
    }

    /**
     * Records the outer teardown and verifies this branch's call order.
     *
     * @param context the execution context
     */
    private static void tearDown(final Context context) {
        context.find(FIXTURE).ifPresent(fixture -> {
            fixture.tearDown();
            fixture.staticTearDown();
        });
    }

    /**
     * One branch's state: the recorded call order.
     */
    public static final class Fixture {

        private final List<String> callOrder = new ArrayList<>();

        /**
         * Creates the fixture.
         */
        public Fixture() {
            // Intentionally empty
        }

        /**
         * Clears the call order and records the outer setup.
         */
        public void staticSetUp() {
            callOrder.clear();
            callOrder.add("staticSetUp");
        }

        /**
         * Records setup.
         */
        public void setUp() {
            callOrder.add("setUp");
        }

        /**
         * Records per-test setup.
         */
        public void beforeEach() {
            callOrder.add("beforeEach");
        }

        /**
         * First test body.
         */
        public void testOne() {
            callOrder.add("testOne");
        }

        /**
         * Second test body.
         */
        public void testTwo() {
            callOrder.add("testTwo");
        }

        /**
         * Records per-test cleanup.
         */
        public void afterEach() {
            callOrder.add("afterEach");
        }

        /**
         * Records cleanup.
         */
        public void tearDown() {
            callOrder.add("tearDown");
        }

        /**
         * Records the outer cleanup and verifies the order.
         */
        public void staticTearDown() {
            callOrder.add("staticTearDown");
            assertThat(callOrder)
                    .containsExactly(
                            "staticSetUp",
                            "setUp",
                            "beforeEach",
                            "testOne",
                            "afterEach",
                            "beforeEach",
                            "testTwo",
                            "afterEach",
                            "tearDown",
                            "staticTearDown");
        }
    }
}
