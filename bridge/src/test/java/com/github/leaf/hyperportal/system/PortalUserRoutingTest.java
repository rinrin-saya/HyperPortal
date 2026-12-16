// SPDX-License-Identifier: GPL-3.0-or-later
package com.github.leaf.hyperportal.system;

import org.junit.Test;
import static org.junit.Assert.*;

public class PortalUserRoutingTest {
    @Test public void ownerUrisSurviveCrossUserDragWithoutAcceptingOtherProviders() {
        assertTrue(PortalUserRouting.isOwnerSystemUiAuthority("com.android.systemui.fileprovider"));
        assertTrue(PortalUserRouting.isOwnerSystemUiAuthority("0@com.android.systemui.fileprovider"));
        for (String authority : new String[]{null, "", "999@com.android.systemui.fileprovider",
                "10@com.android.systemui.fileprovider", "0@external.provider",
                "0@com.android.systemui.fileprovider.evil", "00@com.android.systemui.fileprovider"}) {
            assertFalse(PortalUserRouting.isOwnerSystemUiAuthority(authority));
        }
    }

    @Test public void deriveUserFromFullUidWithoutHardCodingTheCloneId() {
        assertEquals(0, PortalUserRouting.userId(10123));
        assertEquals(999, PortalUserRouting.userId(99910123));
        assertEquals(10, PortalUserRouting.userId(1010123));
    }

    @Test(expected = IllegalArgumentException.class)
    public void missingIdentityCannotBecomeAnOwnerUserGrant() {
        PortalUserRouting.userId(-1);
    }
}
