package com.example.iphonecontacts.data.model;

/**
 * Represents an account or custom list card displayed on the Lists Hub screen.
 */
public class ContactAccountGroup {

    public static final String TYPE_ALL = "ALL_CONTACTS";
    public static final String TYPE_CUSTOM = "CUSTOM_LIST";

    public final String id;
    public final String headerTitle;
    public final String rowTitle;
    public final String accountName;
    public final String accountType;
    public final int count;
    public final boolean isAllContacts;
    public final boolean isCustomList;
    public final long groupId;
    public boolean isCollapsed;

    public ContactAccountGroup(
            String id,
            String headerTitle,
            String rowTitle,
            String accountName,
            String accountType,
            int count,
            boolean isAllContacts,
            boolean isCustomList,
            long groupId) {
        this.id = id;
        this.headerTitle = headerTitle;
        this.rowTitle = rowTitle;
        this.accountName = accountName;
        this.accountType = accountType;
        this.count = count;
        this.isAllContacts = isAllContacts;
        this.isCustomList = isCustomList;
        this.groupId = groupId;
        this.isCollapsed = false;
    }
}
