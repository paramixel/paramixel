---
title: Gradle
description: Run Paramixel from Gradle with a JavaExec task.
---

# Gradle

Run Paramixel from Gradle with a `JavaExec` task that invokes `org.paramixel.api.Launcher` on a classpath containing Paramixel core and the classes with `@Paramixel.TaskFactory` methods.

```groovy
dependencies {
    testImplementation 'org.paramixel:core:7.0.0'
}

tasks.register('paramixelTest', JavaExec) {
    group = 'verification'
    description = 'Discovers and executes Paramixel task definitions'
    mainClass = 'org.paramixel.api.Launcher'
    classpath = sourceSets.test.runtimeClasspath
}

tasks.named('check') {
    dependsOn 'paramixelTest'
}
```

Pass configuration as JVM system properties:

```groovy
tasks.named('paramixelTest') {
    systemProperty 'paramixel.match.tag.regex', 'smoke'
    systemProperty 'paramixel.report.file', layout.buildDirectory.file('reports/paramixel.json').get().asFile.path
}
```

Ensure the task classpath contains Paramixel core and the classes with `@Paramixel.TaskFactory` methods.

The launcher accepts only `--help` / `-h`; any other argument is a usage error. Select a subset with the
`paramixel.match.*` system properties, or call `Runner` with a `Selector` from a `main` method. The task fails when the
launcher exits non-zero; see [Runner](../api/runner#launcher-and-exit-codes) for the exit codes.
