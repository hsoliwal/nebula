/*******************************************************************************
 * Copyright (c) 2026 Synexia and contributors.
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 ******************************************************************************/
package org.eclipse.nebula.widgets.drawnbrowser;
import org.eclipse.swt.widgets.*;
import java.util.*;
public final class DrawnBrowser {
 private final Display display;
 private final List<Listener> disposed=new ArrayList<>();
 private int y;
 private boolean gone;
 public DrawnBrowser(Display display){this.display=display;}
 public Display getDisplay(){if(Thread.currentThread()!=display.getThread())throw new IllegalStateException("thread");return display;}
 public int getScrollY(){return y;}
 public void setScrollY(int v){y=Math.max(0,Math.min(1000000,v));}
 public boolean isDisposed(){return gone;}
 public void addListener(int type,Listener l){disposed.add(l);}
 public void removeListener(int type,Listener l){disposed.remove(l);}
 public void dispose(){for(var l:List.copyOf(disposed))l.handleEvent(new Event());gone=true;}
}
