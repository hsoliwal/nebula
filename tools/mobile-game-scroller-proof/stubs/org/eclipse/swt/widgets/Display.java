/*******************************************************************************
 * Copyright (c) 2026 Synexia and contributors.
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 ******************************************************************************/
package org.eclipse.swt.widgets;
import java.util.*;
public class Display {
 private final Thread owner=Thread.currentThread();
 private final IdentityHashMap<Runnable,Boolean> tasks=new IdentityHashMap<>();
 private boolean disposed;
 public Thread getThread(){return owner;}
 public boolean isDisposed(){return disposed;}
 public void timerExec(int ms,Runnable r){if(ms<0)tasks.remove(r);else tasks.put(r,true);}
 public int queued(){return tasks.size();}
 public void fire(){var c=new ArrayList<>(tasks.keySet());tasks.clear();for(var r:c)r.run();}
}
