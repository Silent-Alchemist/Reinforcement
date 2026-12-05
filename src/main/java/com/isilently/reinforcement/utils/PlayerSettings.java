package com.isilently.reinforcement.utils;

public record PlayerSettings(
        boolean showGroup,
        boolean showPercentage,
        boolean showMaximumHp,
        boolean filterByHeldTier,
        long groupFilterId) {

    public static final int GROUP_LABEL = 1;
    public static final int PERCENTAGE = 1 << 1;
    public static final int MAXIMUM_HP = 1 << 2;

    public PlayerSettings {
        if (groupFilterId < 0) {
            groupFilterId = 0;
        }
    }

    public static PlayerSettings defaults() {
        return new PlayerSettings(false, false, false, false, 0);
    }

    public int hologramFormat(boolean detailed) {
        int format = showGroup ? GROUP_LABEL : 0;
        if (showPercentage || detailed) {
            format |= PERCENTAGE;
        }
        if (showMaximumHp || detailed) {
            format |= MAXIMUM_HP;
        }
        return format;
    }

    public PlayerSettings withShowGroup(boolean value) {
        return new PlayerSettings(value, showPercentage, showMaximumHp, filterByHeldTier, groupFilterId);
    }

    public PlayerSettings withShowPercentage(boolean value) {
        return new PlayerSettings(showGroup, value, showMaximumHp, filterByHeldTier, groupFilterId);
    }

    public PlayerSettings withShowMaximumHp(boolean value) {
        return new PlayerSettings(showGroup, showPercentage, value, filterByHeldTier, groupFilterId);
    }

    public PlayerSettings withFilterByHeldTier(boolean value) {
        return new PlayerSettings(showGroup, showPercentage, showMaximumHp, value, groupFilterId);
    }

    public PlayerSettings withGroupFilterId(long value) {
        return new PlayerSettings(showGroup, showPercentage, showMaximumHp, filterByHeldTier, value);
    }
}
