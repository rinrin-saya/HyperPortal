// SPDX-License-Identifier: GPL-3.0-or-later
package com.github.leaf.hyperportal.system;

/** Owner-user SystemUI URIs may acquire an explicit user during a global drag. */
public final class PortalUserRouting {
    private static final String AUTHORITY = "com.android.systemui.fileprovider";

    private PortalUserRouting() { }

    public static boolean isOwnerSystemUiAuthority(String authority) {
        return AUTHORITY.equals(authority) || ("0@" + AUTHORITY).equals(authority);
    }

    public static int userId(int uid) {
        if (uid < 0) throw new IllegalArgumentException("Missing caller UID");
        return uid / 100000;
    }
}
