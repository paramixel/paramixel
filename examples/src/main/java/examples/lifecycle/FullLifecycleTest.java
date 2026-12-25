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

package examples.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.paramixel.api.Context;
import org.paramixel.api.Key;
import org.paramixel.api.Paramixel;
import org.paramixel.api.Runner;
import org.paramixel.api.Sequential;
import org.paramixel.api.Task;

/**
 * Demonstrates static setup, fixture setup, per-test before/after, fixture teardown, and static teardown.
 *
 * <p>Each level is an occurrence with its own hooks: {@code before} and {@code after} belong to the task that declares
 * them, run in declaration order and reverse declaration order respectively, and a test with its own hooks is a child
 * group whose hooks wrap the test step. The fixture lives in the scope of the group that created it, so every
 * descendant resolves it by key.
 */
public class FullLifecycleTest {

    private static final Key<FullLifecycleTest> FIXTURE = Key.of("fixture", FullLifecycleTest.class);

    private static final List<String> callOrder = new ArrayList<>();

    /**
     * Runs the factory and exits the JVM.
     *
     * @param args command-line arguments (ignored)
     */
    public static void main(final String[] args) {
        System.exit(Runner.builder().build().run(factory()).exitCode());
    }

    /**
     * Builds the lifecycle definition.
     *
     * @return the definition for this test
     */
    @Paramixel.TaskFactory
    public static Task factory() {
        return Sequential.builder("FullLifecycleTest")
                .before("staticSetUp", FullLifecycleTest::staticSetUpHook)
                .step(Sequential.builder("instance")
                        .before("setUp", FullLifecycleTest::setUpHook)
                        .step(Sequential.builder("tests")
                                .step(Sequential.builder("testOne")
                                        .before("beforeEach", FullLifecycleTest::beforeEachHook)
                                        .step("test", FullLifecycleTest::testOneHook)
                                        .after("afterEach", FullLifecycleTest::afterEachHook))
                                .step(Sequential.builder("testTwo")
                                        .before("beforeEach", FullLifecycleTest::beforeEachHook)
                                        .step("test", FullLifecycleTest::testTwoHook)
                                        .after("afterEach", FullLifecycleTest::afterEachHook)))
                        .after("tearDown", FullLifecycleTest::tearDownHook))
                .after("staticTearDown", FullLifecycleTest::staticTearDownHook)
                .build();
    }

    /**
     * Clears the recorded call order.
     *
     * @param context the execution context
     */
    private static void staticSetUpHook(final Context context) {
        staticSetUp();
    }

    /**
     * Creates the fixture and records fixture setup.
     *
     * @param context the execution context
     */
    private static void setUpHook(final Context context) {
        final var fixture = new FullLifecycleTest();
        context.put(FIXTURE, fixture);
        fixture.setUp();
    }

    /**
     * Records per-test setup.
     *
     * @param context the execution context
     */
    private static void beforeEachHook(final Context context) {
        context.require(FIXTURE).beforeEach();
    }

    /**
     * First test body.
     *
     * @param context the execution context
     */
    private static void testOneHook(final Context context) {
        context.require(FIXTURE).testOne();
    }

    /**
     * Second test body.
     *
     * @param context the execution context
     */
    private static void testTwoHook(final Context context) {
        context.require(FIXTURE).testTwo();
    }

    /**
     * Records per-test cleanup.
     *
     * @param context the execution context
     */
    private static void afterEachHook(final Context context) {
        context.require(FIXTURE).afterEach();
    }

    /**
     * Records fixture teardown, if the fixture was created.
     *
     * @param context the execution context
     */
    private static void tearDownHook(final Context context) {
        context.find(FIXTURE).ifPresent(FullLifecycleTest::tearDown);
    }

    /**
     * Records static teardown and verifies the recorded order.
     *
     * @param context the execution context
     */
    private static void staticTearDownHook(final Context context) {
        staticTearDown();
    }

    /**
     * Clears the recorded call order.
     */
    public static void staticSetUp() {
        callOrder.clear();
        callOrder.add("staticSetUp");
    }

    /**
     * Records fixture setup.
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
     * Records fixture cleanup.
     */
    public void tearDown() {
        callOrder.add("tearDown");
    }

    /**
     * Verifies the recorded order.
     */
    public static void staticTearDown() {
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
