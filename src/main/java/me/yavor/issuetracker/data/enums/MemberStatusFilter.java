package me.yavor.issuetracker.data.enums;

/** Which rows of the members table to show (the {@code status} parameter). INVITED rows come with invitations. */
public enum MemberStatusFilter {
    ALL,
    ACTIVE,
    INVITED,
    DEACTIVATED
}
