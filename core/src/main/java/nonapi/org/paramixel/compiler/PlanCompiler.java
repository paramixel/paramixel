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

package nonapi.org.paramixel.compiler;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicInteger;
import nonapi.org.paramixel.ConfigurationSupport;
import nonapi.org.paramixel.support.Policies;
import org.paramixel.api.Configuration;
import org.paramixel.api.Diagnostic;
import org.paramixel.api.Parallel;
import org.paramixel.api.Pool;
import org.paramixel.api.Task;
import org.paramixel.api.exception.CompilationException;
import org.paramixel.api.exception.ConfigurationException;
import org.paramixel.api.support.RepeatPolicy;
import org.paramixel.api.support.RetryPolicy;

/**
 * Compiles an immutable task definition into an immutable plan before task hooks run.
 *
 * <p>Compilation never invokes a factory, hook, or runtime predicate. Discovery can invoke providers before
 * compilation to obtain the definitions.
 *
 * <p>Validation collects independent diagnostics instead of failing at the first problem. Errors prevent execution;
 * warnings are exposed on the plan. The compiler states its own limit honestly: it can prove structural facts such as
 * same-pool nesting and acquisition-order cycles, but it cannot prove the absence of deadlocks inside arbitrary user
 * code.
 *
 * <p>Occurrence identifiers are structural ordinal paths ({@code 0}, {@code 0.1}, {@code 0.1.0}) and are stable for a
 * structurally identical definition. Definition identifiers are structural fingerprints, so a reused definition has
 * one definition identity and several occurrence identities.
 */
public final class PlanCompiler {

    /** Prefix of the resource key that identifies an anonymous pool. */
    public static final String ANONYMOUS_POOL_PREFIX = "#anon:";

    /** FNV-1a 64-bit offset basis used by {@link #definitionId(Task)}. */
    private static final long FNV_OFFSET_BASIS = 0xcbf29ce484222325L;

    /** FNV-1a 64-bit prime used by {@link #definitionId(Task)}. */
    private static final long FNV_PRIME = 0x100000001b3L;

    /**
     * Separator between levels of a display path, for example {@code KafkaTest > apache/kafka:3.7.2 > tests}.
     *
     * <p>{@code >} is used instead of {@code /} because task names often contain slashes (Docker images, URLs, file
     * paths), which made levels hard to tell apart. Display paths are for humans; identity is the occurrence id.
     */
    public static final String PATH_SEPARATOR = " > ";

    private final Configuration configuration;
    private final Map<Pool, Integer> poolOverrides;
    private final Set<Task> discoveryGroups;
    private final Task failFastGroup;
    private final List<List<String>> factoryTags;
    private final long shuffleSeed;
    private final int effectiveParallelism;
    private final List<Diagnostic> diagnostics = new ArrayList<>();
    private final Map<String, Integer> capacities = new LinkedHashMap<>();

    /**
     * Creates a compiler.
     *
     * @param configuration the effective configuration; must not be {@code null}
     * @param poolOverrides explicit capacities that take precedence over configuration; must not be {@code null}
     * @param shuffleSeed the single run shuffle seed
     * @throws NullPointerException if an argument is {@code null}
     * @throws ConfigurationException if {@code paramixel.parallelism} is invalid
     */
    public PlanCompiler(
            final Configuration configuration, final Map<Pool, Integer> poolOverrides, final long shuffleSeed) {
        this(configuration, poolOverrides, Set.of(), null, List.of(), shuffleSeed);
    }

    /**
     * Creates a compiler for a composed discovery tree.
     *
     * @param configuration the effective configuration
     * @param poolOverrides explicit capacities that take precedence over configuration
     * @param discoveryGroups framework groups omitted from descendant display paths
     * @param failFastGroup the group whose children honor discovery fail-fast, or {@code null}
     * @param factoryTags annotation tags by child position in the discovery factory group
     * @param shuffleSeed the single run shuffle seed
     * @throws ConfigurationException if {@code paramixel.parallelism} is invalid
     */
    public PlanCompiler(
            final Configuration configuration,
            final Map<Pool, Integer> poolOverrides,
            final Set<Task> discoveryGroups,
            final Task failFastGroup,
            final List<List<String>> factoryTags,
            final long shuffleSeed) {
        this.configuration = Objects.requireNonNull(configuration, "configuration is null");
        this.poolOverrides = Map.copyOf(Objects.requireNonNull(poolOverrides, "poolOverrides is null"));
        this.discoveryGroups = Set.copyOf(discoveryGroups);
        this.failFastGroup = failFastGroup;
        this.factoryTags = factoryTags.stream().map(List::copyOf).toList();
        this.shuffleSeed = shuffleSeed;
        this.effectiveParallelism = resolveEffectiveParallelism(configuration);
    }

    private static int resolveEffectiveParallelism(final Configuration configuration) {
        final var value = configuration
                .getInteger(Configuration.RUNNER_PARALLELISM)
                .orElse(Runtime.getRuntime().availableProcessors());
        if (value <= 0) {
            throw new ConfigurationException("Invalid configuration for '" + Configuration.RUNNER_PARALLELISM
                    + "': must be positive but was " + value);
        }
        return value;
    }

    /**
     * Compiles the definition.
     *
     * @param root the root definition; must not be {@code null}
     * @return the immutable plan; never {@code null}
     * @throws NullPointerException if {@code root} is {@code null}
     * @throws CompilationException if the definition or plan is invalid
     */
    public CompiledPlan compile(final Task root) {
        Objects.requireNonNull(root, "root is null");
        diagnostics.clear();
        capacities.clear();
        final var counter = new AtomicInteger();
        final var compiledRoot =
                expand(root, "0", null, null, 0, CompiledOccurrence.PhaseSlot.CHILD, counter, List.of());
        final var occurrences = new ArrayList<CompiledOccurrence>();
        collectPreOrder(compiledRoot, occurrences);
        validate(root, compiledRoot);
        final var errors = diagnostics.stream()
                .filter(diagnostic -> diagnostic.severity() == Diagnostic.Severity.ERROR)
                .toList();
        if (!errors.isEmpty()) {
            final var messages = errors.stream().map(Diagnostic::toString).toList();
            throw new CompilationException(
                    "Invalid Paramixel plan (" + errors.size() + " error(s)):\n" + String.join("\n", messages),
                    errors,
                    null);
        }
        final var warnings = diagnostics.stream()
                .filter(diagnostic -> diagnostic.severity() == Diagnostic.Severity.WARNING)
                .toList();
        final var poolNames = new LinkedHashSet<String>();
        final var lockNames = new LinkedHashSet<String>();
        for (CompiledOccurrence occurrence : occurrences) {
            if (occurrence.poolId() != null) {
                poolNames.add(occurrence.poolId());
            }
            occurrence.task().isolated().ifPresent(lockNames::add);
        }
        return new CompiledPlan(compiledRoot, occurrences, poolNames, capacities, lockNames, warnings);
    }

    private CompiledOccurrence expand(
            final Task task,
            final String id,
            final String parentId,
            final String parentDisplayPath,
            final int depth,
            final CompiledOccurrence.PhaseSlot slot,
            final AtomicInteger counter,
            final List<String> annotationTags) {
        final var parallel = task instanceof Parallel;
        final var namedPool = task instanceof Parallel parallelTask
                ? parallelTask.pool().map(Pool::name).orElse(null)
                : null;
        final var poolId = parallel ? namedPool == null ? ANONYMOUS_POOL_PREFIX + id : namedPool : null;
        final var effectiveParallelismForNode = parallel && namedPool == null
                ? task instanceof Parallel parallelTask
                        ? parallelTask.parallelism().orElse(effectiveParallelism)
                        : effectiveParallelism
                : effectiveParallelism;
        final var structural = discoveryGroups.contains(task);
        final var path = structural || parentDisplayPath == null
                ? task.name()
                : parentDisplayPath + PATH_SEPARATOR + task.name();
        final int budget;
        if (parallel) {
            budget = capability(poolId, namedPool, effectiveParallelismForNode, path);
        } else {
            budget = 1;
        }
        final var failFastScope = task == failFastGroup;
        final var childDisplayPath = structural ? null : path;
        final var index = counter.getAndIncrement();
        // Pre-order stays owner, before subtree, children, after subtree so admission priority reads the same way as
        // the lifecycle that actually runs.
        final var beforePhase = task.before()
                .map(before -> expand(
                        before,
                        id + ".before",
                        id,
                        childDisplayPath,
                        depth + 1,
                        CompiledOccurrence.PhaseSlot.BEFORE,
                        counter,
                        List.of()))
                .orElse(null);
        final var ordered = orderedChildren(task);
        final var childOccurrences = new ArrayList<CompiledOccurrence>(ordered.size());
        var ordinal = 0;
        for (var child : ordered) {
            childOccurrences.add(expand(
                    child.task(),
                    id + "." + ordinal,
                    id,
                    childDisplayPath,
                    depth + 1,
                    CompiledOccurrence.PhaseSlot.CHILD,
                    counter,
                    child.annotationTags()));
            ordinal++;
        }
        final var afterPhase = task.after()
                .map(after -> expand(
                        after,
                        id + ".after",
                        id,
                        childDisplayPath,
                        depth + 1,
                        CompiledOccurrence.PhaseSlot.AFTER,
                        counter,
                        List.of()))
                .orElse(null);
        final var executionOrder =
                ordered.stream().map(child -> child.task().name()).toList();
        return new CompiledOccurrence(
                task,
                new CompiledOccurrence.Identity(id, definitionId(task), parentId, path),
                new CompiledOccurrence.Scheduling(budget, index, depth, failFastScope, slot, poolId),
                effectiveTags(task.tags(), annotationTags),
                executionOrder,
                childOccurrences,
                beforePhase,
                afterPhase);
    }

    private int capability(
            final String poolId, final String namedPool, final int anonymousCapacity, final String path) {
        if (namedPool == null) {
            capacities.put(poolId, anonymousCapacity);
            return anonymousCapacity;
        }
        final var existing = capacities.get(poolId);
        if (existing != null) {
            return existing;
        }
        for (Map.Entry<Pool, Integer> override : poolOverrides.entrySet()) {
            if (override.getKey().name().equals(namedPool)) {
                capacities.put(poolId, override.getValue());
                return override.getValue();
            }
        }
        final var key = ConfigurationSupport.poolKey(namedPool);
        final var raw = configuration.getString(key).orElse(null);
        final var capacity = raw == null ? effectiveParallelism : parseCapacityOrReport(raw, namedPool, path);
        capacities.put(poolId, capacity);
        return capacity;
    }

    private int parseCapacityOrReport(final String raw, final String poolName, final String path) {
        try {
            return PoolSizes.parse(raw);
        } catch (IllegalArgumentException e) {
            diagnostics.add(DiagnosticImpl.error(
                    "POOL_INVALID",
                    path,
                    "Invalid capacity '" + raw + "' for pool '" + poolName + "': " + e.getMessage(),
                    "Use a positive integer, @cores, @cores*N or @cores/N"));
            return 1;
        }
    }

    private List<ChildPlacement> orderedChildren(final Task task) {
        final var definitions = task.children();
        final var children = new ArrayList<ChildPlacement>(definitions.size());
        for (var index = 0; index < definitions.size(); index++) {
            final var tags = task == failFastGroup ? factoryTags.get(index) : List.<String>of();
            children.add(new ChildPlacement(definitions.get(index), tags));
        }
        if (!task.shuffle() || children.size() < 2) {
            return children;
        }
        // SplittableRandom, not Random: Random.nextInt for a power-of-two bound selects from the high bits of its
        // first draw, which are constant across small seeds. A two-child shuffle therefore never reordered, and a
        // four-child shuffle pinned its last child, for every seed a user is likely to pick.
        final var random = new SplittableRandom(shuffleSeed);
        for (var i = children.size() - 1; i > 0; i--) {
            final var j = random.nextInt(i + 1);
            Collections.swap(children, i, j);
        }
        return children;
    }

    private static List<String> effectiveTags(final List<String> builderTags, final List<String> annotationTags) {
        if (annotationTags.isEmpty()) {
            return builderTags;
        }
        final var tags = new ArrayList<>(builderTags);
        final var seen = new HashSet<>(builderTags);
        for (String tag : annotationTags) {
            if (seen.add(tag)) {
                tags.add(tag);
            }
        }
        return tags;
    }

    private record ChildPlacement(Task task, List<String> annotationTags) {}

    private void collectPreOrder(final CompiledOccurrence occurrence, final List<CompiledOccurrence> target) {
        target.add(occurrence);
        occurrence.phaseOccurrences().forEach(phase -> collectPreOrder(phase, target));
        occurrence.children().forEach(child -> collectPreOrder(child, target));
    }

    private void validate(final Task root, final CompiledOccurrence compiledRoot) {
        checkTask(root, compiledRoot, List.of(), new LinkedHashSet<>(), new LinkedHashSet<>());
        validateAcquisitionOrder(compiledRoot);
    }

    private void checkTask(
            final Task task,
            final CompiledOccurrence occurrence,
            final List<Task> ancestors,
            final Set<String> ancestorPools,
            final Set<String> ancestorLocks) {
        final var path = occurrence.path();
        if (task.name().isBlank()) {
            diagnostics.add(DiagnosticImpl.error("NAME_BLANK", path, "Task name is blank", "Give the task a name"));
        }
        task.timeout().ifPresent(timeout -> checkTimeout(timeout, path));
        if (task.retry().isPresent() && task.repeat().isPresent()) {
            diagnostics.add(DiagnosticImpl.error(
                    "RETRY_AND_REPEAT",
                    path,
                    "A task may not be both retried and repeated",
                    "Choose one policy: retry re-attempts failures, repeat replays iterations"));
        }
        task.retry().ifPresent(policy -> checkRetry(policy, path));
        task.repeat().ifPresent(policy -> checkRepeat(policy, path));
        final var poolName = occurrence.poolName();
        if (poolName != null && ancestorPools.contains(poolName)) {
            diagnostics.add(DiagnosticImpl.error(
                    "POOL_NESTED_SAME",
                    path,
                    "Pool '" + poolName + "' is already active on this ancestry path",
                    "Nested use of the same pool is rejected regardless of configured capacity"));
        }
        final var lockName = task.isolated().orElse(null);
        if (lockName != null && ancestorLocks.contains(lockName)) {
            diagnostics.add(DiagnosticImpl.error(
                    "LOCK_NESTED_SAME",
                    path,
                    "Exclusive lock '" + lockName + "' is already held on this ancestry path",
                    "A nested acquisition of the same lock can never succeed"));
        }
        if (isEmpty(task)) {
            diagnostics.add(
                    DiagnosticImpl.warning("EMPTY_TASK", path, "Task declares no work and will pass as a no-op", null));
        }
        final var childAncestors = new ArrayList<>(ancestors);
        childAncestors.add(task);
        final var childPools = new LinkedHashSet<>(ancestorPools);
        if (poolName != null) {
            childPools.add(poolName);
        }
        final var childLocks = new LinkedHashSet<>(ancestorLocks);
        if (lockName != null) {
            childLocks.add(lockName);
        }
        for (CompiledOccurrence phase : occurrence.phaseOccurrences()) {
            checkTask(phase.task(), phase, childAncestors, childPools, childLocks);
        }
        for (CompiledOccurrence child : occurrence.children()) {
            checkTask(child.task(), child, childAncestors, childPools, childLocks);
        }
    }

    private static boolean isEmpty(final Task task) {
        return task.hook().isEmpty()
                && task.children().isEmpty()
                && task.before().isEmpty()
                && task.after().isEmpty()
                && task.onlyIf().isEmpty()
                && task.repeat().isEmpty();
    }

    private void checkTimeout(final Duration timeout, final String path) {
        if (timeout.isZero() || timeout.isNegative()) {
            diagnostics.add(DiagnosticImpl.error(
                    "TIMEOUT_INVALID", path, "Timeout must be positive: " + timeout, "Use a positive Duration"));
        }
    }

    private void checkRetry(final RetryPolicy policy, final String path) {
        if (policy.maxAttempts() < 1 || policy.maxAttempts() > Policies.MAX_ATTEMPTS) {
            diagnostics.add(DiagnosticImpl.error(
                    "RETRY_UNBOUNDED",
                    path,
                    "Retry attempt limit is outside 1.." + Policies.MAX_ATTEMPTS + ": " + policy.maxAttempts(),
                    "Use RetryPolicy.attempts(n) with a finite bound"));
        }
        if (policy.retryOn().isEmpty()) {
            diagnostics.add(
                    DiagnosticImpl.error("RETRY_NO_TRIGGER", path, "Retry policy has no trigger outcome", null));
        }
        if (!Policies.RETRYABLE_OUTCOMES.containsAll(policy.retryOn())) {
            diagnostics.add(DiagnosticImpl.error(
                    "RETRY_ILLEGAL_TRIGGER",
                    path,
                    "Retry policy may only retry " + Policies.RETRYABLE_OUTCOMES + " but names " + policy.retryOn(),
                    "Retry only FAILED (optionally SKIPPED)"));
        }
    }

    private void checkRepeat(final RepeatPolicy policy, final String path) {
        if (policy.maxIterations() < 1 || policy.maxIterations() > Policies.MAX_ITERATIONS) {
            diagnostics.add(DiagnosticImpl.error(
                    "REPEAT_UNBOUNDED",
                    path,
                    "Repeat iteration limit is outside 1.." + Policies.MAX_ITERATIONS + ": " + policy.maxIterations(),
                    "Set a finite maxIterations bound"));
        }
    }

    private void validateAcquisitionOrder(final CompiledOccurrence root) {
        final var edges = new HashMap<String, Set<String>>();
        final var examples = new HashMap<String, String>();
        collectAcquisitionEdges(root, List.of(), edges, examples);
        findCycle(edges).ifPresent(cycle -> {
            final var description = String.join(" -> ", cycle);
            final var example = examples.getOrDefault(cycle.get(0), "");
            diagnostics.add(DiagnosticImpl.error(
                    "ACQUISITION_CYCLE",
                    example,
                    "Resource acquisition order contains a cycle: " + description,
                    "Reorder the nested pools and locks so every plan path acquires them in one global order"));
        });
    }

    private void collectAcquisitionEdges(
            final CompiledOccurrence occurrence,
            final List<String> inherited,
            final Map<String, Set<String>> edges,
            final Map<String, String> examples) {
        // Runtime order: the occurrence takes its exclusive lock at admission (after the parent's pool permit, which
        // the inherited list already ends with); only its children take permits of its own pool afterwards.
        final var resources = new ArrayList<>(inherited);
        occurrence.task().isolated().ifPresent(lock -> resources.add("lock:" + lock));
        // Phase slots run outside the owner's child group and never hold a permit from the owner's pool.
        for (CompiledOccurrence phase : occurrence.phaseOccurrences()) {
            collectAcquisitionEdges(phase, resources, edges, examples);
        }
        if (occurrence.poolId() != null && !occurrence.children().isEmpty()) {
            resources.add("pool:" + occurrence.poolId());
        }
        for (var i = 1; i < resources.size(); i++) {
            final var from = resources.get(i - 1);
            final var to = resources.get(i);
            edges.computeIfAbsent(from, key -> new LinkedHashSet<>()).add(to);
            examples.putIfAbsent(from, occurrence.path());
        }
        for (CompiledOccurrence child : occurrence.children()) {
            collectAcquisitionEdges(child, resources, edges, examples);
        }
    }

    private static Optional<List<String>> findCycle(final Map<String, Set<String>> edges) {
        final var colors = new HashMap<String, Integer>();
        final var stack = new ArrayList<String>();
        for (String node : edges.keySet()) {
            final var cycle = visit(node, edges, colors, stack);
            if (cycle.isPresent()) {
                return cycle;
            }
        }
        return Optional.empty();
    }

    private static Optional<List<String>> visit(
            final String node,
            final Map<String, Set<String>> edges,
            final Map<String, Integer> colors,
            final List<String> stack) {
        final var color = colors.getOrDefault(node, 0);
        if (color == 2) {
            return Optional.empty();
        }
        if (color == 1) {
            final var start = stack.indexOf(node);
            final var cycle = new ArrayList<>(stack.subList(start < 0 ? 0 : start, stack.size()));
            cycle.add(node);
            return Optional.of(cycle);
        }
        colors.put(node, 1);
        stack.add(node);
        for (String next : edges.getOrDefault(node, Set.of())) {
            final var cycle = visit(next, edges, colors, stack);
            if (cycle.isPresent()) {
                return cycle;
            }
        }
        stack.remove(stack.size() - 1);
        colors.put(node, 2);
        return Optional.empty();
    }

    /**
     * Computes a stable structural fingerprint for a definition node.
     *
     * <p>The fingerprint depends only on names, kinds, pools, parallelism, and structure, never on object identity,
     * thread identity, or completion order, so it is identical across JVMs for the same definition.
     *
     * @param task the definition; must not be {@code null}
     * @return a hexadecimal identifier prefixed with {@code d}; never {@code null}
     */
    public static String definitionId(final Task task) {
        Objects.requireNonNull(task, "task is null");
        return "d" + Long.toHexString(hashTask(task, FNV_OFFSET_BASIS));
    }

    private static long hashTask(final Task task, final long seed) {
        var hash = hashText(task.name(), seed);
        hash = hashText(task instanceof Parallel ? "parallel" : "sequential", hash);
        if (task instanceof Parallel parallel) {
            hash = hashText(parallel.pool().map(Pool::name).orElse(""), hash);
            hash = hashText(
                    parallel.parallelism().stream()
                            .mapToObj(Integer::toString)
                            .findFirst()
                            .orElse(""),
                    hash);
        }
        hash = hashText(task.hook().isPresent() ? "hook" : "-", hash);
        hash = hashText(task.onlyIf().isPresent() ? "c" : "-", hash);
        hash = hashText(task.repeat().isPresent() ? "r" : "-", hash);
        hash = hashText(task.shuffle() ? "s" : "-", hash);
        hash = hashOptionalTask(task.before().orElse(null), hash);
        hash = hashOptionalTask(task.after().orElse(null), hash);
        for (Task child : task.children()) {
            hash = hashText("[", hash);
            hash = hashTask(child, hash);
            hash = hashText("]", hash);
        }
        return hash;
    }

    private static long hashOptionalTask(final Task task, final long seed) {
        if (task == null) {
            return hashText("-", seed);
        }
        return hashTask(task, hashText("subtree", seed));
    }

    private static long hashText(final String text, final long seed) {
        var hash = seed;
        for (var i = 0; i < text.length(); i++) {
            hash ^= text.charAt(i);
            hash *= FNV_PRIME;
        }
        hash ^= '|';
        hash *= FNV_PRIME;
        return hash;
    }
}
