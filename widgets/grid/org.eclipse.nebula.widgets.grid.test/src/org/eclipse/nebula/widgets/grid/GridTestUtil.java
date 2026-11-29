/*******************************************************************************
 * Copyright (c) 2012 EclipseSource and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 * 
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *    EclipseSource - initial API and implementation
 *    Hitesh Soliwal (Synexia) - viewport mode
 ******************************************************************************/
package org.eclipse.nebula.widgets.grid;

import java.io.IOException;
import java.io.InputStream;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.ScrollBar;
import org.eclipse.swt.widgets.Scrollable;


public class GridTestUtil {

  private GridTestUtil() {
    // prevent instantiation
  }

  public static GridItem[] createGridItems( Grid grid, int rootItems, int childItems ) {
    GridItem[] result = new GridItem[ rootItems * ( childItems + 1 ) ];
    GridColumn column = new GridColumn( grid, SWT.NONE );
    column.setText( "Column 1" );
    column.setWidth( 100 );
    int counter = 0;
    for( int i = 0; i < rootItems; i++ ) {
      GridItem rootItem = new GridItem( grid, SWT.NONE );
      rootItem.setText( "root_" + i );
      result[ counter ] = rootItem;
      counter++ ;
      for( int j = 0; j < childItems; j++ ) {
        GridItem childItem = new GridItem( rootItem, SWT.NONE );
        childItem.setText( "root_" + i + "_child_" + j );
        result[ counter ] = childItem;
        counter++ ;
      }
    }
    return result;
  }

  public static GridColumn[] createGridColumns( Grid grid, int columns, int style ) {
    GridColumn[] result = new GridColumn[ columns ];
    for( int i = 0; i < columns; i++ ) {
      GridColumn column = new GridColumn( grid, style );
      column.setText( "col_" + i );
      column.setWidth( 20 * ( i + 1 ) );
      result[ i ] = column;
    }
    return result;
  }

  public static GridColumn[] createGridColumns( GridColumnGroup group, int columns, int style ) {
    GridColumn[] result = new GridColumn[ columns ];
    for( int i = 0; i < columns; i++ ) {
      GridColumn column = new GridColumn( group, style );
      column.setText( "col_" + i );
      column.setWidth( 20 * ( i + 1 ) );
      result[ i ] = column;
    }
    return result;
  }

  /**
   * Whether the Grid under test fixes the stock defects listed in
   * docs/m3/grid-viewport/UPSTREAM_DEFECTS.tsv: every mode but original. Stock Nebula Grid (no
   * GridViewport class) answers false, as the original mode does.
   */
  public static boolean fixesUpstreamDefects() {
    try {
      java.lang.reflect.Field field = Class.forName( "org.eclipse.nebula.widgets.grid.GridViewport" )
        .getDeclaredField( "UPSTREAM_FIXES" );
      field.setAccessible( true );
      return field.getBoolean( null );
    } catch( ReflectiveOperationException stock ) {
      return false;
    }
  }

  /**
   * Runs a call that throws {@code fixed} in the default mode and {@code stock} in the original
   * mode and on stock Nebula Grid (a {@code null} class: the call returns normally).
   */
  public static void assertThrowsByMode( Class<? extends Throwable> fixed, Class<? extends Throwable> stock,
                                         Runnable call )
  {
    Class<? extends Throwable> expected = fixesUpstreamDefects() ? fixed : stock;
    try {
      call.run();
    } catch( Throwable thrown ) {
      if( expected != null && expected.isInstance( thrown ) ) {
        return;
      }
      throw new AssertionError( "expected " + ( expected == null ? "no exception" : expected.getName() ) + " but got "
                                + thrown, thrown );
    }
    if( expected != null ) {
      throw new AssertionError( "expected " + expected.getName() );
    }
  }

  /**
   * Pumps events until the Grid has handled at least {@code minimumPaintPasses} paint events in
   * total ({@link Grid#paintPasses}) and then none for 200 ms. It waits at most two seconds for the
   * minimum and five seconds in all, requests no paint and never fails: the caller's own
   * assertions judge what was painted.
   * <p>
   * A plain {@code while (display.readAndDispatch())} drain is not enough on GTK3. win32 paints
   * inside {@code Control.update()} and delivers WM_PAINT before its queue runs empty. SWT GTK3's
   * {@code Control.update()} only flushes the queued X11 Expose events (it no longer calls
   * {@code gdk_window_process_updates}), and GTK paints from its frame clock once the queue is
   * empty, after {@code readAndDispatch()} has returned false. The Grid computes its scroll bar
   * values in that paint, so they are only current after it.
   * </p>
   */
  public static void awaitGridPaints( Display display, Grid grid, int minimumPaintPasses ) {
    long start = System.nanoTime();
    long quietSince = start;
    int seen = grid.paintPasses;
    for( ;; ) {
      long now = System.nanoTime();
      if( now - start >= 5_000_000_000L ) {
        return;
      }
      if( seen < minimumPaintPasses ? now - start >= 2_000_000_000L : now - quietSince >= 200_000_000L ) {
        return;
      }
      if( !display.readAndDispatch() ) {
        try {
          Thread.sleep( 5 );
        } catch( InterruptedException interrupted ) {
          Thread.currentThread().interrupt();
          return;
        }
      }
      if( grid.isDisposed() ) {
        return;
      }
      if( grid.paintPasses != seen ) {
        seen = grid.paintPasses;
        quietSince = System.nanoTime();
      }
    }
  }

  /** Whether SWT runs on GTK, where the platform paints from its frame clock (see awaitGridPaints). */
  private static final boolean GTK = "gtk".equals( SWT.getPlatform() );

  /**
   * Brings Grids that a test compares side by side to the state each one has once the platform
   * painted what it invalidated. The scroll bars are sized in the paint (stock and viewport mode
   * alike), and on GTK the client area they leave is the one GTK allocated.
   * <p>
   * The candidates, the Grids under test, are painted by the platform only. A Grid that forgets to
   * invalidate after a change therefore keeps its old scroll bars, and the comparison sees it. On
   * GTK this waits for their frames: the event loop runs until no compared Grid painted for
   * 50 ms (FRAME_QUIET_MILLIS), three frame intervals. A pending frame comes within one interval
   * once the queue is empty, and an allocation after a scroll bar change brings a repaint. A Grid
   * that keeps painting fails the wait. On other platforms the queued events are dispatched and each
   * Grid is updated (win32 paints its damage there, synchronously, and nothing else).
   * </p>
   * <p>
   * The references, the oracle side, open at the same place underneath the candidates. On X11
   * (no compositor) the covered shell receives no expose, so on GTK a reference is also painted the
   * way the platform paints a visible Grid: a Paint event over its whole client area, into an image.
   * That is repeated, with frames in between, until such a paint changes no scroll bar and no client
   * area of any compared Grid. This fails if it takes more than 8 rounds (SETTLE_ROUNDS). Before,
   * a plain readAndDispatch drain returned before GTK painted, the covered side never painted, and
   * the scroll bars, client areas and SetData requests compared depended on timing.
   * </p>
   *
   * @param display    the display of the Grids
   * @param references the oracle Grids (covered), as controls: they may come from Grid builds of other
   *                   class loaders (GridViewportDifferential_Test)
   * @param candidates the Grids under test (on top), as controls
   */
  public static void settleAsPainted( Display display, Control[] references, Control[] candidates ) {
    Control[] all = new Control[ references.length + candidates.length ];
    System.arraycopy( references, 0, all, 0, references.length );
    System.arraycopy( candidates, 0, all, references.length, candidates.length );
    if( !GTK ) {
      while( display.readAndDispatch() ) {
        // drain
      }
      for( Control grid : all ) {
        if( !grid.isDisposed() ) {
          grid.update();
        }
      }
      while( display.readAndDispatch() ) {
        // drain
      }
      return;
    }
    int[] paints = { 0 };
    Listener counter = event -> paints[ 0 ]++;
    for( Control grid : all ) {
      if( !grid.isDisposed() ) {
        grid.addListener( SWT.Paint, counter );
      }
    }
    try {
      awaitFrames( display, paints );
      for( int round = 0; round < SETTLE_ROUNDS; round++ ) {
        String before = geometry( all );
        for( Control reference : references ) {
          paintAsThePlatform( reference );
        }
        if( before.equals( geometry( all ) ) ) {
          return;
        }
        // a reference's bar appeared, went or moved: GTK allocates the new client area in a frame,
        // and the next paint measures the bars again on it (Grid.paintNow)
        awaitFrames( display, paints );
      }
      throw new AssertionError( "the compared Grids did not settle in " + SETTLE_ROUNDS + " rounds: "
                                + geometry( all ) );
    } finally {
      for( Control grid : all ) {
        if( !grid.isDisposed() ) {
          grid.removeListener( SWT.Paint, counter );
        }
      }
    }
  }

  /** Rounds of reference paints and frames after which settleAsPainted fails. */
  private static final int SETTLE_ROUNDS = 8;

  /** Milliseconds without a paint of a compared Grid after which no frame is pending (GTK). */
  private static final long FRAME_QUIET_MILLIS = 50;

  /* runs the event loop until no compared Grid painted for FRAME_QUIET_MILLIS; fails after 5 s */
  private static void awaitFrames( Display display, int[] paints ) {
    long start = System.nanoTime();
    long quietSince = start;
    int seen = paints[ 0 ];
    for( ;; ) {
      long now = System.nanoTime();
      if( now - quietSince >= FRAME_QUIET_MILLIS * 1_000_000L ) {
        return;
      }
      if( now - start >= 5_000_000_000L ) {
        throw new AssertionError( "the compared Grids kept painting for 5 s (" + paints[ 0 ] + " paints)" );
      }
      if( !display.readAndDispatch() ) {
        try {
          Thread.sleep( 2 );
        } catch( InterruptedException interrupted ) {
          Thread.currentThread().interrupt();
          throw new AssertionError( "interrupted while awaiting the Grids' frames", interrupted );
        }
      }
      if( paints[ 0 ] != seen ) {
        seen = paints[ 0 ];
        quietSince = System.nanoTime();
      }
    }
  }

  /** Paints a Grid as the platform's paint of its whole client area does, into an image. */
  public static void paintAsThePlatform( Control grid ) {
    if( grid.isDisposed() || !( grid instanceof Scrollable ) ) {
      return;
    }
    Rectangle area = ( ( Scrollable )grid ).getClientArea();
    int width = Math.max( 1, area.width );
    int height = Math.max( 1, area.height );
    Image image = new Image( grid.getDisplay(), width, height );
    try {
      GC gc = new GC( image );
      try {
        // what the window's background erase does before the paint event
        gc.setBackground( grid.getBackground() );
        gc.fillRectangle( 0, 0, width, height );
        Event event = new Event();
        event.gc = gc;
        event.width = width;
        event.height = height;
        grid.notifyListeners( SWT.Paint, event );
      } finally {
        gc.dispose();
      }
    } finally {
      image.dispose();
    }
  }

  /* the client area and both scroll bars (visibility, selection, maximum, thumb) of each Grid */
  private static String geometry( Control... grids ) {
    StringBuilder geometry = new StringBuilder();
    for( Control grid : grids ) {
      if( !grid.isDisposed() && grid instanceof Scrollable ) {
        Scrollable scrollable = ( Scrollable )grid;
        geometry.append( scrollable.getClientArea() );
        bar( geometry, scrollable.getVerticalBar() );
        bar( geometry, scrollable.getHorizontalBar() );
      }
      geometry.append( '|' );
    }
    return geometry.toString();
  }

  private static void bar( StringBuilder geometry, ScrollBar bar ) {
    if( bar == null ) {
      geometry.append( " -" );
    } else {
      geometry.append( ' ' ).append( bar.getVisible() ).append( ' ' ).append( bar.getSelection() ).append( '/' )
        .append( bar.getMaximum() ).append( '/' ).append( bar.getThumb() );
    }
  }

  public static Image loadImage( Display display, String name ) {
    Image result = null;
    InputStream stream = Fixture.class.getClassLoader().getResourceAsStream( name );
    if( stream != null ) {
      try {
        result = new Image( display, stream );
      } finally {
        try {
          stream.close();
        } catch( IOException unexpected ) {
          throw new RuntimeException( "Failed to close image input stream", unexpected );
        }
      }
    }
    return result;
  }
}
