package com.example.iphonecontacts.data.model;

import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents a per-number Favourite item in both the Favourites list and Unified 2x4 grid
 * (or the 8th Show All collage tile).
 */
public class FavoriteContact {

    @Nullable
    public final Contact contact;
    @NonNull
    public final String phoneNumber;
    @NonNull
    public final String phoneLabel;
    public final boolean isShowAllTile;
    public final List<Contact> collageContacts = new ArrayList<>();

    public FavoriteContact(@NonNull Contact contact) {
        this(contact, contact.getPrimaryPhone(), resolveDefaultLabel(contact));
    }

    public FavoriteContact(
            @NonNull Contact contact,
            @Nullable String phoneNumber,
            @Nullable String phoneLabel) {
        this.contact = contact;
        this.phoneNumber = TextUtils.isEmpty(phoneNumber) ? contact.getPrimaryPhone() : phoneNumber;
        this.phoneLabel = TextUtils.isEmpty(phoneLabel) ? resolveDefaultLabel(contact) : phoneLabel;
        this.isShowAllTile = false;
    }

    public FavoriteContact(@Nullable List<Contact> collageContacts) {
        this.contact = null;
        this.phoneNumber = "";
        this.phoneLabel = "";
        this.isShowAllTile = true;
        if (collageContacts != null) {
            this.collageContacts.addAll(collageContacts);
        }
    }

    @NonNull
    private static String resolveDefaultLabel(@NonNull Contact contact) {
        if (!contact.phones.isEmpty() && !TextUtils.isEmpty(contact.phones.get(0).label)) {
            return contact.phones.get(0).label;
        }
        return "mobile";
    }
}
