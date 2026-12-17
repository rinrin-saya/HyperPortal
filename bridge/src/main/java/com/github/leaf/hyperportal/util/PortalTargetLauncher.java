// SPDX-License-Identifier: GPL-3.0-or-later
package com.github.leaf.hyperportal.util;

import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import android.content.pm.PackageManager;
import android.os.Process;
import android.os.UserManager;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Launch options belong to the final recipient, never to our transparent proxy. */
public final class PortalTargetLauncher {
    private static final String TAG = "HyperPortal/TargetLauncher";
    private static final int WINDOWING_MODE_FREEFORM = 5;

    private PortalTargetLauncher() { }

    /** May query package/window state; call off SystemUI's input thread. */
    public static Bundle createOptions(Context context, String targetPackage) {
        if (targetPackage == null || targetPackage.isEmpty()) return null;
        try {
            Class<?> utils = Class.forName("android.util.MiuiMultiWindowUtils", false,
                    context.getClassLoader());
            Object options;
            try {
                Method factory = utils.getMethod("getActivityOptions",
                        Context.class, String.class, boolean.class, boolean.class);
                options = factory.invoke(null, context, targetPackage, true, false);
            } catch (NoSuchMethodException olderSystem) {
                Method factory = utils.getMethod("getActivityOptions",
                        Context.class, String.class, boolean.class);
                options = factory.invoke(null, context, targetPackage, true);
            }
            // A null result is the OS declining this target. Respect it.
            if (options instanceof ActivityOptions) {
                Object mode = ActivityOptions.class.getMethod("getLaunchWindowingMode")
                        .invoke(options);
                if (Integer.valueOf(WINDOWING_MODE_FREEFORM).equals(mode)) {
                    return ((ActivityOptions) options).toBundle();
                }
            }
            return null;
        } catch (ClassNotFoundException | NoSuchMethodException unavailable) {
            // Standard Android fallback only on devices advertising freeform support.
            try {
                if (!context.getPackageManager().hasSystemFeature(
                        "android.software.freeform_window_management")) return null;
                ActivityOptions options = ActivityOptions.makeBasic();
                ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class)
                        .invoke(options, WINDOWING_MODE_FREEFORM);
                return options.toBundle();
            } catch (ReflectiveOperationException | RuntimeException failure) {
                PortalLog.w(TAG, "standard freeform options unavailable", failure);
                return null;
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            PortalLog.w(TAG, "HyperOS freeform options unavailable target=" + targetPackage, failure);
            return null;
        }
    }

    /**
     * A system chooser is user-selected when this package is installed in another
     * Android user (for example, MIUI/HyperOS Dual apps). Do not pass freeform
     * options in that case, or the chooser itself opens in a small window.
     *
     * This runs from the target action's background executor, not SystemUI's input thread.
     */
    public static boolean hasPackageInOtherUser(Context context, String targetPackage) {
        if (context == null || targetPackage == null || targetPackage.isEmpty()) return true;
        try {
            UserManager userManager = (UserManager) context.getSystemService(Context.USER_SERVICE);
            if (userManager == null) throw new IllegalStateException("UserManager unavailable");

            Method getUsers = UserManager.class.getMethod("getUsers");
            Object result = getUsers.invoke(userManager);
            if (!(result instanceof List<?>)) {
                throw new IllegalStateException("UserManager.getUsers returned no user list");
            }
            List<Integer> userIds = new ArrayList<>();
            for (Object user : (List<?>) result) {
                if (user == null) throw new IllegalStateException("UserManager returned null user");
                Field id = user.getClass().getField("id");
                userIds.add(id.getInt(user));
            }

            PackageManager packageManager = context.getPackageManager();
            Method getPackageInfoAsUser = PackageManager.class.getMethod(
                    "getPackageInfoAsUser", String.class, int.class, int.class);
            int currentUserId = Process.myUid() / 100_000;
            boolean installedElsewhere = hasPackageInOtherUser(currentUserId, userIds, userId -> {
                try {
                    getPackageInfoAsUser.invoke(packageManager, targetPackage, 0, userId);
                    return true;
                } catch (InvocationTargetException error) {
                    if (error.getCause() instanceof PackageManager.NameNotFoundException) {
                        return false;
                    }
                    throw error;
                }
            });
            if (installedElsewhere) {
                PortalLog.i(TAG, "target installed for another user; bypassing freeform target="
                        + targetPackage);
            }
            return installedElsewhere;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            // If user routing cannot be inspected, keep the system chooser in a normal window.
            PortalLog.w(TAG, "could not inspect target users; bypassing freeform target="
                    + targetPackage, failure);
            return true;
        }
    }

    public static boolean shouldUseFreeform(boolean requested, boolean installedInOtherUser) {
        return requested && !installedInOtherUser;
    }

    static boolean hasPackageInOtherUser(int currentUserId, Iterable<Integer> userIds,
                                         UserPackageLookup lookup) throws ReflectiveOperationException {
        if (currentUserId < 0 || userIds == null || lookup == null) {
            throw new IllegalArgumentException("Missing user package lookup input");
        }
        for (Integer userId : userIds) {
            if (userId == null || userId < 0) {
                throw new IllegalArgumentException("Invalid Android user id");
            }
            if (userId != currentUserId && lookup.isInstalled(userId)) return true;
        }
        return false;
    }

    interface UserPackageLookup {
        boolean isInstalled(int userId) throws ReflectiveOperationException;
    }

    /** Returns whether options were accepted; normal-launch failure still propagates. */
    public static boolean start(Context context, Intent intent, Bundle options) {
        return attemptLaunch(options != null, () -> {
            try {
                context.startActivity(new Intent(intent), new Bundle(options));
            } catch (RuntimeException failure) {
                PortalLog.w(TAG, "freeform start rejected; retrying original intent", failure);
                throw failure;
            }
        }, () -> context.startActivity(new Intent(intent)));
    }

    static boolean attemptLaunch(boolean hasOptions, Runnable windowed, Runnable normal) {
        if (hasOptions) {
            try {
                windowed.run();
                return true;
            } catch (RuntimeException rejected) {
                // Retry once with the same payload/grants and no window options.
            }
        }
        normal.run();
        return false;
    }
}
