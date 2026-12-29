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

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Source-level compile proofs for the public DSL.
 *
 * <p>The canonical examples must compile under Java 17 with no class tokens, no unchecked casts, and no generic type
 * witnesses, and the deliberate misuse patterns must fail to compile. A compile-only proof is used rather than
 * reflection because the guarantees are about inference and overload resolution, not runtime behavior.
 */
class CompileProofTest {

    @TempDir
    Path tempDir;

    private String lastOutput = "";

    private boolean compiles(final String className, final String source) throws IOException {
        final var sourceFile = tempDir.resolve(className + ".java");
        Files.writeString(sourceFile, source, StandardCharsets.UTF_8);
        final var output = tempDir.resolve("out").resolve(className);
        Files.createDirectories(output);
        final var apiLocation =
                Task.class.getProtectionDomain().getCodeSource().getLocation().getPath();
        final var classpath = apiLocation + File.pathSeparator + System.getProperty("java.class.path");
        final var process = new ProcessBuilder(
                        javaTool("javac"),
                        "-classpath",
                        classpath,
                        "-d",
                        output.toString(),
                        "-proc:none",
                        "-Xlint:unchecked",
                        "-Werror",
                        sourceFile.toString())
                .redirectErrorStream(true)
                .start();
        final String compilerOutput;
        try (var stream = process.getInputStream()) {
            compilerOutput = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        try {
            final var finished = process.waitFor(120, TimeUnit.SECONDS);
            final var success = finished && process.exitValue() == 0;
            if (!success) {
                lastOutput = compilerOutput;
            }
            return success;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void assertCompiles(final String className, final String body) throws IOException {
        assertThat(compiles(className, body))
                .as("expected %s to compile:%n%s", className, lastOutput)
                .isTrue();
    }

    private void assertDoesNotCompile(final String className, final String body) throws IOException {
        assertThat(compiles(className, body))
                .as("expected %s to fail compilation", className)
                .isFalse();
    }

    private static String javaTool(final String name) {
        final var windows =
                System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        return Path.of(System.getProperty("java.home"), "bin", windows ? name + ".exe" : name)
                .toString();
    }

    @Test
    void namedModuleCompilesAgainstThePublicApi() throws Exception {
        final var moduleInfo = tempDir.resolve("module-info.java");
        Files.writeString(moduleInfo, "module sample { requires org.paramixel.api; }");
        final var source = tempDir.resolve("ModuleProbe.java");
        Files.writeString(source, """
                package probe;

                import org.paramixel.api.Context;
                import org.paramixel.api.Key;
                import org.paramixel.api.Paramixel;
                import org.paramixel.api.Sequential;
                import org.paramixel.api.Task;

                public final class ModuleProbe {
                    private static final Key<String> VALUE = Key.of("value", String.class);

                    @Paramixel.TaskFactory
                    public static Task factory() {
                        return Sequential.builder("probe")
                                .bind(VALUE, "value")
                                .before("before", ModuleProbe::before)
                                .step("work", ModuleProbe::work)
                                .after("after", ModuleProbe::after)
                                .build();
                    }

                    private static void before(Context context) {}

                    private static void work(Context context) {
                        context.require(VALUE);
                    }

                    private static void after(Context context) {}
                }
                """);
        final var api = Path.of(
                Task.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        final var output = tempDir.resolve("module");
        assertCommandSucceeds(
                javaTool("javac"),
                "--module-path",
                api.toString(),
                "-d",
                output.toString(),
                moduleInfo.toString(),
                source.toString());
    }

    private void assertCommandSucceeds(final String... command) throws IOException, InterruptedException {
        final var log = Files.createTempFile(tempDir, "process-", ".log");
        final var process = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
        try {
            assertThat(process.waitFor(30, TimeUnit.SECONDS))
                    .as("process completed: %s", (Object) command)
                    .isTrue();
            assertThat(process.exitValue())
                    .as("%s%n%s", String.join(" ", command), Files.readString(log))
                    .isZero();
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    @Test
    @DisplayName("API-01: the canonical per-environment fixture compiles with typed keys and method-reference hooks")
    void basicTestExampleCompiles() throws IOException {
        assertCompiles("BasicStyleTest", """
                import java.util.List;
                import org.paramixel.api.Binder;
                import org.paramixel.api.Bindings;
                import org.paramixel.api.Context;
                import org.paramixel.api.Key;
                import org.paramixel.api.Parallel;
                import org.paramixel.api.Paramixel;
                import org.paramixel.api.Pool;
                import org.paramixel.api.Sequential;
                import org.paramixel.api.Task;

                public final class BasicStyleTest {

                    record Environment(String name) implements Binder {
                        static final Key<Environment> ENVIRONMENT = Key.of("environment", Environment.class);

                        @Override
                        public void bindTo(Bindings bindings) {
                            bindings.bind(ENVIRONMENT, this);
                        }
                    }

                    @Paramixel.TaskFactory
                    public static Task factory() {
                        final var root = Parallel.builder("BasicStyleTest").pool(Pool.named("environments"));
                        for (final var environment : List.of(new Environment("plain"), new Environment("tls"))) {
                            root.step(Sequential.builder(environment.name())
                                    .bind(environment)
                                    .before("setUp", BasicStyleTest::setUp)
                                    .step(Sequential.builder("tests")
                                            .step("testHealthy", BasicStyleTest::testHealthy)
                                            .step("testTextMetrics", BasicStyleTest::testTextMetrics)
                                            .step("testOpenMetrics", BasicStyleTest::testOpenMetrics))
                                    .after("tearDown", BasicStyleTest::tearDown));
                        }
                        return root.build();
                    }

                    private static void setUp(final Context context) {
                        context.require(Environment.ENVIRONMENT).name();
                    }

                    private static void testHealthy(final Context context) {}

                    private static void testTextMetrics(final Context context) {}

                    private static void testOpenMetrics(final Context context) {}

                    private static void tearDown(final Context context) {}
                }
                """);
    }

    @Test
    @DisplayName("API-02: the canonical compatibility matrix compiles")
    void kafkaExampleCompiles() throws IOException {
        assertCompiles("KafkaStyleTest", """
                import java.util.List;
                import org.paramixel.api.Context;
                import org.paramixel.api.Key;
                import org.paramixel.api.Parallel;
                import org.paramixel.api.Paramixel;
                import org.paramixel.api.Pool;
                import org.paramixel.api.Sequential;
                import org.paramixel.api.Task;

                public final class KafkaStyleTest {

                    record Environment(String name) {}

                    private static final Key<Environment> ENVIRONMENT = Key.of("environment", Environment.class);
                    private static final Key<String> MESSAGE = Key.of("message", String.class);

                    @Paramixel.TaskFactory
                    public static Task factory() {
                        final var root = Parallel.builder("Kafka compatibility").pool(Pool.named("environments"));
                        for (final var environment : List.of(new Environment("kafka-1"), new Environment("kafka-2"))) {
                            root.step(Sequential.builder(environment.name())
                                    .bind(ENVIRONMENT, environment)
                                    .before("setUp", KafkaStyleTest::setUp)
                                    .step(Sequential.builder("tests")
                                            .step("produce", KafkaStyleTest::produce)
                                            .step("consume", KafkaStyleTest::consume))
                                    .after("tearDown", KafkaStyleTest::tearDown));
                        }
                        return root.build();
                    }

                    private static void setUp(final Context context) throws Exception {}

                    private static void produce(final Context context) throws Throwable {
                        context.put(MESSAGE, "payload");
                    }

                    private static void consume(final Context context) {
                        context.require(MESSAGE);
                    }

                    private static void tearDown(final Context context) throws Exception {}
                }
                """);
    }

    @Test
    @DisplayName("API-03/06/07: nested subtrees and heterogeneous matrices compile")
    void nestedAndHeterogeneousExamplesCompile() throws IOException {
        assertCompiles("NestedStyleTest", """
                import java.util.List;
                import org.paramixel.api.Context;
                import org.paramixel.api.Key;
                import org.paramixel.api.Parallel;
                import org.paramixel.api.Pool;
                import org.paramixel.api.Sequential;
                import org.paramixel.api.Task;

                public final class NestedStyleTest {

                    interface Fixture {}

                    static final class One implements Fixture {}

                    static final class Two implements Fixture {}

                    private static final Key<Fixture> FIXTURE = Key.of("fixture", Fixture.class);
                    private static final Key<String> INDEX = Key.of("index", String.class);

                    public static Task definition() {
                        final var root = Sequential.builder("Integration suite")
                                .step("validateConfiguration", NestedStyleTest::validateConfiguration);
                        for (final Fixture fixture : List.of(new One(), new Two())) {
                            root.step(Sequential.builder(fixture.getClass().getSimpleName())
                                    .bind(FIXTURE, fixture)
                                    .before("verifySetup", NestedStyleTest::verifySetup)
                                    .step("verify", NestedStyleTest::verify)
                                    .after("verifyTeardown", NestedStyleTest::verifyTeardown));
                        }
                        root.step(Sequential.builder("Group").step("ping", NestedStyleTest::ping));
                        final var matrix = Parallel.builder("Matrix").pool(Pool.named("environments"));
                        for (final var name : List.of("a", "b")) {
                            matrix.step(Sequential.builder(name)
                                    .bind(INDEX, name)
                                    .step(Sequential.builder("Consume")
                                            .step("consume", NestedStyleTest::consume)
                                            .step(Parallel.builder("Record checks")
                                                    .parallelism(2)
                                                    .step("verifyPayload", NestedStyleTest::verifyPayload)
                                                    .step("verifyHeaders", NestedStyleTest::verifyHeaders))));
                        }
                        return root.step(matrix).build();
                    }

                    private static void validateConfiguration(final Context context) {}

                    private static void verifySetup(final Context context) {}

                    private static void verify(final Context context) {}

                    private static void verifyTeardown(final Context context) {}

                    private static void ping(final Context context) {}

                    private static void consume(final Context context) {
                        context.require(INDEX);
                    }

                    private static void verifyPayload(final Context context) {}

                    private static void verifyHeaders(final Context context) {}
                }
                """);
    }

    @Test
    @DisplayName("API-04: independent() does not exist on a parallel builder")
    void independentOnParallelDoesNotCompile() throws IOException {
        assertDoesNotCompile("ParallelIndependent", """
                import org.paramixel.api.Parallel;
                import org.paramixel.api.Pool;

                public final class ParallelIndependent {
                    public static void definition() {
                        Parallel.builder("x").pool(Pool.named("p")).independent();
                    }
                }
                """);
    }

    @Test
    @DisplayName("API-05: a raw string pool identifier does not compile")
    void rawStringPoolDoesNotCompile() throws IOException {
        assertDoesNotCompile("RawStringPool", """
                import org.paramixel.api.Parallel;

                public final class RawStringPool {
                    public static void definition() {
                        Parallel.builder("x").pool("pool");
                    }
                }
                """);
    }

    @Test
    @DisplayName("API-08: removed authoring forms do not compile")
    void removedAuthoringFormsDoNotCompile() throws IOException {
        assertDoesNotCompile("TypedInstance", """
                import static org.paramixel.api.Sequential.instance;

                public final class TypedInstance {

                    static final class Fixture { void run() {} }

                    public static void definition() {
                        instance("x", Fixture::new).step("run", Fixture::run);
                    }
                }
                """);

        assertDoesNotCompile("TypedStep", """
                import org.paramixel.api.Sequential;

                public final class TypedStep {
                    public static void definition() {
                        Sequential.builder("x").step("run", () -> {});
                    }
                }
                """);

        assertDoesNotCompile("RemovedDependent", """
                import org.paramixel.api.Sequential;

                public final class RemovedDependent {
                    public static void definition() {
                        Sequential.builder("x").dependent();
                    }
                }
                """);
    }

    @Test
    @DisplayName("API-05: a pool is not an executor")
    void poolIsNotAnExecutor() throws IOException {
        assertDoesNotCompile("PoolExecutor", """
                import java.util.concurrent.ExecutorService;
                import org.paramixel.api.Pool;

                public final class PoolExecutor {
                    public static void definition() {
                        ExecutorService executor = Pool.named("p");
                    }
                }
                """);
    }
}
