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

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.paramixel.api.Context;
import org.paramixel.api.Parallel;
import org.paramixel.api.Paramixel;
import org.paramixel.api.Runner;
import org.paramixel.api.Sequential;
import org.paramixel.api.Task;
import org.paramixel.api.exception.FailException;
import org.paramixel.api.support.RepeatPolicy;

/**
 * Exercises the authoring vocabulary in one definition: named steps, a parallel group, repetition, a timeout, a
 * condition, an exclusive lock, lifecycle hooks, and assertion steps.
 *
 * <p>Every behaviour is a named static method referenced as a method reference, so the builder reads in execution
 * order: settings and hooks precede the first {@code step}.
 */
public class NamedBuilderExample {

    private static final AtomicInteger stepCounter = new AtomicInteger();
    private static final AtomicInteger parallelCounter = new AtomicInteger();
    private static final AtomicInteger repeatCounter = new AtomicInteger();

    /**
     * Runs the factory and exits the JVM.
     *
     * @param args command-line arguments (ignored)
     */
    public static void main(final String[] args) {
        reset();
        System.exit(Runner.builder().build().run(factory()).exitCode());
    }

    /**
     * Builds the definition.
     *
     * @return the definition for this test
     */
    @Paramixel.TaskFactory
    public static Task factory() {
        reset();

        return Sequential.builder("NamedBuilderExample")
                .step(Sequential.builder("suite")
                        .timeout(Duration.ofSeconds(5))
                        .isolated("test-lock")
                        .before("before-demo", NamedBuilderExample::beforeDemo)
                        .after("after-demo", NamedBuilderExample::afterDemo)
                        .step("step-demo", NamedBuilderExample::stepDemo)
                        .step(Parallel.builder("parallel-demo")
                                .step("branch-1", NamedBuilderExample::branchOne)
                                .step("branch-2", NamedBuilderExample::branchTwo)
                                .step("branch-3", NamedBuilderExample::branchThree))
                        .step(Sequential.builder("repeat-demo")
                                .repeat(RepeatPolicy.times(3))
                                .step("repeated", NamedBuilderExample::repeated))
                        .step("sleep-demo", NamedBuilderExample::sleepDemo)
                        .step(Sequential.builder("conditional-demo")
                                .onlyIf(NamedBuilderExample::always)
                                .step("runs-when-true", NamedBuilderExample::runsWhenTrue))
                        .step("serialized", NamedBuilderExample::serialized)
                        .step("true-is-true", NamedBuilderExample::trueIsTrue))
                .step("validate", NamedBuilderExample::validate)
                .build();
    }

    /**
     * Counts one step.
     *
     * @param context the execution context
     */
    private static void stepDemo(final Context context) {
        stepCounter.incrementAndGet();
    }

    /**
     * Counts one parallel branch.
     *
     * @param context the execution context
     */
    private static void branchOne(final Context context) {
        parallelCounter.incrementAndGet();
    }

    /**
     * Counts one parallel branch.
     *
     * @param context the execution context
     */
    private static void branchTwo(final Context context) {
        parallelCounter.incrementAndGet();
    }

    /**
     * Counts one parallel branch.
     *
     * @param context the execution context
     */
    private static void branchThree(final Context context) {
        parallelCounter.incrementAndGet();
    }

    /**
     * Counts one repetition.
     *
     * @param context the execution context
     */
    private static void repeated(final Context context) {
        repeatCounter.incrementAndGet();
    }

    /**
     * Sleeps briefly on the worker that owns the branch.
     *
     * @param context the execution context
     * @throws InterruptedException if the callback is interrupted
     */
    private static void sleepDemo(final Context context) throws InterruptedException {
        Thread.sleep(10L);
    }

    /**
     * The group condition; always true.
     *
     * @param context the execution context
     * @return {@code true}
     */
    private static boolean always(final Context context) {
        return true;
    }

    /**
     * Runs only when the enclosing group's condition holds.
     *
     * @param context the execution context
     */
    private static void runsWhenTrue(final Context context) {
        // Intentionally empty
    }

    /**
     * Runs while the exclusive lock is held.
     *
     * @param context the execution context
     */
    private static void serialized(final Context context) {
        // Intentionally empty
    }

    /**
     * Runs before the enclosing group's children.
     *
     * @param context the execution context
     */
    private static void beforeDemo(final Context context) {
        // Intentionally empty
    }

    /**
     * Runs after the enclosing group's children.
     *
     * @param context the execution context
     */
    private static void afterDemo(final Context context) {
        // Intentionally empty
    }

    /**
     * An assertion step.
     *
     * @param context the execution context
     */
    private static void trueIsTrue(final Context context) {
        final var actual = 1 == 1;
        if (!actual) {
            throw FailException.fail("expected true");
        }
    }

    /**
     * Verifies every counter.
     *
     * @param context the execution context
     */
    private static void validate(final Context context) {
        assertThat(stepCounter.get()).isGreaterThanOrEqualTo(1);
        assertThat(parallelCounter.get()).isEqualTo(3);
        assertThat(repeatCounter.get()).isEqualTo(3);
    }

    private static void reset() {
        stepCounter.set(0);
        parallelCounter.set(0);
        repeatCounter.set(0);
    }
}
