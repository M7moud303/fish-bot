#!/usr/bin/env bash
# Run every test class in app/src/test that needs no Android, with no Gradle and no Android SDK.
#
# Three stages, all of them here so the numbers in a report can be reproduced:
#   1. compile the app's main sources once, so the tests have something to call;
#   2. compile every test file that mentions no Android class, as one module, with the app's own
#      `internal` declarations reachable (-Xfriend-paths is what Gradle's test source set gets);
#   3. construct each test class and call its @Test methods, with @Before/@After and `expected=`.
#
# The JUnit annotations and assertions are small stubs written below, so no JUnit jar is needed: the
# classes under test are pure Kotlin and the assertions they use are four or five methods.
#
# What it does NOT cover, and why the count it prints is not the suite:
#   - every test that needs Robolectric, a Context, a Bitmap, a View, SystemClock or a Uri. Those are
#     the majority of app/src/test and they are listed by the run as skipped-by-name, so what this
#     prints is a lower bound: a green run here says the pure half is green, nothing more.
#   - nothing about the module working directory: stage 3 runs the JVM with its working directory at
#     app/, which is what Gradle gives a unit test, so a test that reads src/main/res/... or
#     src/test/... by relative path reads the same files it reads under Gradle.
#   - anything Gradle's configuration adds: flavours, generated sources, the real R class. The R
#     files passed in R_FILES stand in for that.
#   - a class whose @Test methods are declared at file level (outside any class): Kotlin compiles them
#     into a `<File>Kt` class with no constructor, and Gradle's JUnit never runs them. This script does
#     run them (it passes null as the receiver), which is why its number is not evidence that Gradle
#     runs them: the file-level @Test is a live defect in the test source, not a note about this
#     runner. AdaptiveThresholdTest.kt had three of them until f4beb7af's follow-up moved them inside
#     the class.
#
# Usage:
#   KOTLINC=/path/to/kotlinc ANDROID_JAR=/path/android-all.jar JSON_JAR=/path/json.jar \
#   R_FILES="/path/R_fishbot.kt /path/R_glasskit.kt" tools/pure-tests.sh
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
KOTLINC=${KOTLINC:-kotlinc}
case "$KOTLINC" in /*) ;; *) [ -x "$ROOT/$KOTLINC" ] && KOTLINC="$ROOT/$KOTLINC" ;; esac
JAVA=${JAVA:-java}
JAVAC=${JAVAC:-$(command -v javac 2>/dev/null || true)}
# This box has a JRE on PATH and a JDK somewhere else on disk; without javac the JUnit stub cannot be built,
# and a run that quietly used no compiler would report zero methods rather than an error.
if [ -z "$JAVAC" ]; then
  for c in "${JAVA_HOME:-}/bin/javac" /tmp/jdk*/bin/javac /usr/lib/jvm/*/bin/javac; do
    [ -x "$c" ] && { JAVAC=$c; break; }
  done
fi
if [ -z "$JAVAC" ]; then echo "no javac found; set JAVAC" >&2; exit 2; fi
ANDROID_JAR=${ANDROID_JAR:?set ANDROID_JAR to android.jar (the SDK image has android-34/android.jar)}
# Pinned, with its hash checked below: a jar that is not the one this was written against is a different
# org.json, and the two tests that build a JSONObject at runtime would be measuring something else.
JSON_JAR=${JSON_JAR:-$ROOT/tools/lib/json-20240303.jar}
JSON_SHA=${JSON_SHA:-3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed}
# STUB IDS: generated from the two res trees by tools/gen-r-stubs.py. They name every resource this project
# defines, so a name that does not exist still fails to compile - but they carry no value, so a test that
# depends on what a resource contains cannot be trusted in this mode.
R_FILES=${R_FILES:-$ROOT/tools/generated-r/R_fishbot.kt $ROOT/tools/generated-r/R_glasskit.kt}
# The runtime needs the Kotlin stdlib, which kotlinc carries beside itself. The compile does not: the
# compiler puts it on its own classpath, and a run without it fails on the first enum with
# NoClassDefFoundError, which reads like a test failure and is not one.
KOTLIN_LIB=${KOTLIN_LIB:-$(dirname "$(dirname "$(readlink -f "$KOTLINC")")")/lib/kotlin-stdlib.jar}
# A wrapper around the Gradle distribution's embeddable compiler resolves that path to nothing; the stdlib
# it needs is the one beside the compiler it runs.
if [ ! -f "$KOTLIN_LIB" ] && [ -n "${KOTLIN_DIST:-}" ]; then
  KOTLIN_LIB=$(ls "$KOTLIN_DIST"/lib/kotlin-stdlib-*.jar 2>/dev/null | head -1)
fi
# Every path is made absolute here: the run step happens inside app/ (Gradle's working directory for a unit
# test), and a relative tools/lib/json.jar silently drops off the classpath there - which showed up as
# org.json.JSONObject.<init> throwing android.jar's "Stub!" in eight tests that had compiled fine.
case "$JSON_JAR" in /*) ;; *) JSON_JAR="$ROOT/$JSON_JAR" ;; esac
case "$ANDROID_JAR" in /*) ;; *) ANDROID_JAR="$ROOT/$ANDROID_JAR" ;; esac
if [ -f "$JSON_JAR" ] && command -v sha256sum >/dev/null; then
  got=$(sha256sum "$JSON_JAR" | cut -d' ' -f1)
  if [ "$got" != "$JSON_SHA" ]; then
    echo "json jar is not the pinned one: $JSON_JAR has $got, expected $JSON_SHA" >&2
    exit 2
  fi
fi
WORK=${WORK:-$(mktemp -d)}
echo "work: $WORK"

STUB="$WORK/stub"
mkdir -p "$STUB/org/junit/runner" "$STUB/out"
cd "$STUB/org/junit"
cat > Test.java <<'J'
package org.junit;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD)
public @interface Test { Class<? extends Throwable> expected() default None.class; long timeout() default 0L; class None extends Throwable {} }
J
for a in Before After BeforeClass AfterClass; do
  printf 'package org.junit;\nimport java.lang.annotation.*;\n@Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD) public @interface %s {}\n' "$a" > "$a.java"
done
printf 'package org.junit;\nimport java.lang.annotation.*;\n@Retention(RetentionPolicy.RUNTIME) public @interface Ignore { String value() default ""; }\n' > Ignore.java
printf 'package org.junit.runner;\nimport java.lang.annotation.*;\n@Retention(RetentionPolicy.RUNTIME) @Target(ElementType.TYPE) public @interface RunWith { Class<?> value(); }\n' > runner/RunWith.java
cat > Assert.java <<'J'
package org.junit;
import java.util.Arrays;
public class Assert {
    public static void fail() { throw new AssertionError("failed"); }
    public static void fail(String m) { throw new AssertionError(m); }
    public static void assertTrue(String m, boolean c) { if (!c) throw new AssertionError(m); }
    public static void assertTrue(boolean c) { assertTrue("expected true", c); }
    public static void assertFalse(String m, boolean c) { if (c) throw new AssertionError(m); }
    public static void assertFalse(boolean c) { assertFalse("expected false", c); }
    public static void assertNull(String m, Object o) { if (o != null) throw new AssertionError(m + " expected null, was " + o); }
    public static void assertNull(Object o) { assertNull("", o); }
    public static void assertNotNull(String m, Object o) { if (o == null) throw new AssertionError(m); }
    public static void assertNotNull(Object o) { assertNotNull("expected not null", o); }
    public static void assertSame(String m, Object a, Object b) { if (a != b) throw new AssertionError(m); }
    public static void assertSame(Object a, Object b) { assertSame("not same", a, b); }
    public static void assertNotSame(String m, Object a, Object b) { if (a == b) throw new AssertionError(m); }
    public static void assertNotSame(Object a, Object b) { assertNotSame("same", a, b); }
    public static void assertEquals(String m, Object a, Object b) { if (a == null ? b != null : !a.equals(b)) throw new AssertionError(m + " expected=<" + a + "> actual=<" + b + ">"); }
    public static void assertEquals(Object a, Object b) { assertEquals("", a, b); }
    public static void assertNotEquals(String m, Object a, Object b) { if (a == null ? b == null : a.equals(b)) throw new AssertionError(m + " both=<" + a + ">"); }
    public static void assertNotEquals(Object a, Object b) { assertNotEquals("", a, b); }
    public static void assertEquals(String m, long a, long b) { if (a != b) throw new AssertionError(m + " expected=<" + a + "> actual=<" + b + ">"); }
    public static void assertEquals(long a, long b) { assertEquals("", a, b); }
    public static void assertNotEquals(String m, long a, long b) { if (a == b) throw new AssertionError(m + " both=<" + a + ">"); }
    public static void assertNotEquals(long a, long b) { assertNotEquals("", a, b); }
    public static void assertEquals(String m, double a, double b, double d) { if (Math.abs(a - b) > d) throw new AssertionError(m + " expected=<" + a + "> actual=<" + b + "> delta=" + d); }
    public static void assertEquals(double a, double b, double d) { assertEquals("", a, b, d); }
    public static void assertEquals(String m, double a, double b) { assertEquals(m, a, b, 0.0); }
    public static void assertEquals(double a, double b) { assertEquals("", a, b, 0.0); }
    public static void assertEquals(String m, float a, float b, float d) { if (Math.abs(a - b) > d) throw new AssertionError(m + " expected=<" + a + "> actual=<" + b + "> delta=" + d); }
    public static void assertEquals(float a, float b, float d) { assertEquals("", a, b, d); }
    public static void assertArrayEquals(String m, int[] a, int[] b) { if (!Arrays.equals(a, b)) throw new AssertionError(m + " expected=<" + Arrays.toString(a) + "> actual=<" + Arrays.toString(b) + ">"); }
    public static void assertArrayEquals(int[] a, int[] b) { assertArrayEquals("", a, b); }
    public static void assertArrayEquals(String m, byte[] a, byte[] b) { if (!Arrays.equals(a, b)) throw new AssertionError(m); }
    public static void assertArrayEquals(byte[] a, byte[] b) { assertArrayEquals("", a, b); }
    public static void assertArrayEquals(String m, Object[] a, Object[] b) { if (!Arrays.equals(a, b)) throw new AssertionError(m); }
    public static void assertArrayEquals(Object[] a, Object[] b) { assertArrayEquals("", a, b); }
    public static void assertArrayEquals(String m, float[] a, float[] b, float d) { if (a == null || b == null || a.length != b.length) throw new AssertionError(m); for (int i = 0; i < a.length; i++) if (Math.abs(a[i] - b[i]) > d) throw new AssertionError(m + " at " + i + " expected=<" + a[i] + "> actual=<" + b[i] + ">"); }
    public static void assertArrayEquals(float[] a, float[] b, float d) { assertArrayEquals("", a, b, d); }
    public static void assertArrayEquals(String m, double[] a, double[] b, double d) { if (a == null || b == null || a.length != b.length) throw new AssertionError(m); for (int i = 0; i < a.length; i++) if (Math.abs(a[i] - b[i]) > d) throw new AssertionError(m + " at " + i); }
    public static void assertArrayEquals(double[] a, double[] b, double d) { assertArrayEquals("", a, b, d); }
    public static void assertArrayEquals(String m, long[] a, long[] b) { if (!Arrays.equals(a, b)) throw new AssertionError(m); }
    public static void assertArrayEquals(long[] a, long[] b) { assertArrayEquals("", a, b); }
    public interface ThrowingRunnable { void run() throws Throwable; }
    public static <T extends Throwable> T assertThrows(Class<T> expected, ThrowingRunnable r) { return assertThrows("", expected, r); }
    public static <T extends Throwable> T assertThrows(String m, Class<T> expected, ThrowingRunnable r) {
        try { r.run(); }
        catch (Throwable t) { if (expected.isInstance(t)) return expected.cast(t); throw new AssertionError(m + " expected " + expected.getName() + " but got " + t); }
        throw new AssertionError(m + " expected " + expected.getName() + " and nothing was thrown");
    }
}
J
cat > Assume.java <<'J'
package org.junit;
public class Assume {
    public static class Skipped extends RuntimeException { public Skipped(String m) { super(m); } }
    public static void assumeTrue(String m, boolean c) { if (!c) throw new Skipped(m); }
    public static void assumeTrue(boolean c) { assumeTrue("assumption failed", c); }
    public static void assumeFalse(String m, boolean c) { if (c) throw new Skipped(m); }
    public static void assumeFalse(boolean c) { assumeFalse("assumption failed", c); }
}
J
mkdir -p "$WORK/run"
cat > "$WORK/run/Run.java" <<'J'
import java.lang.reflect.*;
import java.util.*;

public class Run {
    static int classes = 0, methods = 0, passed = 0, failed = 0, skipped = 0;

    public static void main(String[] args) throws Exception {
        List<String> names = new ArrayList<>(Arrays.asList(args));
        Collections.sort(names);
        for (String name : names) {
            Class<?> c = Class.forName(name);
            classes++;
            List<Method> tests = new ArrayList<>(), befores = new ArrayList<>(), afters = new ArrayList<>();
            List<Method> beforeClass = new ArrayList<>(), afterClass = new ArrayList<>();
            boolean ignoredClass = c.isAnnotationPresent(org.junit.Ignore.class);
            for (Method m : c.getDeclaredMethods()) {
                if (m.isAnnotationPresent(org.junit.Test.class)) tests.add(m);
                if (m.isAnnotationPresent(org.junit.Before.class)) befores.add(m);
                if (m.isAnnotationPresent(org.junit.After.class)) afters.add(m);
                if (m.isAnnotationPresent(org.junit.BeforeClass.class)) beforeClass.add(m);
                if (m.isAnnotationPresent(org.junit.AfterClass.class)) afterClass.add(m);
            }
            if (tests.isEmpty()) { System.out.println("CLASS " + name + " methods=0 (no @Test)"); continue; }
            tests.sort(Comparator.comparing(Method::getName));
            int clsFail = 0;
            for (Method m : beforeClass) { m.setAccessible(true); m.invoke(null); }
            for (Method m : tests) {
                methods++;
                if (ignoredClass || m.isAnnotationPresent(org.junit.Ignore.class)) { skipped++; continue; }
                Object inst;
                try { inst = c.getDeclaredConstructor().newInstance(); }
                // A test file whose @Test functions sit at the top level compiles to a class with no
                // constructor of its own; its methods are static, so there is nothing to instantiate and
                // null is the receiver they expect. Without this the whole class reads as "no instance".
                catch (NoSuchMethodException nsme) { inst = null; }
                catch (Throwable t) { failed++; clsFail++; System.out.println("FAIL " + name + "." + m.getName() + " - no instance: " + root(t)); continue; }
                try {
                    for (Method b : befores) { b.setAccessible(true); b.invoke(inst); }
                    org.junit.Test ann = m.getAnnotation(org.junit.Test.class);
                    Class<? extends Throwable> expected = ann.expected();
                    boolean expectNone = expected == org.junit.Test.None.class;
                    m.setAccessible(true);
                    try {
                        m.invoke(inst);
                        if (!expectNone) { failed++; clsFail++; System.out.println("FAIL " + name + "." + m.getName() + " - expected " + expected.getName() + ", nothing thrown"); }
                        else passed++;
                    } catch (InvocationTargetException ite) {
                        Throwable t = ite.getCause();
                        if (t instanceof org.junit.Assume.Skipped) { skipped++; methods--; }
                        else if (!expectNone && expected.isInstance(t)) passed++;
                        else { failed++; clsFail++; System.out.println("FAIL " + name + "." + m.getName() + " - " + t.getClass().getSimpleName() + ": " + t.getMessage() + " @ " + where(t)); }
                    }
                } finally {
                    for (Method a : afters) { a.setAccessible(true); try { a.invoke(inst); } catch (Throwable ignored) {} }
                }
            }
            for (Method m : afterClass) { m.setAccessible(true); m.invoke(null); }
            System.out.println("CLASS " + name + " methods=" + tests.size() + (clsFail == 0 ? " PASS" : " FAIL(" + clsFail + ")"));
        }
        System.out.println();
        System.out.println("TOTAL classes=" + classes + " methods=" + methods + " passed=" + passed + " failed=" + failed + " skipped=" + skipped);
        // Zero methods is not a green run: it is a run that found nothing to run, which is what a broken
        // compile step, a renamed source set or an empty file list looks like from the outside. Exit
        // non-zero so "0 failed" cannot be read as "all passed" by whoever reads this next.
        if (methods == 0) { System.out.println("NOTHING RAN - methods=0, so this is not a pass"); System.exit(1); }
        if (failed != 0) System.exit(1);
    }

    static String root(Throwable t) { while (t.getCause() != null) t = t.getCause(); return t.getClass().getSimpleName() + ": " + t.getMessage(); }

    // The message alone says what broke, not where it broke: "Stub!" from android.jar reads the same whether
    // the test reached android.util.Base64 or android.text.TextUtils, and that difference decides whether the
    // test can run in this mode at all. Three frames of the root cause is enough to name the class.
    static String where(Throwable t) {
        while (t.getCause() != null) t = t.getCause();
        StackTraceElement[] st = t.getStackTrace();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < st.length && i < 3; i++) { if (i > 0) sb.append(" <- "); sb.append(st[i].getClassName()).append('.').append(st[i].getMethodName()).append(':').append(st[i].getLineNumber()); }
        return sb.toString();
    }
}
J
"$JAVAC" -encoding UTF-8 -d "$STUB/out" "$STUB"/org/junit/*.java "$STUB"/org/junit/runner/*.java "$WORK/run/Run.java"

echo "== 1/3 main sources"
MAIN="$WORK/main"
mkdir -p "$MAIN"
# The main compile is the slow part of this run, so it is cached on a hash of exactly its inputs. A stamp
# that does not match recompiles; nothing here can make a stale tree look green.
STAMP=$({ git -C "$ROOT" rev-parse HEAD 2>/dev/null; cat $R_FILES; find "$ROOT/app/src/main/java" "$ROOT/ui-kit/src/main/java" -name '*.kt' | sort | xargs cat; } | sha256sum | cut -d' ' -f1)
if [ -f "$MAIN/.stamp" ] && [ "$(cat "$MAIN/.stamp")" = "$STAMP" ]; then
  echo "cached: $MAIN matches $STAMP"
  SKIP_MAIN=1
else
  SKIP_MAIN=0
fi
if [ "$SKIP_MAIN" = 1 ]; then :; else
"$KOTLINC" -J-Xmx3g -J-XX:TieredStopAtLevel=1 -J-XX:+UseParallelGC -nowarn -classpath "$ANDROID_JAR:$KOTLIN_LIB" -d "$MAIN" \
  $(find "$ROOT/app/src/main/java" "$ROOT/ui-kit/src/main/java" -name '*.kt') $R_FILES > "$WORK/main.log" 2>&1 \
  || { echo "main sources did not compile:"; grep 'error:' "$WORK/main.log" | head -20 || tail -20 "$WORK/main.log"; exit 1; }
  printf '%s' "$STAMP" > "$MAIN/.stamp"
fi

echo "== 2/3 test sources that mention no Android class"
PURE="$WORK/pure.txt"
grep -L 'android\.\|androidx\.\|Robolectric' "$ROOT"/app/src/test/java/com/fishbot/*.kt > "$PURE"
echo "files: $(wc -l < "$PURE")"
TESTS="$WORK/tests"
# Emptied, not reused: a class file left from an earlier compile is a test that no longer exists in the
# source, and it would be run and counted (AdaptiveThresholdTestKt survived one round after its three
# methods moved into the class, and the run said 697 instead of 694).
rm -rf "$TESTS"
mkdir -p "$TESTS"
"$KOTLINC" -J-Xmx3g -J-XX:TieredStopAtLevel=1 -J-XX:+UseParallelGC -nowarn -Xfriend-paths="$MAIN" \
  -classpath "$ANDROID_JAR:$JSON_JAR:$MAIN:$STUB/out:$KOTLIN_LIB" -d "$TESTS" $(cat "$PURE") > "$WORK/tests.log" 2>&1 \
  || { echo "pure test sources did not compile:"; grep 'error:' "$WORK/tests.log" | head -20; exit 1; }

echo "== 3/3 running"
(cd "$TESTS/com/fishbot" && ls *.class | grep -v '\$' | sed 's/\.class$//' | sed 's/^/com.fishbot./') > "$WORK/classes.txt"
# The working directory is app/, as Gradle gives a unit test: NavDirectionTest and SuiteHygieneTest read
# src/main/res/anim and src/test by relative path, and the class list and every jar above are absolute.
(cd "$ROOT/app" && "$JAVA" -cp "$STUB/out:$MAIN:$TESTS:$JSON_JAR:$ANDROID_JAR:$KOTLIN_LIB" Run $(cat "$WORK/classes.txt"))
