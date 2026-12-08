package com.iamcesarcuellar.ledger.benchmarks;

import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * How each benchmark of the core is measured (ADR 259): the mean time of one call, in three processes one after the
 * other, each with five seconds of warm-up that do not count and five measurements of a second. Each process is a JVM as
 * the services' are: their collector, their object headers, and the heap their containers give them.
 *
 * <p>A benchmark lives in the package of what it calls when that is not public: the product opens nothing for it.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(
        value = 3,
        jvmArgs = {"-Xms192m", "-Xmx268m", "-XX:+UseSerialGC", "-XX:+UseCompactObjectHeaders", "-Duser.timezone=UTC"})
public abstract class CoreBenchmark {}
