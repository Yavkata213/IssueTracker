package me.yavor.issuetracker.data.enums;

/** Why a version of a description was saved (database type description_version_source). */
public enum DescriptionVersionSource {
    /** People stopped typing for a while. */
    IDLE,
    /** The last person who had the text open left. */
    CLOSED,
    /** The text as it was just before an older version was restored over it. */
    BEFORE_RESTORE
}
