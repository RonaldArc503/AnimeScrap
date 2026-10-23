package com.example.anime.network;

import com.example.anime.models.Server;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.StringReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses JKAnime's server metadata without network, Android lifecycle or player decisions. */
final class JKAnimeEpisodeServerParser {
    private static final Pattern SERVERS_ASSIGNMENT = Pattern.compile("\\bvar\\s+servers\\s*=\\s*(?=\\[)");
    private static final String[] LEGACY_SELECTORS = {
            "div.tab-video button[data-server]", "div.tab-video a[data-server]",
            "ul.tab-server li[data-server]", "div.servers button[data-server]",
            ".video-tab button[data-server]", "[data-server]"
    };

    private JKAnimeEpisodeServerParser() {}

    static boolean isJkPage(Document doc) {
        URI uri = httpUri(doc.location());
        return uri != null && isHost(uri.getHost(), "jkanime.net");
    }

    static boolean isInternalPlayerUrl(String url) {
        URI uri = httpUri(url);
        return uri != null && isHost(uri.getHost(), "jkanime.net")
                && uri.getPath() != null && uri.getPath().startsWith("/jkplayer/");
    }

    static Map<Integer, String> readNames(Document doc) {
        Map<Integer, String> names = new HashMap<>();
        // Keep the old lookup for AJAX/legacy layouts and other callers of the scraper.
        for (String selector : LEGACY_SELECTORS) {
            for (Element button : doc.select(selector)) readName(button, "data-server", names);
            if (!names.isEmpty()) break;
        }
        if (isJkPage(doc)) {
            for (Element button : doc.select("a.servers[data-id], .bg-servers a[data-id]")) {
                readName(button, "data-id", names);
            }
        }
        return names;
    }

    private static void readName(Element button, String attribute, Map<Integer, String> names) {
        try {
            int index = Integer.parseInt(button.attr(attribute).trim());
            String name = button.text().trim();
            if (name.isEmpty()) name = button.attr("title").trim();
            if (index >= 0 && !name.isEmpty()) names.put(index, name);
        } catch (NumberFormatException ignored) {
            // An unrelated or templated data-id is not a server index.
        }
    }

    /** Adds metadata only. Existing internal embeds keep their URLs and relative order. */
    static void appendExternalServers(Document doc, List<Server> servers) {
        if (!isJkPage(doc)) return;
        Map<String, String> suffixes = languageSuffixes(doc);
        Set<String> seen = new HashSet<>();
        for (Server server : servers) seen.add(server.getEmbedUrl());
        List<Server> prepend = new ArrayList<>();
        List<Server> append = new ArrayList<>();
        for (Element script : doc.select("script:not([src])")) {
            String js = script.data();
            Matcher assignment = SERVERS_ASSIGNMENT.matcher(js);
            while (assignment.find()) {
                try {
                    // Read one JSON value, not a regex ending at the first ']' in a string.
                    JsonReader reader = new JsonReader(new StringReader(js.substring(assignment.end())));
                    JsonElement value = JsonParser.parseReader(reader);
                    if (!value.isJsonArray()) continue;
                    for (JsonElement element : value.getAsJsonArray()) {
                        if (!element.isJsonObject()) continue;
                        try {
                            JsonObject entry = element.getAsJsonObject();
                            String name = string(entry, "server").trim();
                            String encoded = string(entry, "remote").replaceAll("\\s+", "");
                            String url = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8).trim();
                            URI uri = httpUri(url);
                            if (name.isEmpty() || uri == null || excluded(name, uri.getHost()) || !seen.add(url)) continue;
                            String suffix = suffixes.getOrDefault(string(entry, "lang"), "");
                            Server server = new Server(withSuffix(name, suffix), url);
                            if (suffix.isEmpty() && !name.endsWith(" (Sub)")
                                    && !name.endsWith(" (Latino)")) server.setLanguage(null);
                            // The website inserts each append=1 entry before the current first button.
                            if ("1".equals(string(entry, "append"))) prepend.add(0, server);
                            else append.add(server);
                        } catch (IllegalArgumentException | IllegalStateException ignored) {
                            // One malformed entry must not discard the internal players or its siblings.
                        }
                    }
                } catch (com.google.gson.JsonParseException | IllegalStateException ignored) {
                    // Preserve existing video[N] servers when the optional JSON block is invalid.
                }
            }
        }
        servers.addAll(0, prepend);
        servers.addAll(append);
    }

    static void removeExcludedServers(Document doc, List<Server> servers) {
        if (!isJkPage(doc)) return;
        servers.removeIf(server -> {
            URI uri = httpUri(server.getEmbedUrl());
            return uri != null && excluded(server.getNombre() == null ? "" : server.getNombre(), uri.getHost());
        });
    }

    private static Map<String, String> languageSuffixes(Document doc) {
        Map<String, String> suffixes = new HashMap<>();
        suffixes.put("1", " (Sub)"); // JKAnime's observed Japanese/subtitled language code.
        for (Element option : doc.select("#deflang option[value]")) {
            String label = option.text().toLowerCase(Locale.ROOT);
            if (label.contains("latino")) suffixes.put(option.val(), " (Latino)");
            else if (label.contains("sub") || label.contains("japon")) suffixes.put(option.val(), " (Sub)");
        }
        return suffixes;
    }

    private static String withSuffix(String name, String suffix) {
        if (name.endsWith(" (Sub)") || name.endsWith(" (Latino)")) return name;
        return name + suffix;
    }

    private static String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    private static boolean excluded(String name, String host) {
        String baseName = name.replaceFirst("(?i)\\s*\\((?:sub|latino)\\)\\s*$", "").trim();
        return baseName.equalsIgnoreCase("Mega") || baseName.equalsIgnoreCase("Mediafire")
                || baseName.equalsIgnoreCase("1Fichier") || isHost(host, "mega.nz")
                || isHost(host, "mega.co.nz") || isHost(host, "mega.io")
                || isHost(host, "mediafire.com") || isHost(host, "1fichier.com");
    }

    private static boolean isHost(String host, String domain) {
        String lower = host.toLowerCase(Locale.ROOT);
        return lower.equals(domain) || lower.endsWith("." + domain);
    }

    private static URI httpUri(String url) {
        if (url == null) return null;
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            return ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                    && uri.getHost() != null && uri.getRawUserInfo() == null ? uri : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
