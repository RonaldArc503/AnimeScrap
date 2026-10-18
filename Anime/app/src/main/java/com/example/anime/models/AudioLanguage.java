package com.example.anime.models;

import java.io.Serializable;

public class AudioLanguage implements Serializable {

    public enum Type {
        ORIGINAL,
        DUBBED,
        LATINO,
        SUBBED
    }

    private String code;
    private String nativeName;
    private String displayName;
    private int flagResId;
    private Type type;

    public AudioLanguage() {}

    public AudioLanguage(String code, String nativeName, String displayName, int flagResId, Type type) {
        this.code = code;
        this.nativeName = nativeName;
        this.displayName = displayName;
        this.flagResId = flagResId;
        this.type = type;
    }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getNativeName() { return nativeName; }
    public void setNativeName(String nativeName) { this.nativeName = nativeName; }

    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }

    public int getFlagResId() { return flagResId; }
    public void setFlagResId(int flagResId) { this.flagResId = flagResId; }

    public Type getType() { return type; }
    public void setType(Type type) { this.type = type; }

    public String getBadgeLabel() {
        switch (type) {
            case ORIGINAL: return "Original";
            case DUBBED: return "Doblado";
            case LATINO: return "Latino";
            case SUBBED: return "Subtitulado";
            default: return "";
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        AudioLanguage that = (AudioLanguage) o;
        return code != null ? code.equals(that.code) : that.code == null;
    }

    @Override
    public int hashCode() {
        return code != null ? code.hashCode() : 0;
    }
}
