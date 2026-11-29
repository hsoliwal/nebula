/* SPDX-License-Identifier: EPL-2.0 */
package org.eclipse.nebula.widgets.grid.verification;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Standalone JDK21 smoke/regression proof against Tycho-style XML fixtures. */
public final class GridModeDeltaReportTest {
    private static void require(boolean value, String why) {
        if (!value) throw new AssertionError(why);
    }
    public static void main(String[] args) throws Exception {
        final Path original = Files.createTempDirectory("grid-original");
        final Path viewport = Files.createTempDirectory("grid-viewport");
        try {
            Files.writeString(original.resolve("TEST-org.example.Grid.xml"), """
                    <testsuite tests="4" failures="2" errors="0" skipped="0">
                      <testcase classname="org.example.Grid" name="common"><failure message="common failure"/></testcase>
                      <testcase classname="org.example.Grid" name="originalOnly"><failure message="old mode fails"/></testcase>
                      <testcase classname="org.example.Grid" name="viewportOnly"/>
                      <testcase classname="org.example.Grid" name="passBoth"/>
                    </testsuite>
                    """);
            Files.writeString(viewport.resolve("TEST-org.example.Grid.xml"), """
                    <testsuite tests="5" failures="2" errors="0" skipped="1">
                      <testcase classname="org.example.Grid" name="common"><failure message="common failure"/></testcase>
                      <testcase classname="org.example.Grid" name="originalOnly"/>
                      <testcase classname="org.example.Grid" name="viewportOnly"><failure message="new mode fails"/></testcase>
                      <testcase classname="org.example.Grid" name="passBoth"/>
                      <testcase classname="org.example.Grid" name="missingInOriginal"><skipped/></testcase>
                    </testsuite>
                    """);
            final var report = GridModeDeltaReport.compare(GridModeDeltaReport.read(original),
                    GridModeDeltaReport.read(viewport));
            require(report.sharedFailures().equals(java.util.Set.of("org.example.Grid#common")), "shared failure");
            require(report.originalOnly().equals(java.util.Set.of("org.example.Grid#originalOnly")), "original-only");
            require(report.viewportOnly().equals(java.util.Set.of("org.example.Grid#viewportOnly")), "viewport-only");
            require(report.originalMissing().equals(java.util.Set.of("org.example.Grid#missingInOriginal")), "missing report ID");
            require(report.viewportMissing().isEmpty(), "no missing viewport ID");
            require(GridModeDeltaReport.markdown(report).contains("FULL_GRID_RELEASE_GATE=HOLD"), "no false green");
            // No arbitrary XML external entity may be read, including local files.
            Files.writeString(original.resolve("TEST-malicious.xml"), """
                    <!DOCTYPE testsuite [<!ENTITY file SYSTEM "file:///etc/passwd">]>
                    <testsuite><testcase classname="X" name="x"><failure message="&file;"/></testcase></testsuite>
                    """);
            boolean refused = false;
            try { GridModeDeltaReport.read(original); } catch (Exception expected) { refused = true; }
            require(refused, "external entity refused");
            Files.delete(original.resolve("TEST-malicious.xml"));
            Files.writeString(original.resolve("TEST-rerun.xml"), """
                    <testsuite><testcase classname="org.example.Grid" name="passBoth"><error message="rerun broke"/></testcase></testsuite>
                    """);
            require(GridModeDeltaReport.read(original).get("org.example.Grid#passBoth").type().equals("ERROR"),
                    "a later PASS cannot override an existing ERROR");
            // Tycho sometimes emits a class-initialization failure with name="".
            // It must remain a visible failure rather than disappear from the report.
            Files.writeString(original.resolve("TEST-init.xml"), """
                    <testsuite><testcase classname="org.example.GridInit" name=""><error message="class init failed"/></testcase></testsuite>
                    """);
            require(GridModeDeltaReport.read(original)
                    .get("org.example.GridInit#<suite-initialization>").type().equals("ERROR"),
                    "blank-name initialization error retained");
            System.out.println("GridModeDeltaReportTest PASSED: shared, mode-specific, missing, skipped, XXE and rerun refusal");
        } finally {
            try (var files = Files.list(original)) { files.forEach(p -> { try { Files.delete(p); } catch (Exception ex) { throw new RuntimeException(ex); } }); }
            try (var files = Files.list(viewport)) { files.forEach(p -> { try { Files.delete(p); } catch (Exception ex) { throw new RuntimeException(ex); } }); }
            Files.delete(original);
            Files.delete(viewport);
        }
    }
}
