---
name: java-demo-lab
description: Scaffold runnable, verifiable Java demo classes in a learning repo. Use when asked to add a JDK or JVM feature demo under a module like jdk21. Not for production features.
---

# Java Demo Lab

Add self-contained demo classes to the learning modules of this repo. Every demo must compile and be executed before you report it as done.

## Placement

- One package per topic under `jdk21/src/main/java/com/qq/ijay997/jdk21/<topic>/`, e.g. `clone`, `iobound`, `profiler`.
- JVM and threading demos go under `com/qq/ijay997/jvm/`.
- Version-specific demos go under `jdk9`, `jdk1011`, `jdk1415`, `jdk1617`.
- Never add a demo to the root package `com/qq/ijay997` unless it is a throwaway scratch class.
- `jdk21/src/main/resources/module-info.java` is not compiled (it sits outside `src/main/java`), so every demo runs on the classpath. Add an `exports` line only to keep the doc consistent, not for runtime effect.

## Class shape

- One public final class per demo with a `main(String[] args)`. No Spring context, no JUnit.
- Optional `args[0]` selects the scenario, `args[1]` is duration in seconds. Validate unknown values and print the valid list instead of throwing.
- Print a banner at start (scenario, duration, CPU cores, max heap) and one result line per phase, so the output proves the demo actually ran.
- Comments and printed text in Chinese, matching the repo.
- Javadoc states how to run it and what the reader should observe.
- Helpers are `private static`; nested POJOs are `static final`.
- Do not add dependencies. The module already carries JUnit, Lombok, MapStruct, spring-context and TTL; nothing else is available offline.

## Verification loop

1. `cd jdk21 && mvn -q compile` — fix every error before continuing.
2. Run every scenario with a short duration: `java -cp target/classes com.qq.ijay997.jdk21.<topic>.<Demo> <scenario> 6`.
3. Confirm each scenario prints its result line, exits by itself, and leaves no process behind (`jps`).
4. For profiling demos, verify with JFR instead of trusting printed output:
   `java -XX:StartFlightRecording=duration=10s,filename=/tmp/x.jfr,settings=profile -cp target/classes ...`
   then `<java.home>/bin/jfr summary /tmp/x.jfr` and check the sample hits the intended frames.
5. Report measured numbers, never expected ones.

## Known pitfalls

- **Never verify from an IDEA Debug run.** Debug injects `-agentlib:jdwp=...suspend=y`; the JVM pauses before `main`, so `jstack`, `jcmd`, Async Profiler and JFR all time out on attach. Use Run or the command line.
- **No unbounded waits.** A `while (!flag) Thread.yield()` waiting on a worker spins forever when a breakpoint freezes the worker. Use `CountDownLatch.await(n, TimeUnit)` and `join(n)` with real timeouts, mark workers daemon, and only send `notify()` or `unpark()` after confirming the target reached the waiting state.
- **Never measure elapsed time across a breakpoint.** `System.nanoTime()` keeps advancing while the debugger freezes all threads, so a timeout check trips the instant execution resumes.
- **Comparison phases must not share one deadline.** Give each phase its own window, or the first phase consumes the budget and the control group runs zero iterations and reports a bogus ratio.
- **Non-ASCII absolute paths break Xerces XSD resolution.** `org.apache.xerces.util.URI` rejects characters such as Chinese, `xsd:include` fails silently, and the failure surfaces later as `src-resolve Cannot resolve the name ...`. Keep schema-bearing deployment paths ASCII.
- Allocation demos need a small heap (`-Xmx96m`); with the default 4G heap GC never triggers and the cost looks free.

## Do not

- Do not create README, CHANGELOG or design docs for a demo.
- Do not touch other modules or the parent pom to make a demo compile.
- Do not add a new demo when an existing class in the target package already covers the topic; extend it instead.
