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

package examples.loop;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.paramixel.api.Context;
import org.paramixel.api.Paramixel;
import org.paramixel.api.Runner;
import org.paramixel.api.Sequential;
import org.paramixel.api.Task;
import org.paramixel.api.support.Backoff;
import org.paramixel.api.support.RepeatPolicy;

/**
 * Demonstrates a fixed delay between iterations.
 *
 * <p>Delays are scheduled on a timer, not by blocking a worker thread, and they are cancelable: a run cancellation
 * stops a pending delay instead of waiting it out.
 */
public class LoopWithLinearDelayTest {

    private static final AtomicInteger iterationCount = new AtomicInteger();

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
        return Sequential.builder("loop-fixed-delay-example")
                .step(Sequential.builder("poll")
                        .repeat(RepeatPolicy.builder()
                                .maxIterations(3)
                                .backoff(Backoff.fixed(Duration.ofMillis(50)))
                                .build())
                        .step("check", LoopWithLinearDelayTest::check))
                .step("validate", LoopWithLinearDelayTest::validate)
                .build();
    }

    /**
     * Counts one iteration.
     *
     * @param context the execution context
     */
    private static void check(final Context context) {
        iterationCount.incrementAndGet();
    }

    /**
     * Confirms every iteration ran.
     *
     * @param context the execution context
     */
    private static void validate(final Context context) {
        assertThat(iterationCount.get()).isEqualTo(3);
    }

    private static void resetCounts() {
        iterationCount.set(0);
    }
}
