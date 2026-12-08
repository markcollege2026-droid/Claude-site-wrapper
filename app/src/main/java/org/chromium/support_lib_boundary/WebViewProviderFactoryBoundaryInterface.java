// Copyright 2018 The Chromium Authors
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.
//
// Vendored subset: only the members this app calls. The interface name and package are part of
// WebView's support-library boundary contract and must not change; the method set is reduced to
// what the proxy-override glue uses (a java.lang.reflect.Proxy only dispatches the methods that
// are actually invoked on it).

package org.chromium.support_lib_boundary;

/** Boundary interface for WebView globals and singletons (reduced subset). */
public interface WebViewProviderFactoryBoundaryInterface {
    /** Feature names this WebView build supports, e.g. {@code "PROXY_OVERRIDE:3"}. */
    String[] getSupportedFeatures();

    /* SupportLibraryProxyController */
    java.lang.reflect.InvocationHandler getProxyController();
}
