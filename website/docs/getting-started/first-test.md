---
title: "Quick Start: Your First Definition"
description: Write and run a minimal Paramixel task definition.
---

# Quick Start: Your First Definition

Create a class with a public static factory method annotated with `@Paramixel.TaskFactory`. The method returns a `Task`,
any builder, or `null`. Returning `null` is an explicit skip with a recorded warning.

```java
package com.example;

import static org.paramixel.api.exception.FailException.fail;

import org.paramixel.api.Context;
import org.paramixel.api.Paramixel;
import org.paramixel.api.Sequential;
import org.paramixel.api.Task;

public final class LoginSmokeTest {

    @Paramixel.TaskFactory
    public static Task factory() {
        return Sequential.builder("login smoke")
                .step("openLoginPage", LoginSmokeTest::openLoginPage)
                .step("submitCredentials", LoginSmokeTest::submitCredentials)
                .step("assertSignedIn", LoginSmokeTest::assertSignedIn)
                .build();
    }

    private static void openLoginPage(final Context context) {}

    private static void submitCredentials(final Context context) {}

    private static void assertSignedIn(final Context context) {
        if (!isSignedIn()) {
            throw fail("user is not signed in");
        }
    }

    private static boolean isSignedIn() {
        return true;
    }
}
```

## Run it

This assumes the Maven plugin is configured as shown in [Installation](../getting-started/installation).

```bash
mvn test
```

The Maven plugin discovers the factory, builds and validates the definition, then executes it. The run fails the build
if the result's exit code is non-zero.

## Run it programmatically

```java
try (Runner runner = Runner.builder().build()) {
    Result result = runner.run(LoginSmokeTest.factory());
    System.out.println(result.status() + " exit=" + result.exitCode());
}
```

`Runner.run(TaskSource)` performs no discovery and runs no `@BeforeRun`/`@AfterRun` hooks: the supplied definition —
a built `Task` or a builder — is the whole run.

## Add a fixture

```java
private static final Key<Browser> BROWSER = Key.of("browser", Browser.class);

@Paramixel.TaskFactory
public static Task factory() {
    return Sequential.builder("browser")
            .before("launch", LoginSmokeTest::launch)
            .step("openLoginPage", LoginSmokeTest::openLoginPage)
            .step("submitCredentials", LoginSmokeTest::submitCredentials)
            .after("close", LoginSmokeTest::close)
            .build();
}

private static void launch(final Context context) {
    context.put(BROWSER, Browser.launch());
}

private static void openLoginPage(final Context context) {
    context.require(BROWSER).openLoginPage();
}

private static void close(final Context context) {
    context.find(BROWSER).ifPresent(Browser::close);
}
```

The fixture is a plain object stored in the context scope under a typed key. `find` in the `after` task means a failed
launch cannot mask the original failure, and the framework never closes anything itself.

## Next

- [Tasks](../core-concepts/tasks) — the definition model.
- [Lifecycle and scope](../core-concepts/elements) — phases and finalization.
- [Quick reference](../guides/quick-reference) — the full authoring surface.
