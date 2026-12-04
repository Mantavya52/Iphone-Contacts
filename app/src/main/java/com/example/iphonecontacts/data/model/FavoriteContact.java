package com.example.iphonecontacts.data.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents a tile in the 2x4 Unified Calls Favorites grid (contact tile or Show All collage).
 */
public class FavoriteContact {

    public final Contact contact;
    public final boolean isShowAllTile;
    public final List<Contact> collageContacts = new ArrayList<>();

    public FavoriteContact(Contact contact) {
        this.contact = contact;
        this.isShowAllTile = false;
    }

    public FavoriteContact(List<Contact> collageContacts) {
        this.contact = null;
        this.isShowAllTile = true;
        if (collageContacts != null) {
            this.collageContacts.addAll(collageContacts);
        }
    }
}
