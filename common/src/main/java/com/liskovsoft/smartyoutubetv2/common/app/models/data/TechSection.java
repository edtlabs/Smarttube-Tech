package com.liskovsoft.smartyoutubetv2.common.app.models.data;

/**
 * Section ids of the Tech build's own categories.<br/>
 * Kept in the app (not in MediaServiceCore's MediaGroup) so the fork builds against the upstream submodule.
 */
public final class TechSection {
    public static final int TYPE_TECHNOLOGY = 23;
    public static final int TYPE_SUSTAINABILITY = 24;
    public static final int TYPE_FOOD = 25;
    public static final int TYPE_SUBS = 26;
    public static final int TYPE_OTHER = 27;

    private TechSection() {
    }
}
