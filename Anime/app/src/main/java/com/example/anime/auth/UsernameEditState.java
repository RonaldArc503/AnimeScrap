package com.example.anime.auth;

/** Availability belongs to one input revision; older responses cannot enable an update. */
public final class UsernameEditState {
    private int revision;
    private String username = "";
    private boolean available;
    public int edit(String value) { username = value; available = false; return ++revision; }
    public boolean current(int request) { return request == revision; }
    public String username() { return username; }
    public boolean checked(int request, boolean free) {
        if (!current(request)) return false;
        available = free;
        return true;
    }
    public boolean canUpdate() { return available && UsernamePolicy.isValid(username); }
}
