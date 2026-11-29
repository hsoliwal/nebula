<!-- SPDX-License-Identifier: EPL-2.0 -->
# Original Grid owner — headless span plan contract

The script compiles the **real production**
`GridCellSpanManager.java` using `javac --release 17 -Xlint:all -Werror`
on Java 17 and Java 21. The only stub is SWT's simple `Rectangle`
geometry class, which exists exclusively in this source-test directory
and is never packaged or linked into a native Grid.

Five thousand simulated paint frames exercise the empty-cell fast path,
overlapping span insertion order, retained first match, consume semantics
and exact reset of last-used/rectangle state while preserving the same
parent-owned List instance. The script also inspects `javap` bytecode
to reject any residual `java/util/Iterator` dependency in the hot cell
search loop. This proves the span tracker independently, not the entire
SWT Grid painting pipeline.

The product change borrows two plans in the original Grid owner, with a
deeper reentrant paint falling back to an independent plan, and returns
each via try/finally. A separate native JUnit test validates those
lifetimes and is included in the regular Tycho test suite. Native
GTK3/GTK4/Win32/Cocoa rendering, OSGi, pixel parity, selection, and
accessibility remain **mandatory** before merging or release claims.

Run `bash releng/verification/grid-span-scratch/verify.sh`.
