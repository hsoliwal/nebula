#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
"""Synthetic tamper and cross-owner checks; these do not qualify native SWT."""

import ast
import importlib.util
import itertools
import json
import re
import tempfile
import unittest
from pathlib import Path
from xml.etree import ElementTree as ET
from zipfile import ZipFile

HERE = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("reuse", HERE / "verify_reusable_receiver.py")
reuse = importlib.util.module_from_spec(spec)
spec.loader.exec_module(reuse)

# Independent source-bound expectations: a verifier edit cannot silently update
# both sides of this fixture. The unchanged prepare owner is checked below.
EXPECTED_PIN = "5b210df8be08755c5fbd56ee9149127b38bcafb8"
EXPECTED_GC = "c1eb9ec833f5ecfe52c3f0535b88f337d448d0bb9272171c5885d8b1bae6ca46"
EXPECTED_VERSION = "3.138.0-SNAPSHOT"
EXPECTED_UPDATES = (
    "https://download.eclipse.org/eclipse/updates/4.42-I-builds/I20261112-2300/",
    "https://download.eclipse.org/eclipse/updates/latest",
)
OLD_PIN = "b2bb8e8245fc438c323cfcb4f40df68f9971fe1d"
OLD_GC = "51ccf2acd0c803258f1c9cee09f42f6806bd05eddae8cd176e9178414768c8c9"
EXPECTED_CACHE = "nebula-swt3.138-gtk3-5b210df8-20261130-v1"
PLATFORMS = (
    "cocoa.macosx.aarch64", "cocoa.macosx.x86_64", "gtk.linux.aarch64",
    "gtk.linux.ppc64le", "gtk.linux.riscv64", "win32.win32.aarch64",
    "win32.win32.x86_64",
)
# Every workflow that runs one of these preparation scripts must check out the SWT
# commit they pin: #770 moved the pin while cdatetime-native-spinner.yml kept the
# old commit. Workflows are discovered by scanning, so a new one cannot be missed;
# the scan must still find the four that used the scripts when this check was added.
RECEIVER_SCRIPTS = ("prepare_eclipse_platform_parent.py", "prepare_swt_receiver.py")
KNOWN_RECEIVER_WORKFLOWS = {"maven.yaml", "codeql.yml", "terminal-vnc-contracts.yml",
                            "cdatetime-native-spinner.yml"}


def string_constants(path: Path) -> dict:
    """Module-level string constants of a script, read without executing it."""
    tree = ast.parse(path.read_text())
    return {target.id: node.value.value
            for node in tree.body if isinstance(node, ast.Assign)
            and isinstance(node.value, ast.Constant) and isinstance(node.value.value, str)
            for target in node.targets if isinstance(target, ast.Name)}


def receiver_workflows() -> dict:
    """Workflows that run a receiver preparation script outside a comment."""
    found = {}
    for path in sorted((HERE.parents[1] / ".github/workflows").glob("*.y*ml")):
        workflow = path.read_text()
        commands = "\n".join(line for line in workflow.splitlines()
                             if not line.lstrip().startswith("#"))
        if any(script in commands for script in RECEIVER_SCRIPTS):
            found[path.name] = workflow
    return found


def build_fixture(root: Path, *, pin=EXPECTED_PIN, gc_source=EXPECTED_GC,
                  version=EXPECTED_VERSION, updates=EXPECTED_UPDATES) -> Path:
    target = root / "target"
    binding = target / "binding"
    repo = target / "repository"
    plugins = repo / "plugins"
    plugins.mkdir(parents=True)
    composite = binding / "composite"
    composite.mkdir(parents=True)
    suffix = "-" + version + ".jar"
    names = ["org.eclipse.swt" + suffix,
             "org.eclipse.swt.gtk.linux.x86_64" + suffix]
    names += ["org.eclipse.swt." + p + suffix for p in PLATFORMS]
    native = {prefix + "123.so": b"\x7fELF" + bytes([i])
              for i, prefix in enumerate(reuse.REQUIRED_NATIVES)}
    gc_class = b"qualified GC.class fixture"
    bundles = {}
    for i, name in enumerate(names):
        path = plugins / name
        with ZipFile(path, "w") as archive:
            archive.writestr("dummy/%d.class" % i, bytes([i]))
            if "gtk.linux.x86_64" in name:
                archive.writestr("org/eclipse/swt/graphics/GC.class", gc_class)
                for native_name, payload in native.items():
                    archive.writestr(native_name, payload)
        bundles[name] = reuse.digest(path.read_bytes())
    receipt = {"sourceCommit": pin, "sourceWorktreeHead": pin,
               "gcSourceSha256": gc_source,
               "gcClassSha256": reuse.digest(gc_class),
               "bundleSha256": bundles,
               "nativeSha256": {k: reuse.digest(v) for k, v in native.items()},
               "qualifiedBackend": reuse.RECEIVER_BACKEND,
               "runtimeQualification": "PENDING"}
    (binding / "expected.json").write_text(json.dumps(receipt))
    (binding / "receiver.env").write_text(
        "M3_SWT_GC_SHA256=" + reuse.digest(gc_class) + "\n"
        "M3_SWT_PLATFORM=" + composite.resolve().as_uri() + "\n")
    for family, local in (("Content", "content"), ("Artifacts", "artifacts")):
        (repo / (local + ".xml")).write_text("<repository/>")
        tree = ET.Element("repository")
        children = ET.SubElement(tree, "children", {"size": str(1 + len(updates))})
        for location in (repo.resolve().as_uri(), *updates):
            ET.SubElement(children, "child", {"location": location})
        (composite / ("composite" + family + ".xml")).write_text(
            ET.tostring(tree, encoding="unicode"))
    return target


class ReusableReceiverTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.target = build_fixture(Path(self.tmp.name))

    def test_valid_qualified_fixture_passes(self):
        result = reuse.verify(self.target)
        self.assertEqual(result["bundleCount"], 9)
        self.assertEqual(result["nativeCount"], 4)
        self.assertEqual(result["sourceCommit"], EXPECTED_PIN)

    def test_wrong_source_pin_fails(self):
        path = self.target / "binding/expected.json"
        data = json.loads(path.read_text())
        data["sourceCommit"] = "0" * 40
        path.write_text(json.dumps(data))
        with self.assertRaises(ValueError):
            reuse.verify(self.target)

    def test_modified_published_bundle_fails(self):
        path = self.target / ("repository/plugins/org.eclipse.swt" + reuse.SWT_BUNDLE_SUFFIX)
        path.write_bytes(path.read_bytes() + b"bad")
        with self.assertRaises(ValueError):
            reuse.verify(self.target)

    def test_fake_native_receipt_fails(self):
        path = self.target / "binding/expected.json"
        data = json.loads(path.read_text())
        data["nativeSha256"]["libswt-gtk-123.so"] = "0" * 64
        path.write_text(json.dumps(data))
        with self.assertRaises(ValueError):
            reuse.verify(self.target)

    def test_unapproved_composite_child_fails(self):
        path = self.target / "binding/composite/compositeContent.xml"
        path.write_text(path.read_text().replace(
            reuse.PLATFORM_UPDATE, "https://example.invalid/untrusted"))
        with self.assertRaises(ValueError):
            reuse.verify(self.target)

    def test_missing_pinned_ibuild_child_fails(self):
        path = self.target / "binding/composite/compositeContent.xml"
        tree = ET.fromstring(path.read_text())
        children = tree.find("children")
        pinned = [child for child in children.findall("child")
                  if child.get("location") == reuse.PLATFORM_IBUILD]
        self.assertEqual(len(pinned), 1)
        children.remove(pinned[0])
        path.write_text(ET.tostring(tree, encoding="unicode"))
        with self.assertRaises(ValueError):
            reuse.verify(self.target)

    def test_superseded_swt_receipt_fails(self):
        path = self.target / "binding/expected.json"
        data = json.loads(path.read_text())
        superseded = "25e637e40c5243f5210586007a74206d8dce7953"
        data["sourceCommit"] = data["sourceWorktreeHead"] = superseded
        path.write_text(json.dumps(data))
        with self.assertRaises(ValueError):
            reuse.verify(self.target)

    def test_bad_env_fails(self):
        path = self.target / "binding/receiver.env"
        path.write_text("M3_SWT_PLATFORM=file:///tmp/fake\n")
        with self.assertRaises(ValueError):
            reuse.verify(self.target)

    def test_only_complete_current_contract_tuple_is_accepted(self):
        # All 16 combinations of current/old source, GC, bundle version and
        # composite endpoints. Exactly one tuple belongs to this source owner.
        accepted = []
        for current in itertools.product((False, True), repeat=4):
            with self.subTest(current=current), tempfile.TemporaryDirectory() as root:
                target = build_fixture(
                    Path(root), pin=EXPECTED_PIN if current[0] else OLD_PIN,
                    gc_source=EXPECTED_GC if current[1] else OLD_GC,
                    version=EXPECTED_VERSION if current[2] else "3.136.0-SNAPSHOT",
                    updates=EXPECTED_UPDATES if current[3] else EXPECTED_UPDATES[1:])
                if all(current):
                    self.assertEqual(reuse.verify(target)["sourceCommit"], EXPECTED_PIN)
                    accepted.append(current)
                else:
                    with self.assertRaises(ValueError):
                        reuse.verify(target)
        self.assertEqual(accepted, [(True, True, True, True)])

    def test_wrong_worktree_head_fails_even_when_source_commit_matches(self):
        path = self.target / "binding/expected.json"
        data = json.loads(path.read_text())
        data["sourceWorktreeHead"] = OLD_PIN
        path.write_text(json.dumps(data))
        with self.assertRaises(ValueError):
            reuse.verify(self.target)

    def test_duplicate_composite_child_fails(self):
        for filename in ("compositeContent.xml", "compositeArtifacts.xml"):
            with self.subTest(filename=filename):
                path = self.target / "binding/composite" / filename
                original = path.read_bytes()
                tree = ET.fromstring(original)
                children = tree.find("children")
                ET.SubElement(children, "child", {"location": EXPECTED_UPDATES[0]})
                children.set("size", "4")
                path.write_text(ET.tostring(tree, encoding="unicode"))
                with self.assertRaises(ValueError):
                    reuse.verify(self.target)
                path.write_bytes(original)

    def test_preparer_and_reuse_share_the_source_bound_contract(self):
        # Read the real preparation owner without executing Git/JDK/native I/O.
        tree = ast.parse((HERE / "prepare_swt_receiver.py").read_text())
        constants = {target.id: node.value.value
                     for node in tree.body if isinstance(node, ast.Assign)
                     and isinstance(node.value, ast.Constant)
                     for target in node.targets if isinstance(target, ast.Name)}
        self.assertEqual(constants["PIN"], EXPECTED_PIN)
        self.assertEqual(constants["GC_SHA256"], EXPECTED_GC)
        self.assertEqual(reuse.PIN, constants["PIN"])
        self.assertEqual(reuse.GC_SOURCE_SHA256, constants["GC_SHA256"])
        literals = [node.value for node in ast.walk(tree)
                    if isinstance(node, ast.Constant) and isinstance(node.value, str)]
        versions = {match for value in literals for match in
                    re.findall(r"(3\.[0-9]+\.0-SNAPSHOT)\.jar", value)}
        self.assertEqual(versions, {EXPECTED_VERSION})
        self.assertEqual({value for value in literals if value.startswith("https://")},
                         set(EXPECTED_UPDATES))

    def test_verifier_constants_match_independent_expectations(self):
        # The verifier's named constants must agree with the independent
        # expectations above, so neither side can drift without failing here.
        self.assertEqual(reuse.PIN, EXPECTED_PIN)
        self.assertEqual(reuse.GC_SOURCE_SHA256, EXPECTED_GC)
        self.assertEqual(reuse.SWT_BUNDLE_SUFFIX, "-" + EXPECTED_VERSION + ".jar")
        self.assertEqual((reuse.PLATFORM_IBUILD, reuse.PLATFORM_UPDATE), EXPECTED_UPDATES)
        self.assertEqual(reuse.TERMINAL_UPDATE, reuse.PLATFORM_IBUILD)

    def test_workflow_source_cache_and_fragments_match_the_preparer(self):
        workflow = (HERE.parents[1] / ".github/workflows/terminal-vnc-contracts.yml").read_text()
        source_step = workflow.split("      - name: Checkout exact SWT receiver source\n", 1)[1]
        source_step = source_step.split("      - name:", 1)[0]
        self.assertIn("          ref: " + EXPECTED_PIN + "\n", source_step)
        self.assertEqual(workflow.count("          key: " + EXPECTED_CACHE + "\n"), 2)
        self.assertNotIn(OLD_PIN, workflow)
        self.assertNotIn("gh run download", workflow)
        self.assertNotIn("44986161156", workflow)
        fragment_line = next(line for line in workflow.splitlines() if "swt_fragments='" in line)
        selected = set(fragment_line.split("'", 2)[1].split(","))
        self.assertEqual(selected, {":org.eclipse.swt." + platform for platform in
                                    (*PLATFORMS, "gtk.linux.x86_64")})
        self.assertIn('-pl "$swt_fragments" -am package', workflow)
        self.assertIn("python3 releng/swt-receiver/prepare_eclipse_platform_parent.py", workflow)

    SWT_CHECKOUT = re.compile(r"(?m)^( +)repository: hsoliwal/eclipse\.platform\.swt\n\1ref: (\S+)$")
    PARENT_CHECKOUT = re.compile(
        r"(?m)^( +)repository: eclipse-platform/eclipse\.platform\.releng\.aggregator\n\1ref: (\S+)$")

    def assert_workflow_binds_the_pinned_receiver(self, workflow, parent_commit):
        # Comments are not commands: every check reads the workflow without them.
        commands = "\n".join(line for line in workflow.splitlines() if not line.lstrip().startswith("#"))
        # Every SWT receiver checkout states its ref on the next line, and that ref is
        # the pin; a checkout written any other way is counted but not matched.
        refs = [match.group(2) for match in self.SWT_CHECKOUT.finditer(commands)]
        self.assertTrue(refs)
        self.assertEqual(len(refs), commands.count("repository: hsoliwal/eclipse.platform.swt"))
        self.assertEqual(set(refs), {EXPECTED_PIN})
        # The checked-out HEAD, where a workflow tests it, is the same pin.
        heads = re.findall(r'git -C \.m3-swt rev-parse HEAD\)" = "([^"]*)"', commands)
        self.assertLessEqual(set(heads), {EXPECTED_PIN})
        if "prepare_eclipse_platform_parent.py" in commands:
            parents = [match.group(2) for match in self.PARENT_CHECKOUT.finditer(commands)]
            self.assertTrue(parents)
            self.assertEqual(
                len(parents), commands.count("repository: eclipse-platform/eclipse.platform.releng.aggregator"))
            self.assertEqual(set(parents), {parent_commit})
        if "prepare_swt_receiver.py" in commands:
            # The preparer binds all nine jars, so every platform fragment is built.
            fragment_lines = [line for line in commands.splitlines() if "swt_fragments='" in line]
            self.assertTrue(fragment_lines)
            for line in fragment_lines:
                self.assertEqual(set(line.split("'", 2)[1].split(",")),
                                 {":org.eclipse.swt." + platform for platform in
                                  (*PLATFORMS, "gtk.linux.x86_64")})
            self.assertIn('-pl "$swt_fragments" -am package', commands)
        # A cached receiver is keyed by the pin it was built from.
        keys = re.findall(r"(?m)^\s*key: (nebula-swt\S*)$", commands)
        self.assertLessEqual(set(keys), {EXPECTED_CACHE})
        self.assertNotIn(OLD_PIN, workflow)

    def test_every_receiver_workflow_checks_out_the_preparer_pin(self):
        parent = string_constants(HERE / "prepare_eclipse_platform_parent.py")
        self.assertEqual(parent["SWT_COMMIT"], EXPECTED_PIN)
        self.assertEqual(string_constants(HERE / "prepare_swt_receiver.py")["PIN"], EXPECTED_PIN)
        workflows = receiver_workflows()
        self.assertLessEqual(KNOWN_RECEIVER_WORKFLOWS, set(workflows))
        for name, workflow in workflows.items():
            with self.subTest(workflow=name):
                self.assert_workflow_binds_the_pinned_receiver(workflow, parent["AGGREGATOR_COMMIT"])

    def test_receiver_workflow_check_rejects_stale_pins(self):
        parent_commit = string_constants(HERE / "prepare_eclipse_platform_parent.py")["AGGREGATOR_COMMIT"]
        workflow = (HERE.parents[1] / ".github/workflows/cdatetime-native-spinner.yml").read_text()
        superseded = "25e637e40c5243f5210586007a74206d8dce7953"
        checkout = ("        repository: hsoliwal/eclipse.platform.swt\n"
                    "        ref: " + EXPECTED_PIN + "\n")
        head = 'rev-parse HEAD)" = "' + EXPECTED_PIN + '"'
        fragment = ",:org.eclipse.swt.win32.win32.aarch64"
        self.assertEqual((workflow.count(checkout), workflow.count(head), workflow.count(fragment)), (1, 1, 1))
        self.assertEqual(workflow.count("        ref: " + parent_commit + "\n"), 1)
        variants = {
            "stale checkout ref": workflow.replace(checkout, checkout.replace(EXPECTED_PIN, superseded)),
            "stale ref before its repository": workflow.replace(
                checkout, "        ref: " + superseded + "\n"
                "        repository: hsoliwal/eclipse.platform.swt\n"),
            "stale HEAD check": workflow.replace(head, head.replace(EXPECTED_PIN, superseded)),
            "stale Eclipse parent ref": workflow.replace(
                "        ref: " + parent_commit + "\n", "        ref: " + superseded + "\n"),
            "missing platform fragment": workflow.replace(fragment, ""),
        }
        self.assert_workflow_binds_the_pinned_receiver(workflow, parent_commit)
        for name, variant in variants.items():
            with self.subTest(variant=name):
                self.assertNotEqual(variant, workflow)
                with self.assertRaises(AssertionError):
                    self.assert_workflow_binds_the_pinned_receiver(variant, parent_commit)

    HOST_STEP ="      - name: Run original SWT AllTests on the source-built GTK3 host\n"
    GUARD = 'python3 releng/swt-receiver/verify_test_classpath.py "$cp_file" "$M3_SWT_NATIVE_DIR"'

    def assert_host_test_step(self, workflow):
        # Run 45433289163: the -am closure put the gtk.linux.aarch64 jar ahead of
        # x86_64 on the surefire classpath, and -Dtycho.testArgLine never reached the
        # forked JVM. The host step must list only host projects without -am, prove the
        # classpath before the tests, and pass the native flags through ${os-jvm-flags}.
        step = workflow.split(self.HOST_STEP, 1)[1].split("      - name:", 1)[0]
        # Comments are not commands: every command check reads the step without them.
        commands = "\n".join(line for line in step.splitlines() if not line.lstrip().startswith("#"))
        projects = re.search(r"export M3_SWT_HOST_PROJECTS='([^']+)'", commands).group(1).split(",")
        self.assertEqual(len(projects), len(set(projects)))
        self.assertEqual(set(projects), {":eclipse.platform.swt", ":org.eclipse.swt",
                                         ":eclipse.platform.swt.binaries", ":org.eclipse.swt.svg",
                                         ":org.eclipse.swt.gtk.linux.x86_64", ":org.eclipse.swt.tests"})
        # Tycho's -am closure ignores the target environment: no -am or --also-make
        # token on any command line, including one written directly before a backslash.
        self.assertNotRegex(commands, r"(?m)(^|\s)(-am|--also-make)(\\|=|\s|$)")
        self.assertEqual(len(re.findall(r'-pl "\$M3_SWT_HOST_PROJECTS" (?:\\|verify)\n', commands)), 2)
        flags = re.search(r'export M3_SWT_TEST_JVM_FLAGS="([^"]+)"', commands).group(1).split()
        self.assertEqual(flags, ["-Dswt.library.path=$M3_SWT_NATIVE_DIR",
                                 "-Xlog:library=info:file=$M3_SWT_NATIVE_LOG"])
        self.assertIn('"-Dos-jvm-flags=$M3_SWT_TEST_JVM_FLAGS"', commands)
        self.assertNotIn("-Dtycho.testArgLine=", commands)
        # The guard is the tested verify_test_classpath.py, run as its own command line on
        # the file build-classpath writes for the test bundle, after that pass and before
        # the tests.
        self.assertIn("cp_file=.m3-swt/tests/org.eclipse.swt.tests/target/m3-test-classpath.txt\n", commands)
        self.assertIn("-Dmdep.outputFile=target/m3-test-classpath.txt \\\n", commands)
        guards = list(re.finditer(r"(?m)^\s*" + re.escape(self.GUARD) + r"\s*$", commands))
        self.assertEqual(len(guards), 1)
        self.assertLess(commands.index("maven-dependency-plugin:3.8.1:build-classpath"), guards[0].start())
        self.assertLess(guards[0].start(), commands.index("-DskipTests=false"))
        self.assertNotIn("<<'PY'", commands)
        script = (HERE / "verify_test_classpath.py").read_text()
        self.assertIn('HOST_FRAGMENT = "org.eclipse.swt.gtk.linux.x86_64"', script)
        self.assertIn("SWT_TEST_CLASSPATH_HOST_FRAGMENT=PASS", script)

    def test_host_test_step_runs_only_the_host_fragment_with_native_flags(self):
        self.assert_host_test_step((HERE.parents[1] / ".github/workflows/terminal-vnc-contracts.yml").read_text())

    def test_host_test_step_check_rejects_bypassed_guards_and_also_make(self):
        workflow = (HERE.parents[1] / ".github/workflows/terminal-vnc-contracts.yml").read_text()
        guard_line = "          " + self.GUARD + "\n"
        selection = '              -pl "$M3_SWT_HOST_PROJECTS" \\\n'
        self.assertEqual((workflow.count(guard_line), workflow.count(selection)), (1, 1))
        variants = {
            "commented guard": workflow.replace(guard_line, "          # " + self.GUARD + "\n"),
            "echo guard": workflow.replace(guard_line, "          echo " + self.GUARD + "\n"),
            "--also-make": workflow.replace(selection, selection + "              --also-make \\\n"),
            "-am directly before a backslash": workflow.replace(selection, selection + "              -am\\\n"),
        }
        for name, variant in variants.items():
            with self.subTest(variant=name):
                self.assertNotEqual(variant, workflow)
                with self.assertRaises(AssertionError):
                    self.assert_host_test_step(variant)

    def test_receipt_cannot_claim_native_runtime_qualification(self):
        path = self.target / "binding/expected.json"
        data = json.loads(path.read_text())
        data["runtimeQualification"] = "PASSED"
        path.write_text(json.dumps(data))
        with self.assertRaises(ValueError):
            reuse.verify(self.target)


if __name__ == "__main__":
    unittest.main()
