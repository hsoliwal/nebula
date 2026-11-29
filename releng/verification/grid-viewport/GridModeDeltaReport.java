/* SPDX-License-Identifier: EPL-2.0 */
package org.eclipse.nebula.widgets.grid.verification;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Read-only comparison of real Tycho/Surefire TEST-*.xml from independent
 * original and viewport JVMs. It never changes or overrides test outcomes.
 */
public final class GridModeDeltaReport {
    private GridModeDeltaReport() {}

    enum Status { PASS, SKIPPED, FAILURE, ERROR }

    record Case(String type, String detail) {}

    record Report(Map<String, Case> original, Map<String, Case> viewport,
                  Set<String> originalOnly, Set<String> viewportOnly,
                  Set<String> sharedFailures, Set<String> originalMissing,
                  Set<String> viewportMissing, Set<String> differingKinds) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            throw new IllegalArgumentException(
                    "Usage: GridModeDeltaReport <original-reports> <viewport-reports> <markdown-output>");
        }
        final Map<String, Case> original = read(Path.of(args[0]));
        final Map<String, Case> viewport = read(Path.of(args[1]));
        final Report report = compare(original, viewport);
        final String markdown = markdown(report);
        final Path output = Path.of(args[2]);
        if (output.getParent() != null) Files.createDirectories(output.getParent());
        Files.writeString(output, markdown, StandardCharsets.UTF_8);
        System.out.print(markdown);
    }

    /** Refuse absent reports and do not allow XML to load remote resources. */
    static Map<String, Case> read(Path root) throws Exception {
        if (!Files.isDirectory(root)) throw new IOException("missing report directory: " + root);
        final List<Path> files;
        try (Stream<Path> entries = Files.walk(root)) {
            files = entries.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().startsWith("TEST-"))
                    .filter(p -> p.getFileName().toString().endsWith(".xml"))
                    .sorted().toList();
        }
        if (files.isEmpty()) throw new IOException("missing TEST-*.xml: " + root);
        final Map<String, Case> cases = new TreeMap<>();
        final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        for (Path path : files) {
            final var parser = factory.newDocumentBuilder();
            // Expected refusal tests must not pollute successful CI logs with
            // parser stderr. Still fail closed on malformed XML or external DTDs.
            parser.setErrorHandler(new org.xml.sax.helpers.DefaultHandler() {
                @Override public void fatalError(org.xml.sax.SAXParseException error)
                        throws org.xml.sax.SAXException { throw error; }
            });
            final var doc = parser.parse(path.toFile());
            final NodeList testcases = doc.getElementsByTagName("testcase");
            for (int i = 0; i < testcases.getLength(); i++) {
                final Element tc = (Element) testcases.item(i);
                final String name = tc.getAttribute("name");
                final String clazz = tc.getAttribute("classname");
                if (clazz.isBlank()) {
                    throw new IllegalArgumentException("testcase without classname: " + path);
                }
                // Tycho/Surefire emits name="" for class-initialization failures.
                // Give those a stable nonpassing ID instead of silently dropping them.
                final String id = clazz + "#" + (name.isBlank() ? "<suite-initialization>" : name);
                final Case item = result(tc);
                // Duplicate reports can occur after reruns; never let a PASS
                // silently override a failure from another executed attempt.
                cases.merge(id, item, GridModeDeltaReport::worst);
            }
        }
        if (cases.isEmpty()) throw new IllegalArgumentException("no executed testcases: " + root);
        return Collections.unmodifiableMap(cases);
    }

    private static Case result(Element testcase) {
        String kind = "PASS", detail = "";
        for (Node n = testcase.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element e)) continue;
            final String tag = e.getTagName();
            if (!tag.equals("error") && !tag.equals("failure") && !tag.equals("skipped")) continue;
            final String current = tag.equals("error") ? "ERROR"
                    : tag.equals("failure") ? "FAILURE" : "SKIPPED";
            if (Status.valueOf(current).ordinal() > Status.valueOf(kind).ordinal()) {
                kind = current;
                detail = e.getAttribute("message");
            }
        }
        return new Case(kind, detail);
    }

    private static Case worst(Case first, Case next) {
        return Status.valueOf(next.type()).ordinal() > Status.valueOf(first.type()).ordinal()
                ? next : first;
    }

    static Report compare(Map<String, Case> original, Map<String, Case> viewport) {
        final Set<String> onlyOriginal = new TreeSet<>();
        final Set<String> onlyViewport = new TreeSet<>();
        final Set<String> bothFailed = new TreeSet<>();
        final Set<String> missingOriginal = new TreeSet<>();
        final Set<String> missingViewport = new TreeSet<>();
        final Set<String> kinds = new TreeSet<>();
        final Set<String> union = new TreeSet<>(original.keySet());
        union.addAll(viewport.keySet());
        for (String key : union) {
            final Case left = original.get(key), right = viewport.get(key);
            if (left == null) { missingOriginal.add(key); continue; }
            if (right == null) { missingViewport.add(key); continue; }
            final boolean lf = !left.type().equals("PASS"), rf = !right.type().equals("PASS");
            if (lf && rf) bothFailed.add(key);
            else if (lf) onlyOriginal.add(key);
            else if (rf) onlyViewport.add(key);
            if (!left.type().equals(right.type())) kinds.add(key);
        }
        return new Report(original, viewport, onlyOriginal, onlyViewport, bothFailed,
                missingOriginal, missingViewport, kinds);
    }

    private static long count(Map<String, Case> values, String status) {
        return values.values().stream().filter(c -> c.type().equals(status)).count();
    }

    static String markdown(Report report) {
        final StringBuilder out = new StringBuilder();
        out.append("## Grid original/viewport independent JVM comparison\n\n");
        out.append("**Diagnostic only. Any failed, skipped or missing test still blocks the full native release gate.**\n\n");
        out.append("| Metric | Original JVM | Viewport JVM |\n|---|---:|---:|\n");
        out.append("| Executed test IDs | ").append(report.original().size())
                .append(" | ").append(report.viewport().size()).append(" |\n");
        for (String type : List.of("PASS", "FAILURE", "ERROR", "SKIPPED")) {
            out.append("| ").append(type).append(" | ").append(count(report.original(), type))
                    .append(" | ").append(count(report.viewport(), type)).append(" |\n");
        }
        out.append("\n| Classification | Count |\n|---|---:|\n")
                .append("| Both JVMs nonpassing | ").append(report.sharedFailures().size()).append(" |\n")
                .append("| Original-only nonpassing | ").append(report.originalOnly().size()).append(" |\n")
                .append("| Viewport-only nonpassing | ").append(report.viewportOnly().size()).append(" |\n")
                .append("| Missing in original | ").append(report.originalMissing().size()).append(" |\n")
                .append("| Missing in viewport | ").append(report.viewportMissing().size()).append(" |\n\n");
        append(out, "Viewport-only nonpassing", report.viewportOnly(), report.viewport());
        append(out, "Nonpassing in both JVMs", report.sharedFailures(), report.viewport());
        append(out, "Original-only nonpassing", report.originalOnly(), report.original());
        append(out, "Missing in original", report.originalMissing(), report.viewport());
        append(out, "Missing in viewport", report.viewportMissing(), report.original());
        final boolean blocked = report.original().values().stream().anyMatch(c -> !c.type().equals("PASS"))
                || report.viewport().values().stream().anyMatch(c -> !c.type().equals("PASS"))
                || !report.originalMissing().isEmpty() || !report.viewportMissing().isEmpty();
        out.append("\n**FULL_GRID_RELEASE_GATE=").append(blocked ? "HOLD" : "ELIGIBLE_FOR_OTHER_GATES")
                .append("** (this report cannot override the original Tycho job statuses).\n");
        return out.toString();
    }

    private static void append(StringBuilder out, String title, Set<String> ids,
            Map<String, Case> from) {
        out.append("\n### ").append(title).append(" (count=").append(ids.size()).append(")\n");
        if (ids.isEmpty()) { out.append("None.\n"); return; }
        int shown = 0;
        for (String id : ids) {
            if (shown++ == 100) {
                out.append("- ... ").append(ids.size() - 100)
                        .append(" additional cases omitted from Markdown; XML artifacts retain all details.\n");
                break;
            }
            final Case c = from.get(id);
            final String detail = c.detail().replace('\n', ' ').replace('\r', ' ').replace('|', '/');
            out.append("- `").append(id.replace("`", "'")).append("` — ")
                    .append(c.type());
            if (!detail.isBlank()) out.append(": ").append(detail.length() <= 240
                    ? detail : detail.substring(0, 240));
            out.append('\n');
        }
    }
}
