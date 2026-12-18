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
import org.paramixel.api.Configuration;
import org.paramixel.api.ExecutionMode;
import org.paramixel.api.PhaseHook;
import org.paramixel.api.Pool;
import org.paramixel.api.Task;
import org.paramixel.api.exception.CompilationException;
import org.paramixel.api.support.RepeatPolicy;
import org.paramixel.api.support.RetryPolicy;

/**
 * Compiles an immutable task definition into an immutable plan before task callbacks run.
 *
 * <p>Compilation never invokes a factory, lifecycle callback, body, or runtime predicate.
 * Discovery can invoke providers before compilation to obtain the definitions.
 *
 * <p>Validation collects independent diagnostics instead of failing at the first problem. Errors prevent execution;
 * warnings are exposed on the plan. The compiler states its own limit honestly: it can prove structural facts such as
 * undefined pools, same-pool nesting, and acquisition-order cycles, but it cannot prove the absence of deadlocks inside
 * arbitrary user code.
 *
 * <p>Occurrence identifiers are structural ordinal paths ({@code 0}, {@code 0.1}, {@code 0.1.0}) and are stable for a
 * structurally identical definition. Definition identifiers are structural fingerprints, so a reused definition has
 * one definition identity and several occurrence identities.
 */
public final class PlanCompiler {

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
    private final List<Diagnostic> diagnostics = new ArrayList<>();
    private final Map<String, Integer> capacities = new LinkedHashMap<>();
    private final Set<String> reportedUndefinedPools = new HashSet<>();

    /**
     * Creates a compiler.
     *
     * @param configuration the effective configuration; must not be {@code null}
     * @param poolOverrides explicit capacities that take precedence over configuration; must not be {@code null}
     * @throws NullPointerException if an argument is {@code null}
     */
    public PlanCompiler(final Configuration configuration, final Map<Pool, Integer> poolOverrides) {
        this(configuration, poolOverrides, Set.of(), null, List.of());
    }

    /**
     * Creates a compiler for a composed discovery tree.
     *
     * @param configuration the effective configuration
     * @param poolOverrides explicit capacities that take precedence over configuration
     * @param discoveryGroups framework groups omitted from descendant display paths
     * @param failFastGroup the group whose children honor discovery fail-fast, or {@code null}
     * @param factoryTags annotation tags by child position in the discovery factory group
     */
    public PlanCompiler(
            final Configuration configuration,
            final Map<Pool, Integer> poolOverrides,
            final Set<Task> discoveryGroups,
            final Task failFastGroup,
            final List<List<String>> factoryTags) {
        this.configuration = Objects.requireNonNull(configuration, "configuration is null");
        this.poolOverrides = Map.copyOf(Objects.requireNonNull(poolOverrides, "poolOverrides is null"));
        this.discoveryGroups = Set.copyOf(discoveryGroups);
        this.failFastGroup = failFastGroup;
        this.factoryTags = factoryTags.stream().map(List::copyOf).toList();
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
        reportedUndefinedPools.clear();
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
                    messages,
                    null);
        }
        final var warnings = diagnostics.stream()
                .filter(diagnostic -> diagnostic.severity() == Diagnostic.Severity.WARNING)
                .toList();
        final var poolNames = new LinkedHashSet<String>();
        final var lockNames = new LinkedHashSet<String>();
        for (CompiledOccurrence occurrence : occurrences) {
            if (occurrence.poolName() != null) {
                poolNames.add(occurrence.poolName());
            }
            occurrence.task().exclusiveLock().ifPresent(lockNames::add);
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
        final var mode = task.mode();
        final var poolName = task.pool().map(Pool::name).orElse(null);
        final var structural = discoveryGroups.contains(task);
        final var path = structural || parentDisplayPath == null
                ? task.name()
                : parentDisplayPath + PATH_SEPARATOR + task.name();
        final var budget = mode == ExecutionMode.PARALLEL ? capacityOf(poolName, path) : 1;
        final var failFastScope = task == failFastGroup;
        final var childDisplayPath = structural ? null : path;
        final var index = counter.getAndIncrement();
        // Pre-order stays owner, before subtree, children, after subtree so admission priority reads the same way as
        // the lifecycle that actually runs.
        final var beforePhase = expandPhase(
                task.before().orElse(null),
                id + ".before",
                id,
                childDisplayPath,
                depth + 1,
                CompiledOccurrence.PhaseSlot.BEFORE,
                counter);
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
        final var afterPhase = expandPhase(
                task.after().orElse(null),
                id + ".after",
                id,
                childDisplayPath,
                depth + 1,
                CompiledOccurrence.PhaseSlot.AFTER,
                counter);
        final var executionOrder =
                ordered.stream().map(child -> child.task().name()).toList();
        return new CompiledOccurrence(
                task,
                new CompiledOccurrence.Identity(id, definitionId(task), parentId, path),
                new CompiledOccurrence.Scheduling(budget, index, depth, failFastScope, slot),
                effectiveTags(task.tags(), annotationTags),
                executionOrder,
                childOccurrences,
                beforePhase,
                afterPhase);
    }

    /**
     * Expands a phase slot into an occurrence.
     *
     * <p>A slot that holds an identified hook is not an occurrence: the hook runs as a callback of its owner and is
     * reported as a phase of that owner. Only a subtree slot produces a node in the compiled tree.
     *
     * @param hook the slot, or {@code null}
     * @param id the occurrence identifier of the phase occurrence
     * @param parentId the owning occurrence identifier
     * @param parentDisplayPath the owning occurrence's child display path, or {@code null}
     * @param depth the phase occurrence depth
     * @param slot the slot being expanded
     * @param counter the pre-order counter
     * @return the phase occurrence, or {@code null} when the slot holds no subtree
     */
    private CompiledOccurrence expandPhase(
            final PhaseHook hook,
            final String id,
            final String parentId,
            final String parentDisplayPath,
            final int depth,
            final CompiledOccurrence.PhaseSlot slot,
            final AtomicInteger counter) {
        if (hook instanceof PhaseHook.Subtree subtree) {
            return expand(subtree.task(), id, parentId, parentDisplayPath, depth, slot, counter, List.of());
        }
        return null;
    }

    private List<ChildPlacement> orderedChildren(final Task task) {
        final var definitions = task.children();
        final var children = new ArrayList<ChildPlacement>(definitions.size());
        for (var index = 0; index < definitions.size(); index++) {
            final var tags = task == failFastGroup ? factoryTags.get(index) : List.<String>of();
            children.add(new ChildPlacement(definitions.get(index), tags));
        }
        final var seed = task.shuffleSeed().orElse(null);
        if (seed == null || children.size() < 2) {
            return children;
        }
        // SplittableRandom, not Random: Random.nextInt for a power-of-two bound selects from the high bits of its
        // first draw, which are constant across small seeds. A two-child shuffle therefore never reordered, and a
        // four-child shuffle pinned its last child, for every seed a user is likely to pick.
        final var random = new SplittableRandom(seed);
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

    private int capacityOf(final String poolName, final String path) {
        if (poolName == null) {
            return 1;
        }
        final var existing = capacities.get(poolName);
        if (existing != null) {
            return existing;
        }
        for (Map.Entry<Pool, Integer> override : poolOverrides.entrySet()) {
            if (override.getKey().name().equals(poolName)) {
                capacities.put(poolName, override.getValue());
                return override.getValue();
            }
        }
        final var raw = configuration.getString(Configuration.poolKey(poolName)).orElse(null);
        if (raw == null) {
            if (reportedUndefinedPools.add(poolName)) {
                diagnostics.add(Diagnostic.error(
                        "POOL_UNDEFINED",
                        path,
                        "Parallel pool '" + poolName + "' has no configured capacity",
                        "Set '" + Configuration.poolKey(poolName) + "' or call Runner.builder().pool(Pool.named(\""
                                + poolName + "\"), capacity)"));
            }
            capacities.put(poolName, 1);
            return 1;
        }
        final var capacity = parseCapacityOrReport(raw, poolName, path);
        capacities.put(poolName, capacity);
        return capacity;
    }

    private int parseCapacityOrReport(final String raw, final String poolName, final String path) {
        try {
            return PoolSizes.parse(raw);
        } catch (IllegalArgumentException e) {
            diagnostics.add(Diagnostic.error(
                    "POOL_INVALID",
                    path,
                    "Invalid capacity '" + raw + "' for pool '" + poolName + "': " + e.getMessage(),
                    "Use a positive integer, @cores, @cores*N or @cores/N"));
            return 1;
        }
    }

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
            diagnostics.add(Diagnostic.error("NAME_BLANK", path, "Task name is blank", "Give the task a name"));
        }
        if (occurrence.mode() == ExecutionMode.PARALLEL && occurrence.poolName() == null) {
            diagnostics.add(Diagnostic.error(
                    "PARALLEL_WITHOUT_POOL",
                    path,
                    "Parallel task has no pool",
                    "Use Parallel.builder(name, Pool.named(\"...\"))"));
        }
        task.timeout().ifPresent(timeout -> checkTimeout(timeout, path));
        if (task.retry().isPresent() && task.repeat().isPresent()) {
            diagnostics.add(Diagnostic.error(
                    "RETRY_AND_REPEAT",
                    path,
                    "A task may not be both retried and repeated",
                    "Choose one policy: retry re-attempts failures, repeat replays iterations"));
        }
        task.retry().ifPresent(policy -> checkRetry(policy, path));
        task.repeat().ifPresent(policy -> checkRepeat(policy, path));
        final var poolName = occurrence.poolName();
        if (poolName != null && ancestorPools.contains(poolName)) {
            diagnostics.add(Diagnostic.error(
                    "POOL_NESTED_SAME",
                    path,
                    "Pool '" + poolName + "' is already active on this ancestry path",
                    "Nested use of the same pool is rejected regardless of configured capacity"));
        }
        final var lockName = task.exclusiveLock().orElse(null);
        if (lockName != null && ancestorLocks.contains(lockName)) {
            diagnostics.add(Diagnostic.error(
                    "LOCK_NESTED_SAME",
                    path,
                    "Exclusive lock '" + lockName + "' is already held on this ancestry path",
                    "A nested acquisition of the same lock can never succeed"));
        }
        if (task.isEmpty()) {
            diagnostics.add(
                    Diagnostic.warning("EMPTY_TASK", path, "Task declares no work and will pass as a no-op", null));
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

    private void checkTimeout(final Duration timeout, final String path) {
        if (timeout.isZero() || timeout.isNegative()) {
            diagnostics.add(Diagnostic.error(
                    "TIMEOUT_INVALID", path, "Timeout must be positive: " + timeout, "Use a positive Duration"));
        }
    }

    private void checkRetry(final RetryPolicy policy, final String path) {
        if (policy.maxAttempts() < 1 || policy.maxAttempts() > RetryPolicy.MAX_ATTEMPTS) {
            diagnostics.add(Diagnostic.error(
                    "RETRY_UNBOUNDED",
                    path,
                    "Retry attempt limit is outside 1.." + RetryPolicy.MAX_ATTEMPTS + ": " + policy.maxAttempts(),
                    "Use RetryPolicy.attempts(n) with a finite bound"));
        }
        if (policy.retryOn().isEmpty()) {
            diagnostics.add(Diagnostic.error("RETRY_NO_TRIGGER", path, "Retry policy has no trigger status", null));
        }
        if (!RetryPolicy.RETRYABLE_KINDS.containsAll(policy.retryOn())) {
            diagnostics.add(Diagnostic.error(
                    "RETRY_ILLEGAL_TRIGGER",
                    path,
                    "Retry policy may only retry " + RetryPolicy.RETRYABLE_KINDS + " but names " + policy.retryOn(),
                    "Retry only FAILED (optionally SKIPPED)"));
        }
    }

    private void checkRepeat(final RepeatPolicy policy, final String path) {
        if (policy.maxIterations() < 1 || policy.maxIterations() > RepeatPolicy.MAX_ITERATIONS) {
            diagnostics.add(Diagnostic.error(
                    "REPEAT_UNBOUNDED",
                    path,
                    "Repeat iteration limit is outside 1.." + RepeatPolicy.MAX_ITERATIONS + ": "
                            + policy.maxIterations(),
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
            diagnostics.add(Diagnostic.error(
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
        occurrence.task().exclusiveLock().ifPresent(lock -> resources.add("lock:" + lock));
        // Phase slots run outside the owner's child group and never hold a permit from the owner's pool.
        for (CompiledOccurrence phase : occurrence.phaseOccurrences()) {
            collectAcquisitionEdges(phase, resources, edges, examples);
        }
        if (occurrence.poolName() != null && !occurrence.children().isEmpty()) {
            resources.add("pool:" + occurrence.poolName());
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
     * <p>The fingerprint depends only on names, modes, pools, and structure, never on object identity, thread identity,
     * or completion order, so it is identical across JVMs for the same definition.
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
        hash = hashText(task.mode().name(), hash);
        hash = hashText(task.pool().map(Pool::name).orElse(""), hash);
        hash = hashText(task.body().isPresent() ? "b" : "-", hash);
        hash = hashPhaseHook(task.before().orElse(null), hash);
        hash = hashPhaseHook(task.after().orElse(null), hash);
        hash = hashText(task.condition().isPresent() ? "c" : "-", hash);
        for (Task child : task.children()) {
            hash = hashText("[", hash);
            hash = hashTask(child, hash);
            hash = hashText("]", hash);
        }
        return hash;
    }

    private static long hashPhaseHook(final PhaseHook hook, final long seed) {
        if (hook == null) {
            return hashText("-", seed);
        }
        if (hook instanceof PhaseHook.Subtree subtree) {
            return hashTask(subtree.task(), hashText("subtree", seed));
        }
        return hashText("hook", seed);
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
