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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import nonapi.org.paramixel.compiler.PlanCompiler;
import nonapi.org.paramixel.support.Policies;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.paramixel.api.exception.CompilationException;
import org.paramixel.api.exception.ConfigurationException;
import org.paramixel.api.support.RepeatPolicy;
import org.paramixel.api.support.RetryPolicy;

/**
 * Compiler validation: every illegal plan must fail before any user code runs.
 */
class CompilationValidationTest {

    private static CompilationException compileError(final Task definition, final Map<Pool, Integer> pools) {
        final var runner = Runner.builder()
                .listener(Listener.NOOP)
                .configuration(Configuration.of(Map.of("paramixel.ansi", "false")));
        pools.forEach(runner::pool);
        return Assertions.catchThrowableOfType(
                CompilationException.class, () -> runner.build().run(definition));
    }

    @Test
    @DisplayName("SCHED-05: nesting the same pool on one path is rejected before execution")
    void nestedSamePoolIsRejected() {
        final AtomicInteger factories = new AtomicInteger();
        final Task definition = Parallel.builder("outer")
                .pool(Pool.named("p"))
                .step(Parallel.builder("inner")
                        .pool(Pool.named("p"))
                        .step("instance", context -> factories.incrementAndGet()))
                .build();

        final var error = compileError(definition, Map.of(Pool.named("p"), 4));

        assertThat(error).isNotNull();
        assertThat(error.getMessage()).contains("POOL_NESTED_SAME");
        assertThat(factories).hasValue(0);
    }

    @Test
    @DisplayName("SCHED-06: a cyclic cross-pool acquisition order is rejected")
    void acquisitionCycleIsRejected() {
        final Task definition = Sequential.builder("root")
                .independent()
                .step(Parallel.builder("a-then-b")
                        .pool(Pool.named("a"))
                        .step(Parallel.builder("b").pool(Pool.named("b")).step("work", context -> {})))
                .step(Parallel.builder("b-then-a")
                        .pool(Pool.named("b"))
                        .step(Parallel.builder("a").pool(Pool.named("a")).step("work", context -> {})))
                .build();

        final var error = compileError(definition, Map.of(Pool.named("a"), 1, Pool.named("b"), 1));

        assertThat(error).isNotNull();
        assertThat(error.getMessage()).contains("ACQUISITION_CYCLE");
    }

    @Test
    @DisplayName("SCHED-08: a lock held around an owned pool and the reverse order elsewhere is rejected")
    void lockAroundOwnedPoolCycleIsRejected() {
        final AtomicInteger calls = new AtomicInteger();
        final Task lockThenPool = Parallel.builder("lock-then-pool")
                .pool(Pool.named("p"))
                .isolated("l")
                .step("child", context -> calls.incrementAndGet())
                .build();
        final Task poolThenLock = Parallel.builder("pool-then-lock")
                .pool(Pool.named("p"))
                .step(Sequential.builder("locked").isolated("l").step("work", context -> calls.incrementAndGet()))
                .build();
        final Task definition = Parallel.builder("root")
                .pool(Pool.named("root"))
                .step(lockThenPool)
                .step(poolThenLock)
                .build();

        final var error = compileError(definition, Map.of(Pool.named("root"), 2, Pool.named("p"), 1));

        assertThat(error).isNotNull();
        assertThat(error.getMessage()).contains("ACQUISITION_CYCLE");
        assertThat(calls).hasValue(0);
    }

    @Test
    void childlessParallelTaskDoesNotCreateAnAcquisitionCycle() {
        final var pool = Pool.named("p");
        final var calls = new AtomicInteger();
        final var lockOnly = Parallel.builder("lock-only")
                .pool(pool)
                .isolated("l")
                .before("before", context -> calls.incrementAndGet())
                .build();
        final var poolThenLock = Parallel.builder("pool-then-lock")
                .pool(pool)
                .step(Sequential.builder("locked").isolated("l").before("before", context -> calls.incrementAndGet()))
                .build();
        final var definition = Parallel.builder("root")
                .pool(Pool.named("root"))
                .step(lockOnly)
                .step(poolThenLock)
                .build();

        try (var runner = Runner.builder()
                .listener(Listener.NOOP)
                .pool(Pool.named("root"), 2)
                .pool(pool, 1)
                .build()) {
            assertThat(runner.run(definition).status().outcome()).isEqualTo(Outcome.PASSED);
            assertThat(calls).hasValue(2);
        }
    }

    @Test
    @DisplayName("SCHED-09: a lock held around an owned pool compiles when no path inverts the order")
    void lockAroundOwnedPoolWithoutInversionRuns() {
        final AtomicInteger calls = new AtomicInteger();
        final Task definition = Parallel.builder("lock-then-pool")
                .pool(Pool.named("p"))
                .isolated("l")
                .step("first", context -> calls.incrementAndGet())
                .step("second", context -> calls.incrementAndGet())
                .build();

        final var result = Runner.builder()
                .listener(Listener.NOOP)
                .configuration(Configuration.of(Map.of("paramixel.ansi", "false")))
                .pool(Pool.named("p"), 1)
                .build()
                .run(definition);

        assertThat(result.status().outcome()).isEqualTo(Outcome.PASSED);
        assertThat(calls).hasValue(2);
    }

    @Test
    @DisplayName("SCHED-07: a named pool with no configured capacity uses paramixel.parallelism")
    void namedPoolDefaultsToRunnerParallelism() {
        final AtomicInteger calls = new AtomicInteger();
        final Task definition = Parallel.builder("root")
                .pool(Pool.named("missing"))
                .step("work", context -> calls.incrementAndGet())
                .build();
        final var configuration = Configuration.of(Map.of(Configuration.RUNNER_PARALLELISM, "3"));
        final var plan = new PlanCompiler(configuration, Map.of(), 0L).compile(definition);

        assertThat(plan.poolCapacities()).containsEntry("missing", 3);
        assertThat(Runner.builder()
                        .listener(Listener.NOOP)
                        .configuration(configuration)
                        .build()
                        .run(definition)
                        .status()
                        .isPassed())
                .isTrue();
        assertThat(calls).hasValue(1);
    }

    @Test
    @DisplayName("a parallel task without a pool gets its own anonymous pool")
    void anonymousPoolCapacity() {
        final var configuration = Configuration.of(Map.of(Configuration.RUNNER_PARALLELISM, "3"));
        final var defaulted = new PlanCompiler(configuration, Map.of(), 0L)
                .compile(Parallel.builder("root").step("work", context -> {}).build());
        final var explicit = new PlanCompiler(configuration, Map.of(), 0L)
                .compile(Parallel.builder("root")
                        .parallelism(5)
                        .step("work", context -> {})
                        .build());

        assertThat(defaulted.poolCapacities().values()).containsExactly(3);
        assertThat(explicit.poolCapacities().values()).containsExactly(5);
    }

    @Test
    @DisplayName("retry and repeat cannot be combined")
    void retryAndRepeatAreRejected() {
        final Task definition = Sequential.builder("root")
                .step(Sequential.builder("both")
                        .repeat(RepeatPolicy.times(2))
                        .retry(RetryPolicy.attempts(2))
                        .step("work", context -> {}))
                .build();

        final var error = compileError(definition, Map.of());

        assertThat(error).isNotNull();
        assertThat(error.getMessage()).contains("RETRY_AND_REPEAT");
    }

    @Test
    @DisplayName("unbounded retry and repeat policies are rejected")
    void unboundedPoliciesAreRejected() {
        assertThatThrownBy(() -> RetryPolicy.attempts(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RetryPolicy.attempts(Policies.MAX_ATTEMPTS + 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RetryPolicy.builder()
                        .maxAttempts(2)
                        .retryOn(Outcome.CANCELED)
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("CANCELED");
        assertThatThrownBy(() -> RepeatPolicy.builder()
                        .maxIterations(Policies.MAX_ITERATIONS + 1)
                        .build())
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("all independent errors are aggregated into one exception")
    void diagnosticsAreAggregated() {
        final Task definition = Sequential.builder("root")
                .step(Sequential.builder("both")
                        .repeat(RepeatPolicy.times(2))
                        .retry(RetryPolicy.attempts(2))
                        .step("work", context -> {}))
                .step(Parallel.builder("nested")
                        .pool(Pool.named("a"))
                        .step(Parallel.builder("inner").pool(Pool.named("a")).step("work", context -> {})))
                .build();

        final var error = compileError(definition, Map.of(Pool.named("a"), 1));

        assertThat(error).isNotNull();
        assertThat(error.diagnostics()).hasSizeGreaterThanOrEqualTo(2);
        assertThat(error.getMessage()).contains("RETRY_AND_REPEAT").contains("POOL_NESTED_SAME");
    }

    @Test
    @DisplayName("invalid timeout and unknown configuration are rejected")
    void invalidConfigurationIsRejected() {
        assertThatThrownBy(() -> Sequential.builder("root").timeout(Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);

        final var runner = Runner.builder()
                .listener(Listener.NOOP)
                .configuration(Configuration.of(Map.of(Configuration.WORKERS, "0")))
                .build();
        assertThatThrownBy(() -> runner.run(
                        Sequential.builder("root").step("work", context -> {}).build()))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining(Configuration.WORKERS);
    }
}
