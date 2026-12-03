package me.yavor.issuetracker.data.enums;

import java.util.Arrays;
import java.util.Optional;

/** How the members table is ordered (the {@code sort} parameter, spelled as the frontend sends it). */
public enum MemberSort {
    NAME("name"),
    LAST_ACTIVE("lastActive"),
    JOINED("joined");

    private final String value;

    MemberSort(String value) {
        this.value = value;
    }

    public static Optional<MemberSort> ofValue(String value) {
        return Arrays.stream(values()).filter(sort -> sort.value.equals(value)).findFirst();
    }
}
