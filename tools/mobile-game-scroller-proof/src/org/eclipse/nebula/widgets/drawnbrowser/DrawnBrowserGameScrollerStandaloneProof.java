/*******************************************************************************
 * Copyright (c) 2026 Synexia and contributors.
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 ******************************************************************************/
package org.eclipse.nebula.widgets.drawnbrowser;
import org.eclipse.swt.widgets.Display;
public final class DrawnBrowserGameScrollerStandaloneProof {
 private static void check(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] args)throws Exception {
  Display display=new Display();
  DrawnBrowser b=new DrawnBrowser(display);
  DrawnBrowserGameScroller g=new DrawnBrowserGameScroller(b);
  g.pan(0,-75);check(b.getScrollY()==75);
  g.pan(0,25);check(b.getScrollY()==50);
  g.pan(0,-Float.MAX_VALUE);check(b.getScrollY()==1000000);
  g.pan(0,Float.MAX_VALUE);check(b.getScrollY()==0);
  g.pan(0,-50);check(b.getScrollY()==50);
  g.transform(1,-20,1.5f,0.1f);check(b.getScrollY()==70);
  g.fling(-900);check(g.isAnimating()&&display.queued()==1);
  Thread.sleep(25);display.fire();check(b.getScrollY()>70);
  g.cancel();check(!g.isAnimating()&&display.queued()==0);
  g.fling(-1000);check(display.queued()==1);
  b.dispose();check(display.queued()==0);
  g.close();
  System.out.println("DrawnBrowserGameScrollerStandaloneProof PASS");
 }
}
