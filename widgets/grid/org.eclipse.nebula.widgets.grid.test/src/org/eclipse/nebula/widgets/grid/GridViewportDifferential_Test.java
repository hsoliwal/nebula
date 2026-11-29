/*******************************************************************************
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Apache License, Version 2.0, or (at your option) the Eclipse
 * Public License 2.0, which are available at
 * https://www.apache.org/licenses/LICENSE-2.0 and
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 *
 * Contributors:
 *     Hitesh Soliwal (Synexia) - initial API and implementation
 *******************************************************************************/
package org.eclipse.nebula.widgets.grid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import java.io.File;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Arrays;
import java.util.Random;
import java.util.function.Function;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageLoader;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Recorded differential of the Grid viewport (docs/m3/GRID_MEDIATED_VIEWPORT.md): seeded scripts of
 * public API operations run against a stock Grid and a viewport Grid side by side. Every step records
 * answer | scroll bars | top row | selection | cell selection | focus | events, and every seed ends
 * with the printed pixels; any difference fails with the operation log, which is the reproduction.
 * <p>
 * Both Grids come from Grid builds loaded by their own class loader, so each reads the startup mode
 * when its classes initialize: the oracle with {@code swt.widget.mode.Grid=original}, the candidate
 * with {@code viewport}. {@code -Dgrid.differential.oracle=<classes directory>} uses another Grid
 * build as the oracle, for example upstream Nebula.
 * </p>
 */
public class GridViewportDifferential_Test {
	/** The package's logger (brief rule 22: java.util.logging only). */
	private static final java.util.logging.Logger LOG = java.util.logging.Logger.getLogger("org.eclipse.nebula.widgets.grid");

	private static final int SEEDS = Integer.getInteger("grid.differential.seeds", 8).intValue();
	private static final int STEPS = Integer.getInteger("grid.differential.steps", 160).intValue();
	private static final int FIRST_SEED = Integer.getInteger("grid.differential.firstSeed", 0).intValue();
	/* mode of the candidate build (viewport by default, or original), compared against the oracle */
	private static final String CANDIDATE = System.getProperty("grid.differential.candidate", "viewport");
	private static final String PACKAGE = "org.eclipse.nebula.";

	private Display display;
	/*
	 * one shell per Grid, both at the same place: Grid reads the real cursor position (hover state
	 * after a scroll), so both Grids must see it at the same relative position
	 */
	private Shell stockShell, viewportShell;
	private Button focusHolder, stockFocusHolder;

	@Before
	public void setUp() {
		display = Display.getDefault();
		stockShell = shell();
		viewportShell = shell();
		focusHolder = new Button(viewportShell, SWT.PUSH);
		focusHolder.setBounds(5, 340, 60, 25);
		stockFocusHolder = new Button(stockShell, SWT.PUSH);
		stockFocusHolder.setBounds(5, 340, 60, 25);
	}

	private Shell shell() {
		final Shell shell = new Shell(display);
		shell.setBounds(10, 10, 330, 400);
		return shell;
	}

	@After
	public void tearDown() {
		stockShell.dispose();
		viewportShell.dispose();
	}

	/** Loads Grid builds again, child first, so their static state (the startup mode) is their own. */
	static final class IsolatingLoader extends URLClassLoader {
		IsolatingLoader(final URL[] urls, final ClassLoader parent) {
			super(urls, parent);
		}

		@Override
		protected Class<?> loadClass(final String name, final boolean resolve) throws ClassNotFoundException {
			if (!name.startsWith(PACKAGE)) {
				return super.loadClass(name, resolve);
			}
			synchronized (getClassLoadingLock(name)) {
				Class<?> loaded = findLoadedClass(name);
				if (loaded == null) {
					loaded = findClass(name);
				}
				if (resolve) {
					resolveClass(loaded);
				}
				return loaded;
			}
		}
	}

	private static URL location(final Class<?> type) {
		return type.getProtectionDomain().getCodeSource().getLocation();
	}

	/**
	 * A Grid build whose classes initialize with the given startup mode and the classic look (the
	 * differential compares the mechanics; the native look has its own test, GridNativeLook_Test).
	 */
	static ClassLoader gridBuild(final URL gridClasses, final String mode) throws Exception {
		final ClassLoader loader = new IsolatingLoader(new URL[] { gridClasses, location(GridDifferentialDriver.class) },
				GridViewportDifferential_Test.class.getClassLoader());
		final String key = "swt.widget.mode.Grid", lookKey = "org.eclipse.nebula.widgets.grid.look";
		final String old = System.getProperty(key), oldLook = System.getProperty(lookKey);
		System.setProperty(key, mode);
		System.setProperty(lookKey, "classic");
		try {
			Class.forName(PACKAGE + "widgets.grid.Grid", true, loader);
			try {
				Class.forName(PACKAGE + "widgets.grid.GridViewport", true, loader);
			} catch (final ClassNotFoundException e) {
				// a Grid build without the mode switch
			}
			Class.forName(PACKAGE + "widgets.grid.GridNativeLook", true, loader);
		} catch (final ClassNotFoundException e) {
			// a Grid build without the native look
		} finally {
			restore(key, old);
			restore(lookKey, oldLook);
		}
		return loader;
	}

	private static void restore(final String key, final String value) {
		if (value == null) {
			System.clearProperty(key);
		} else {
			System.setProperty(key, value);
		}
	}

	@SuppressWarnings("unchecked")
	static Function<int[], Object> driver(final ClassLoader build, final Shell shell, final int config) throws Exception {
		return (Function<int[], Object>) build.loadClass(GridDifferentialDriver.class.getName())
				.getConstructor(Composite.class, Integer.class, Integer.class)
				.newInstance(shell, Integer.valueOf(5), Integer.valueOf(config));
	}

	private static URL oracleClasses() throws MalformedURLException {
		final String oracle = System.getProperty("grid.differential.oracle");
		return oracle == null ? location(Grid.class) : new File(oracle).toURI().toURL();
	}

	/*
	 * SWT.VIRTUAL tree Grids (G4 step 1): the items get their texts from a SetData listener that
	 * counts the requests per item. Every step answers and paints as the oracle, and the SetData
	 * report (total, items asked, items asked more than once) is part of each compared state, so
	 * the candidate asks exactly the items stock asks, as often. The driver reads item texts by
	 * column (getText(0)), which requests data in both modes alike.
	 */
	@Test
	public void virtualTreeScriptsRequestDataLikeTheStockGrid() throws Exception {
		final ClassLoader stockBuild = gridBuild(oracleClasses(), "original");
		final ClassLoader candidateBuild = gridBuild(location(Grid.class), CANDIDATE);
		for (int seed = 20; seed < 24; seed++) {
			final int config = GridDifferentialDriver.VIRTUAL | seed % 4;
			final Function<int[], Object> stock = driver(stockBuild, stockShell, config);
			final Function<int[], Object> candidate = driver(candidateBuild, viewportShell, config);
			stockShell.open();
			viewportShell.open();
			final String pixels = run(seed, config, stock, candidate);
			final String report = String.valueOf(candidate.apply(new int[] { GridDifferentialDriver.STATE, 0, 0, 0 }));
			LOG.info("GridViewportDifferential_Test: virtual seed " + seed + " config " + config + ", " + STEPS
					+ " steps identical, " + pixels + ";" + report.substring(report.lastIndexOf(" | setdata")));
			for (final Shell shell : new Shell[] { stockShell, viewportShell }) {
				for (final org.eclipse.swt.widgets.Control child : shell.getChildren()) {
					if (!(child instanceof Button)) {
						child.dispose();
					}
				}
			}
		}
	}

	@Test
	public void seededScriptsAnswerAndPaintLikeTheStockGrid() throws Exception {
		final ClassLoader stockBuild = gridBuild(oracleClasses(), "original");
		final ClassLoader viewportBuild = gridBuild(location(Grid.class), CANDIDATE);
		for (int seed = FIRST_SEED; seed < FIRST_SEED + SEEDS; seed++) {
			final int config = seed % 4;
			final Function<int[], Object> stock = driver(stockBuild, stockShell, config);
			final Function<int[], Object> viewport = driver(viewportBuild, viewportShell, config);
			final int[] mode = { GridDifferentialDriver.MODE, 0, 0, 0 };
			assumeTrue("the candidate build does not run in mode " + CANDIDATE, CANDIDATE.equals(viewport.apply(mode)));
			stockShell.open();
			viewportShell.open();
			final String pixels = run(seed, config, stock, viewport);
			LOG.info("GridViewportDifferential_Test: seed " + seed + " config " + config + ", " + STEPS
					+ " steps identical, " + pixels + " (oracle " + stock.apply(mode) + ", candidate " + viewport.apply(mode) + ")");
			for (final Shell shell : new Shell[] { stockShell, viewportShell }) {
				for (final org.eclipse.swt.widgets.Control child : shell.getChildren()) {
					if (!(child instanceof Button)) {
						child.dispose();
					}
				}
			}
		}
	}

	/*
	 * Header and footer content changed after the columns exist, and the footer shown and hidden:
	 * the default mode measures the header and footer again and updates its scroll bars where stock
	 * keeps stale heights and bars (UPSTREAM_DEFECTS.tsv). Exactly the listed steps answer or paint
	 * otherwise than the oracle, and each of them does; every other step, among them the steps
	 * undoing a change, answers and paints as the oracle. The original mode differs in none.
	 */
	@Test
	public void headerAndFooterChangesDivergeExactlyWhereListed() throws Exception {
		final ClassLoader stockBuild = gridBuild(oracleClasses(), "original");
		final ClassLoader candidateBuild = gridBuild(location(Grid.class), CANDIDATE);
		final Function<int[], Object> stock = driver(stockBuild, stockShell, 0);
		final Function<int[], Object> candidate = driver(candidateBuild, viewportShell, 0);
		stockShell.open();
		viewportShell.open();
		final int[][] scene = {
				{ GridDifferentialDriver.HEADER_FONT, 1, 0, 0 }, // UPSTREAM_DEFECTS: header height after content
				{ GridDifferentialDriver.HEADER_FONT, 0, 0, 0 },
				{ GridDifferentialDriver.HEADER_IMAGE, 1, 1, 0 }, // header height after content
				{ GridDifferentialDriver.HEADER_IMAGE, 0, 1, 0 },
				{ GridDifferentialDriver.FOOTER_VISIBLE, 1, 0, 0 }, // scroll bars after footer visibility
				{ 0, 3, 0, 0 },
				{ GridDifferentialDriver.FOOTER_FONT, 1, 2, 0 }, // footer height after content
				{ GridDifferentialDriver.FOOTER_FONT, 0, 2, 0 },
				{ GridDifferentialDriver.FOOTER_TEXT, 1, 2, 0 },
				{ GridDifferentialDriver.FOOTER_VISIBLE, 0, 0, 0 }, // scroll bars after footer visibility
				{ 1, 3, 0, 0 } };
		final boolean fixes = !"original".equals(CANDIDATE);
		final java.util.Set<Integer> accepted = fixes ? java.util.Set.of(java.lang.Integer.valueOf(0), java.lang.Integer.valueOf(2), java.lang.Integer.valueOf(4), java.lang.Integer.valueOf(6), java.lang.Integer.valueOf(9)) : java.util.Set.of();
		final int[] state = { GridDifferentialDriver.STATE, 0, 0, 0 };
		final int[] pixels = { GridDifferentialDriver.PIXELS, 0, 0, 0 };
		drain();
		final StringBuilder verdicts = new StringBuilder();
		for (int step = 0; step < scene.length; step++) {
			final Object stockAnswer = stock.apply(scene[step]);
			final Object candidateAnswer = candidate.apply(scene[step]);
			drain();
			final String expected = stockAnswer + " | " + stock.apply(state);
			final String actual = candidateAnswer + " | " + candidate.apply(state);
			final boolean samePixels = Arrays.equals(((ImageData) stock.apply(pixels)).data,
					((ImageData) candidate.apply(pixels)).data);
			final boolean same = expected.equals(actual) && samePixels;
			verdicts.append(step).append(same ? " identical" : " differs").append('\n');
			if (same == accepted.contains(java.lang.Integer.valueOf(step))) {
				fail("step " + step + " " + Arrays.toString(scene[step]) + (same ? " is identical but listed"
						: " differs but is not listed") + "\n  stock:     " + expected + "\n  candidate: " + actual
						+ "\n  pixels " + (samePixels ? "identical" : "differ") + "\n" + verdicts);
			}
		}
		LOG.info("GridViewportDifferential_Test: header/footer scene, " + scene.length + " steps, "
				+ accepted.size() + " listed divergences, each one observed (oracle " + stock.apply(new int[] {
						GridDifferentialDriver.MODE, 0, 0, 0 }) + ", candidate " + CANDIDATE + ")");
	}

	/*
	 * Header renderers that paint rows below their bounds (a custom empty column header and a
	 * custom column header, IRenderer.getOverflowBelow): stock paints the header first and the rows
	 * over it, so those rows show wherever a row paints nothing (right of the columns; under the
	 * columns once no rows are left). Every step answers and paints as the oracle, in both modes.
	 */
	@Test
	public void customHeaderOverflowPaintsAsStock() throws Exception {
		final ClassLoader stockBuild = gridBuild(oracleClasses(), "original");
		final ClassLoader candidateBuild = gridBuild(location(Grid.class), CANDIDATE);
		final Function<int[], Object> stock = driver(stockBuild, stockShell, 0);
		final Function<int[], Object> candidate = driver(candidateBuild, viewportShell, 0);
		stockShell.open();
		viewportShell.open();
		// a narrow last column leaves room for the empty column header right of the columns
		final int[][] scene = { { GridDifferentialDriver.OVERFLOW_RENDERERS, 1, 1, 0 }, { 13, 0, 3, 0 }, { 20, 3, 0, 0 },
				{ 20, 0, 0, 0 }, { 0, 3, 0, 0 }, { 2, 40, 0, 0 }, { GridDifferentialDriver.REMOVE_ALL, 1, 0, 0 } };
		final int[] state = { GridDifferentialDriver.STATE, 0, 0, 0 };
		final int[] pixels = { GridDifferentialDriver.PIXELS, 0, 0, 0 };
		drain();
		for (int step = 0; step < scene.length; step++) {
			final Object stockAnswer = stock.apply(scene[step]);
			final Object candidateAnswer = candidate.apply(scene[step]);
			drain();
			compare(new StringBuilder("overflow scene\n"), "step " + step, stockAnswer + " | " + stock.apply(state),
					candidateAnswer + " | " + candidate.apply(state));
			final ImageData expected = (ImageData) stock.apply(pixels);
			final ImageData actual = (ImageData) candidate.apply(pixels);
			if (!Arrays.equals(expected.data, actual.data)) {
				save(expected, "overflow-stock-" + step);
				save(actual, "overflow-candidate-" + step);
				fail("overflow scene step " + step + " " + Arrays.toString(scene[step]) + ": pixels differ "
						+ difference(expected, actual));
			}
		}
		LOG.info("GridViewportDifferential_Test: header overflow scene, " + scene.length
				+ " steps identical (oracle " + stock.apply(new int[] { GridDifferentialDriver.MODE, 0, 0, 0 })
				+ ", candidate " + CANDIDATE + ")");
	}

	/**
	 * Upstream defects of stock Grid that the candidate's default mode fixes and that the seeded
	 * scripts meet. These are listed divergences, as in headerAndFooterChangesDivergeExactlyWhereListed:
	 * at such a step the two Grids answer differently, and only in the way the defect's signature
	 * describes. Every other field of the answer and of the state stays identical. The signature
	 * includes the stock value the defect leaves behind, taken from the state both Grids agreed on
	 * before the step. Then both sides get the same resynchronizing operation. After it, the answers
	 * and states must be identical again, and the candidate must not have moved, because it was
	 * already where stock arrives. The script then goes on strictly.
	 * <ul>
	 * <li>D37 (setItemHeight while scrolled to the last page): the content gets shorter and stock's
	 * paint clamps the vertical bar's selection, but stock keeps its cached top row
	 * (Grid.setItemHeight resets neither topIndex nor bottomIndex, and stock's updateScrollbars does not
	 * reset them when the selection changes). Stock shows a partial last page and jumps rows at the
	 * next scroll. The default mode's top row follows the clamped bar. Signature: op setItemHeight,
	 * the same bars on both sides, stock's top row equal to the agreed top row before the step, and
	 * the candidate's top row above it. Resync: RESCROLL, a scroll to the thumb's own position.</li>
	 * <li>D38 (showItem of an item under collapsed parents): stock calls updateScrollbars first, then
	 * expands the parents, then calls setTopIndex against bars not yet updated for the expansion. The
	 * selection clamps to the old range's last page (Grid.showItem; Grid.setTopIndex), so the item
	 * stays hidden. The default mode's bars follow the expansion and the item is shown. Signature:
	 * op showItem with the same Expand events on both sides, stock's vertical selection equal to the
	 * agreed maximum minus thumb before the step, and the candidate's top row below stock's. Resync:
	 * RESCROLL, which clears stock's stale cached top and bottom rows. Then the oracle computes
	 * showItem's own placement from the top row it kept, with bars that include the expansion
	 * (SHOW_PLACEMENT: the item comes in bottom-aligned when it lies below the bottom row, otherwise at
	 * the top), and both sides are set to that row. The candidate must already be there. A second
	 * showItem is no oracle: the item is no longer hidden, and stock answers it as shown wherever it
	 * is.</li>
	 * </ul>
	 * The occurrences documented with the defects (CI runs 46256984764 and 46252452418, GTK3, and
	 * local win32) must be observed where they are listed. Elsewhere a divergence is accepted only
	 * with the exact signature, and it is logged.
	 */
	private static final int D37_STALE_TOP_AFTER_CLAMP = 37, D38_SHOW_ITEM_STALE_BARS = 38;

	/* config, seed, step, defect: the occurrences documented with the listed defects */
	private static final int[][] DOCUMENTED_DIVERGENCES = {
			{ GridDifferentialDriver.FIXED_COLUMN | 2, 30, 10, D37_STALE_TOP_AFTER_CLAMP },
			{ GridDifferentialDriver.VIRTUAL, 20, 25, D37_STALE_TOP_AFTER_CLAMP },
			{ 1, 1, 27, D38_SHOW_ITEM_STALE_BARS } };

	private static final java.util.regex.Pattern TOP = java.util.regex.Pattern.compile("\\| top (\\d+) count ");
	private static final java.util.regex.Pattern VBAR = java.util.regex.Pattern
			.compile("vbar (true|false) (\\d+)/(\\d+) thumb (\\d+) ");
	private static final java.util.regex.Pattern SETDATA = java.util.regex.Pattern.compile(" \\| setdata [^|]*");

	private static int group(final java.util.regex.Pattern pattern, final String text, final int group) {
		final java.util.regex.Matcher matcher = pattern.matcher(text);
		if (!matcher.find()) {
			throw new AssertionError("no " + pattern + " in " + text);
		}
		return Integer.parseInt(matcher.group(group));
	}

	/*
	 * The listed defect whose exact signature this divergent step shows, or 0. agreed is the state
	 * both Grids answered identically before the step.
	 */
	private static int listedDivergence(final int[] op, final String agreed, final String stock, final String candidate) {
		final String stockEvents = stock.substring(stock.lastIndexOf(" | events "));
		final String candidateEvents = candidate.substring(candidate.lastIndexOf(" | events "));
		if (op[0] == GridDifferentialDriver.KINDS - 1) {
			// setItemHeight: only the top row (and the SetData requests of the rows between the two
			// top rows, compared strictly after the resync) may differ
			final int stockTop = group(TOP, stock, 1), candidateTop = group(TOP, candidate, 1);
			final boolean signature = maskTop(stock).equals(maskTop(candidate))
					&& stockTop == group(TOP, agreed, 1) && candidateTop < stockTop
					&& "true".equals(vbar(stock).group(1));
			return signature ? D37_STALE_TOP_AFTER_CLAMP : 0;
		}
		if (op[0] == 3 && stockEvents.equals(candidateEvents) && stockEvents.contains("Expand(")) {
			// showItem: the answer's and the state's top row and the vertical selection may differ
			final int stockTop = group(TOP, stock, 1), candidateTop = group(TOP, candidate, 1);
			final java.util.regex.Matcher before = vbar(agreed);
			final int clamped = Integer.parseInt(before.group(3)) - Integer.parseInt(before.group(4));
			final boolean signature = maskSelection(stock).equals(maskSelection(candidate))
					&& group(VBAR, stock, 2) == clamped && candidateTop > stockTop;
			return signature ? D38_SHOW_ITEM_STALE_BARS : 0;
		}
		return 0;
	}

	private static java.util.regex.Matcher vbar(final String state) {
		final java.util.regex.Matcher matcher = VBAR.matcher(state);
		if (!matcher.find()) {
			throw new AssertionError("no vertical bar in " + state);
		}
		return matcher;
	}

	private static String maskTop(final String state) {
		return SETDATA.matcher(TOP.matcher(state).replaceAll("| top * count ")).replaceAll(" | setdata *");
	}

	private static String maskSelection(final String state) {
		return VBAR.matcher(maskTop(state.replaceFirst("^top \\d+ \\|", "top * |"))).replaceAll("vbar $1 */$3 thumb $4 ");
	}

	/* runs one seed; answers the pixel verdict (a difference fails unless grid.differential.pixelsAdvisory) */
	private String run(final int seed, final int config, final Function<int[], Object> stock,
			final Function<int[], Object> viewport) {
		return run(seed, config, stock, viewport, 0);
	}

	/*
	 * pixelEvery > 0: the pixels are also compared after every that many steps (a horizontal
	 * scroll under a frozen column must paint alike at once, not only at the end)
	 */
	private String run(final int seed, final int config, final Function<int[], Object> stock,
			final Function<int[], Object> viewport, final int pixelEvery) {
		final Random random = new Random(0x6E1DL + seed);
		final StringBuilder log = new StringBuilder("seed " + seed + " config " + config + "\n");
		final int[] state = { GridDifferentialDriver.STATE, 0, 0, 0 };
		drain();
		String agreed = String.valueOf(stock.apply(state));
		compare(log, "initial", agreed, String.valueOf(viewport.apply(state)));
		final boolean fixes = !"original".equals(CANDIDATE);
		final java.util.Map<Integer, Integer> documented = new java.util.TreeMap<>();
		for (final int[] listed : DOCUMENTED_DIVERGENCES) {
			if (fixes && listed[0] == config && listed[1] == seed) {
				documented.put(Integer.valueOf(listed[2]), Integer.valueOf(listed[3]));
			}
		}
		int captures = 0;
		for (int step = 0; step < STEPS; step++) {
			final int[] op = { random.nextInt(GridDifferentialDriver.KINDS), random.nextInt(1 << 20),
					random.nextInt(1 << 20), random.nextInt(1 << 20) };
			log.append(step).append(": ").append(Arrays.toString(op)).append('\n');
			final Object expected = stock.apply(op);
			final Object actual = viewport.apply(op);
			drain();
			String stockState = expected + " | " + stock.apply(state);
			String candidateState = actual + " | " + viewport.apply(state);
			final Integer documentedDefect = documented.remove(Integer.valueOf(step));
			if (!stockState.equals(candidateState)) {
				final int defect = fixes ? listedDivergence(op, agreed, stockState, candidateState) : 0;
				if (defect != 0 && (documentedDefect == null || documentedDefect.intValue() == defect)) {
					// the listed divergence, exactly: both sides agree again after the resync
					stockState = resynchronize(log, seed, step, defect, op, stock, viewport, stockState, candidateState);
					candidateState = stockState;
				}
			} else if (documentedDefect != null) {
				fail("step " + step + " " + Arrays.toString(op) + " is identical but listed in DOCUMENTED_DIVERGENCES (D"
						+ documentedDefect + ")\n  both:     " + stockState + "\nlog:\n" + log);
			}
			compare(log, "step " + step, stockState, candidateState);
			agreed = stockState;
			// the last agreed answers, so a divergence report shows the state it started from
			log.append("   = ").append(stockState.length() > 240 ? stockState.substring(0, 240) : stockState).append('\n');
			if (pixelEvery > 0 && step % pixelEvery == pixelEvery - 1) {
				final String verdict = comparePixels(seed, "step " + step, stock, viewport, log);
				if (verdict != null) {
					return verdict;
				}
				captures++;
			}
		}
		if (!documented.isEmpty()) {
			fail("seed " + seed + " config " + config + ": the listed divergences at steps " + documented.keySet()
					+ " were not reached\nlog:\n" + log);
		}
		final String verdict = comparePixels(seed, "the end", stock, viewport, log);
		// rule 24 (delta-only views): every change of the script was applied as a delta, no index
		// was rebuilt from all the items (-1: a build without the counter)
		final Object rebuilds = viewport.apply(new int[] { GridDifferentialDriver.REBUILDS, 0, 0, 0 });
		if (!"0".equals(String.valueOf(rebuilds)) && !"-1".equals(String.valueOf(rebuilds))) {
			throw new AssertionError("full rebuilds after changes: " + rebuilds + "\n" + log);
		}
		return verdict != null ? verdict
				: "pixels identical" + (captures > 0 ? " (" + (captures + 1) + " captures)" : "") + ", full rebuilds " + rebuilds;
	}

	/*
	 * After a listed divergence: the same resynchronizing operations on both sides (D37 a scroll to the
	 * thumb; D38 that scroll and then setTopIndex to the row stock's showItem chooses with current bars),
	 * then answers and states must be identical and the candidate must not have moved. Answers the
	 * agreed state after the resync.
	 */
	private String resynchronize(final StringBuilder log, final int seed, final int step, final int defect,
			final int[] op, final Function<int[], Object> stock, final Function<int[], Object> viewport,
			final String stockBefore, final String candidateBefore) {
		// D37: a scroll to the thumb's own position; stock's top row follows its clamped bar. D38: the
		// same scroll first, which clears stock's stale cached top and bottom rows (and moves neither
		// side: stock stays on the top row it kept); then the oracle computes showItem's own placement
		// from that top row with bars that include the expansion (SHOW_PLACEMENT: bottom-aligned when
		// the item lies below the bottom row), and both sides are set to that row. A second showItem is
		// no oracle: the item is no longer hidden, and stock answers it as shown wherever it is.
		final int[] state = { GridDifferentialDriver.STATE, 0, 0, 0 };
		final java.util.List<int[]> resync = new java.util.ArrayList<>();
		resync.add(new int[] { GridDifferentialDriver.RESCROLL, 0, 0, 0 });
		Object stockAnswer = stock.apply(resync.get(0));
		Object candidateAnswer = viewport.apply(resync.get(0));
		drain();
		if (defect == D38_SHOW_ITEM_STALE_BARS) {
			final String stockScrolled = stockAnswer + " | " + stock.apply(state);
			final String placement = String.valueOf(stock.apply(new int[] { GridDifferentialDriver.SHOW_PLACEMENT, op[1], 0, 0 }));
			final java.util.regex.Matcher placed = java.util.regex.Pattern.compile("^placement (\\d+) row \\d+ from top (\\d+) ").matcher(placement);
			if (!placed.find() || Integer.parseInt(placed.group(2)) != group(TOP, stockBefore, 1)) {
				fail("step " + step + " (D38): the oracle's placement " + placement + " does not start from the top row it kept, "
						+ stockBefore + "; after the scroll " + stockScrolled + "\nlog:\n" + log);
			}
			log.append("   D38 oracle ").append(placement).append('\n');
			final int[] place = { 2, Integer.parseInt(placed.group(1)), 0, 0 };
			resync.add(place);
			stockAnswer = stock.apply(place);
			candidateAnswer = viewport.apply(place);
			drain();
		}
		final String stockState = stockAnswer + " | " + stock.apply(state);
		final String candidateState = candidateAnswer + " | " + viewport.apply(state);
		log.append("   listed divergence D").append(defect).append(" at seed ").append(seed).append(" step ")
				.append(step).append(", resynchronized by ").append(Arrays.deepToString(resync.toArray())).append('\n');
		compare(log, "resynchronized step " + step + " (D" + defect + ")", stockState, candidateState);
		if (group(TOP, candidateState, 1) != group(TOP, candidateBefore, 1)) {
			fail("step " + step + " (D" + defect + "): the candidate moved when it was resynchronized, "
					+ candidateBefore + " -> " + candidateState + "\nlog:\n" + log);
		}
		LOG.info("GridViewportDifferential_Test: listed divergence D" + defect + " at seed " + seed + " step " + step
				+ " " + Arrays.toString(op) + ", resynchronized: " + stockState);
		return stockState;
	}

	/* each Grid is captured with its own shell active and its focus holder focused, so window
	 * activation (borders, scroll bars) is the same on both sides; null when identical */
	private String comparePixels(final int seed, final String where, final Function<int[], Object> stock,
			final Function<int[], Object> viewport, final StringBuilder log) {
		final int[] pixels = { GridDifferentialDriver.PIXELS, 0, 0, 0 };
		activate(stockShell, stockFocusHolder);
		final ImageData expected = (ImageData) stock.apply(pixels);
		activate(viewportShell, focusHolder);
		final ImageData actual = (ImageData) viewport.apply(pixels);
		if (!Arrays.equals(expected.data, actual.data)) {
			save(expected, "stock-seed" + seed);
			save(actual, "viewport-seed" + seed);
			if (Boolean.getBoolean("grid.differential.pixelsAdvisory")) {
				return "pixels differ: " + difference(expected, actual);
			}
			fail("printed pixels differ at " + where + " of seed " + seed + " " + difference(expected, actual) + "\nlog:\n" + log);
		}
		return null;
	}

	/*
	 * A frozen first column (GridColumn.setFixed; merged upstream as nebula#696 with #165): the
	 * column and its header stay in place while the others scroll under it. Seeded scripts whose
	 * scroll steps also move the horizontal bar, with cell selection and differing heights (a row
	 * header) as variants: every answer (the hit tests getItem, getCell and getColumn at random
	 * points, clicks, bounds) and the pixels after every 20 steps and at the end must equal stock.
	 */
	@Test
	public void frozenFirstColumnScriptsPaintAndHitTestLikeTheStockGrid() throws Exception {
		final ClassLoader stockBuild = gridBuild(oracleClasses(), "original");
		final ClassLoader candidateBuild = gridBuild(location(Grid.class), CANDIDATE);
		for (int seed = 30; seed < 34; seed++) {
			final int config = GridDifferentialDriver.FIXED_COLUMN | seed % 4;
			final Function<int[], Object> stock = driver(stockBuild, stockShell, config);
			final Function<int[], Object> candidate = driver(candidateBuild, viewportShell, config);
			stockShell.open();
			viewportShell.open();
			final String pixels = run(seed, config, stock, candidate, 20);
			LOG.info("GridViewportDifferential_Test: frozen column seed " + seed + " config " + config + ", " + STEPS
					+ " steps identical, " + pixels);
			for (final Shell shell : new Shell[] { stockShell, viewportShell }) {
				for (final org.eclipse.swt.widgets.Control child : shell.getChildren()) {
					if (!(child instanceof Button)) {
						child.dispose();
					}
				}
			}
		}
	}

	/* number of differing pixels and their bounding box (and both sizes when they differ) */
	static String difference(final ImageData expected, final ImageData actual) {
		final String sizes = expected.width == actual.width && expected.height == actual.height ? ""
				: "; sizes differ: expected " + expected.width + "x" + expected.height + ", actual " + actual.width + "x"
						+ actual.height;
		return pixelDifference(expected, actual) + sizes;
	}

	private static String pixelDifference(final ImageData expected, final ImageData actual) {
		int count = 0, left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right = -1, bottom = -1;
		for (int y = 0; y < Math.min(expected.height, actual.height); y++) {
			for (int x = 0; x < Math.min(expected.width, actual.width); x++) {
				if (expected.getPixel(x, y) != actual.getPixel(x, y)) {
					count++;
					left = Math.min(left, x);
					top = Math.min(top, y);
					right = Math.max(right, x);
					bottom = Math.max(bottom, y);
				}
			}
		}
		return count + " pixels in [" + left + "," + top + " .. " + right + "," + bottom + "]";
	}

	private static void compare(final StringBuilder log, final String where, final String expected, final String actual) {
		if (!expected.equals(actual)) {
			fail(where + " differs\n  stock:    " + expected + "\n  viewport: " + actual + "\nlog:\n" + log);
		}
		assertEquals(expected, actual);
	}

	private void activate(final Shell shell, final Button holder) {
		shell.forceActive();
		holder.setFocus();
		drain();
	}

	/*
	 * Processes what the operation queued and lets both Grids paint what they invalidated: answers
	 * are compared in the state each Grid has after the platform painted it. A plain readAndDispatch
	 * drain did that on win32. On GTK3 it returned before the frame clock painted, and the covered
	 * stock shell never painted, so the scroll bars, client areas and SetData requests compared
	 * depended on timing. The candidate (its shell opens second, on top) is painted by the platform
	 * only; the stock oracle underneath is painted as a shown Grid would be
	 * (GridTestUtil.settleAsPainted).
	 */
	private void drain() {
		GridTestUtil.settleAsPainted(display, grids(stockShell), grids(viewportShell));
	}

	/* the Grid of a side: the driver makes it a child of its shell, next to the focus holder */
	private static org.eclipse.swt.widgets.Control[] grids(final Shell shell) {
		final java.util.List<org.eclipse.swt.widgets.Control> grids = new java.util.ArrayList<>();
		for (final org.eclipse.swt.widgets.Control child : shell.getChildren()) {
			if (!(child instanceof Button)) {
				grids.add(child);
			}
		}
		return grids.toArray(new org.eclipse.swt.widgets.Control[0]);
	}

	/* Preserve the legacy latest-frame alias and every bounded diagnostic failure. */
	private static final long MAX_CAPTURE_HISTORY = 512L;
	private static final java.util.concurrent.atomic.AtomicLong CAPTURE_SEQUENCE =
			new java.util.concurrent.atomic.AtomicLong();

	private static void persistDiagnostic(final ImageLoader loader, final File dir,
			final String name, final long sequence) {
		if (sequence < 1 || sequence > MAX_CAPTURE_HISTORY) {
			throw new IllegalStateException("diagnostic PNG history budget exceeded: " + sequence);
		}
		// Commit evidence before updating the legacy latest alias: a failed history
		// write must never replace the previous valid diagnostic screenshot.
		loader.save(new File(dir, name + "-capture-" + ProcessHandle.current().pid()
				+ "-" + sequence + ".png").getPath(), SWT.IMAGE_PNG);
		// Stage the latest alias in the same directory. If PNG I/O fails after
		// truncating the staged file, the preceding good alias remains intact.
		final java.nio.file.Path latest = dir.toPath().resolve(name + ".png");
		final java.nio.file.Path staged;
		try {
			staged = java.nio.file.Files.createTempFile(dir.toPath(), ".grid-latest-", ".png");
		} catch (final java.io.IOException failure) {
			throw new java.io.UncheckedIOException("cannot stage Grid diagnostic latest PNG", failure);
		}
		try {
			loader.save(staged.toString(), SWT.IMAGE_PNG);
			// Never replace the alias with a partly-written file or a non-atomic move.
			java.nio.file.Files.move(staged, latest,
					java.nio.file.StandardCopyOption.ATOMIC_MOVE,
					java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		} catch (final java.io.IOException failure) {
			throw new java.io.UncheckedIOException("cannot publish atomic Grid diagnostic latest PNG", failure);
		} finally {
			try {
				java.nio.file.Files.deleteIfExists(staged);
			} catch (final java.io.IOException failure) {
				throw new java.io.UncheckedIOException("cannot clean Grid diagnostic staging PNG", failure);
			}
		}
	}

	/** Save latest name.png and a separate PNG for the individual failing frame. */
	static void save(final ImageData data, final String name) {
		final String dir = System.getProperty("grid.differential.out");
		if (dir == null) {
			return;
		}
		final ImageLoader loader = new ImageLoader();
		loader.data = new ImageData[] { data };
		persistDiagnostic(loader, new File(dir), name, CAPTURE_SEQUENCE.incrementAndGet());
	}

	@Test
	public void diagnosticFailureFramesRetainHistoryAndBoundStorage() throws Exception {
		final java.nio.file.Path path = java.nio.file.Files.createTempDirectory("grid-native-pixels-");
		try {
			final var palette = new org.eclipse.swt.graphics.PaletteData(0xff0000, 0xff00, 0xff);
			final ImageData red = new ImageData(8, 8, 24, palette);
			final ImageData blue = new ImageData(8, 8, 24, palette);
			red.setPixel(1, 1, 0xff0000);
			blue.setPixel(1, 1, 0xff);
			final ImageLoader loader = new ImageLoader();
			loader.data = new ImageData[] { red };
			persistDiagnostic(loader, path.toFile(), "failure", 1);
			loader.data = new ImageData[] { blue };
			persistDiagnostic(loader, path.toFile(), "failure", 2);
			final String prefix = "failure-capture-" + ProcessHandle.current().pid() + "-";
			assertEquals(red.getPixel(1, 1),
					new ImageData(path.resolve(prefix + "1.png").toString()).getPixel(1, 1));
			assertEquals(blue.getPixel(1, 1),
					new ImageData(path.resolve(prefix + "2.png").toString()).getPixel(1, 1));
			assertEquals(blue.getPixel(1, 1),
					new ImageData(path.resolve("failure.png").toString()).getPixel(1, 1));
			try (var files = java.nio.file.Files.list(path)) {
				assertEquals(3L, files.count());
			}
			// Deliberately reject the historical output. The latest alias must stay
			// on the preceding good frame, not a later unarchived failure.
			final ImageLoader failingHistory = new ImageLoader() {
				@Override
				public void save(final String filename, final int format) {
					if (filename.contains("-capture-")) {
						throw new IllegalStateException("injected historical write failure");
					}
					super.save(filename, format);
				}
			};
			failingHistory.data = new ImageData[] { red };
			try {
				persistDiagnostic(failingHistory, path.toFile(), "failure", 3);
				fail("failed history write must remain fatal");
			} catch (final IllegalStateException expected) {
				org.junit.Assert.assertTrue(expected.getMessage().contains("injected"));
			}
			assertEquals(blue.getPixel(1, 1),
					new ImageData(path.resolve("failure.png").toString()).getPixel(1, 1));
			try (var files = java.nio.file.Files.list(path)) {
				assertEquals(3L, files.count());
			}
			// Inject a partially-written latest-image staging file: no truncated
			// alias or abandoned temporary PNG may escape the original JUnit.
			final ImageLoader failingAlias = new ImageLoader() {
				@Override
				public void save(final String filename, final int format) {
					if (new File(filename).getName().startsWith(".grid-latest-")) {
						try {
							java.nio.file.Files.write(java.nio.file.Path.of(filename), new byte[] { 82, 69, 68 });
						} catch (final java.io.IOException failure) {
							throw new java.io.UncheckedIOException(failure);
						}
						throw new IllegalStateException("injected partial latest alias write");
					}
					super.save(filename, format);
				}
			};
			failingAlias.data = new ImageData[] { red };
			try {
				persistDiagnostic(failingAlias, path.toFile(), "failure", 4);
				fail("partial alias writer failure must remain fatal");
			} catch (final IllegalStateException expected) {
				org.junit.Assert.assertTrue(expected.getMessage().contains("injected"));
			}
			assertEquals(blue.getPixel(1, 1),
					new ImageData(path.resolve("failure.png").toString()).getPixel(1, 1));
			assertEquals(red.getPixel(1, 1),
					new ImageData(path.resolve(prefix + "4.png").toString()).getPixel(1, 1));
			try (var files = java.nio.file.Files.list(path)) {
				assertEquals("failed staging temp must be deleted", 4L, files.count());
			}
			try {
				persistDiagnostic(loader, path.toFile(), "failure", MAX_CAPTURE_HISTORY + 1);
				fail("exhausted history budget must refuse before writing");
			} catch (final IllegalStateException expected) {
				org.junit.Assert.assertTrue(expected.getMessage().contains("budget"));
			}
			try (var files = java.nio.file.Files.list(path)) {
				assertEquals(4L, files.count());
			}
		} finally {
			try (var files = java.nio.file.Files.list(path)) {
				for (final var entry : files.toList()) java.nio.file.Files.deleteIfExists(entry);
			}
			java.nio.file.Files.deleteIfExists(path);
		}
	}
}
