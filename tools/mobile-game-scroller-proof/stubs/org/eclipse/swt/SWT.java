/*******************************************************************************
 * Copyright (c) 2026 Synexia and contributors.
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 ******************************************************************************/
package org.eclipse.swt;
public final class SWT {
 public static final int Dispose=12, ERROR_WIDGET_DISPOSED=24,ERROR_THREAD_INVALID_ACCESS=22;
 private SWT(){}
 public static void error(int code){throw new IllegalStateException("SWT error "+code);}
}
