package com.ronaldcolocho.pelirex.provider;

import com.google.gson.JsonElement;

public class PlayerResponse {
    private boolean success;
    private JsonElement servers;
    private JsonElement embeds;
    private JsonElement sources;
    private JsonElement raw;

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public JsonElement getServers() {
        return servers;
    }

    public void setServers(JsonElement servers) {
        this.servers = servers;
    }

    public JsonElement getEmbeds() {
        return embeds;
    }

    public void setEmbeds(JsonElement embeds) {
        this.embeds = embeds;
    }

    public JsonElement getSources() {
        return sources;
    }

    public void setSources(JsonElement sources) {
        this.sources = sources;
    }

    public JsonElement getRaw() {
        return raw;
    }

    public void setRaw(JsonElement raw) {
        this.raw = raw;
    }
}
