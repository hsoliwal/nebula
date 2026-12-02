# SPDX-License-Identifier: EPL-2.0
"""Offline refusal and idempotence tests for source-pinned Eclipse parent POM."""
import tempfile
import unittest
import re
from pathlib import Path

from prepare_eclipse_platform_parent import (
    SWT_COMMIT, validate_parent, validate_receiver, publish
)

NS = 'xmlns="http://maven.apache.org/POM/4.0.0"'
PARENT = (f'<project {NS}><groupId>org.eclipse</groupId>'
          '<artifactId>eclipse-platform-parent</artifactId>'
          '<version>4.42.0-SNAPSHOT</version><packaging>pom</packaging>'
          '<properties><tycho.version>5.0.4</tycho.version></properties>'
          '</project>').encode()
SWT = (f'<project {NS}><parent><groupId>org.eclipse</groupId>'
       '<artifactId>eclipse-platform-parent</artifactId>'
       '<version>4.42.0-SNAPSHOT</version>'
       '<relativePath>../eclipse-platform-parent</relativePath>'
       '</parent></project>').encode()


class OriginalEclipseParentSourceTest(unittest.TestCase):
    def test_maven_parent_and_swt_relative_path(self):
        validate_parent(PARENT)
        validate_receiver(SWT)

    def test_rejects_wrong_version_coordinates_and_tycho(self):
        for old, new in [
            (b'4.42.0-SNAPSHOT', b'4.41.0-SNAPSHOT'),
            (b'5.0.4', b'4.0.12'),
            (b'eclipse-platform-parent', b'other-parent'),
            (b'<packaging>pom</packaging>', b'<packaging>jar</packaging>'),
        ]:
            with self.subTest(new=new):
                with self.assertRaises(ValueError):
                    validate_parent(PARENT.replace(old, new, 1))

    def test_rejects_drifted_swt_parent(self):
        for old, new in [
            (b'4.42.0-SNAPSHOT', b'4.41.0-SNAPSHOT'),
            (b'../eclipse-platform-parent', b'../another-parent'),
        ]:
            with self.subTest(new=new):
                with self.assertRaises(ValueError):
                    validate_receiver(SWT.replace(old, new, 1))

    def test_all_parent_preparer_workflows_share_exact_swt_source_pin(self):
        """Refuse a mixed SWT source identity before an expensive native build.

        Every workflow that calls the shared parent preparer must check out the
        same immutable SWT commit expected by prepare(). This automatically
        includes new workflows; it does not constrain independent workflows
        that do not invoke the preparer.
        """
        workflow_dir = Path(__file__).resolve().parents[2] / ".github" / "workflows"
        self.assertTrue(workflow_dir.is_dir(), "Nebula workflow directory missing")
        expected_callers = {
            "maven.yaml",
            "codeql.yml",
            "terminal-vnc-contracts.yml",
            "cdatetime-native-spinner.yml",
        }
        found = set()
        for workflow in sorted((*workflow_dir.glob("*.yml"), *workflow_dir.glob("*.yaml"))):
            source = workflow.read_text(encoding="utf-8")
            if ("releng/swt-receiver/prepare_eclipse_platform_parent.py "
                    ".m3-eclipse-releng .m3-swt") not in source:
                continue
            found.add(workflow.name)
            checkout = re.findall(
                r"(?m)^\\s+repository:\\s*hsoliwal/eclipse\\.platform\\.swt\\s*"
                r"\\n\\s+ref:\\s*([0-9a-f]{40})\\s*$", source)
            self.assertEqual([SWT_COMMIT], checkout,
                             f"{workflow.name}: SWT checkout must match canonical preparer")
            preflight = re.findall(
                r'test\\s+"\\$\\(git -C \\.m3-swt rev-parse HEAD\\)"\\s*=\\s*"([0-9a-f]{40})"',
                source)
            if preflight:
                self.assertEqual([SWT_COMMIT], preflight,
                                 f"{workflow.name}: source preflight must match checkout")
        self.assertTrue(expected_callers <= found,
                        f"Known SWT parent-preparer callers absent: {sorted(expected_callers - found)}")

    def test_publication_is_idempotent_and_never_overwrites(self):
        with tempfile.TemporaryDirectory() as root:
            destination = Path(root) / "eclipse-platform-parent" / "pom.xml"
            publish(destination, PARENT)
            publish(destination, PARENT)
            self.assertEqual(PARENT, destination.read_bytes())
            with self.assertRaises(ValueError):
                publish(destination, SWT)
            link = Path(root) / "parent-link.xml"
            link.symlink_to(destination)
            with self.assertRaises(ValueError):
                publish(link, PARENT)


if __name__ == "__main__":
    unittest.main()
