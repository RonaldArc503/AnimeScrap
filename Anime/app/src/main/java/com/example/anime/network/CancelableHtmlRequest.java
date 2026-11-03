package com.example.anime.network;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import okhttp3.Cookie;
import okhttp3.CookieJar;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.jsoup.Connection;
import org.jsoup.HttpStatusException;
import org.jsoup.Jsoup;
import org.jsoup.UnsupportedMimeTypeException;
import org.jsoup.nodes.Document;
import org.jsoup.parser.Parser;

/** GET transport for scoped extractors; Jsoup remains responsible for HTML parsing. */
final class CancelableHtmlRequest {
    private static final OkHttpClient CLIENT = new OkHttpClient();

    static Document get(Connection connection, boolean humanPolicy) throws IOException {
        Connection.Request input = connection.request();
        if (input.method() != Connection.Method.GET || !input.data().isEmpty()) {
            throw new IOException("Cancelable HTML transport requires a GET without form data");
        }
        Request.Builder request = new Request.Builder().url(input.url());
        for (Map.Entry<String, String> header : input.headers().entrySet()) {
            // Let OkHttp negotiate and decompress gzip, as Jsoup normally does.
            if (!"Accept-Encoding".equalsIgnoreCase(header.getKey())) request.header(header.getKey(), header.getValue());
        }
        Cookies cookies = new Cookies();
        for (Map.Entry<String, String> cookie : input.cookies().entrySet()) {
            cookies.values.add(new Cookie.Builder().name(cookie.getKey()).value(cookie.getValue())
                    .hostOnlyDomain(input.url().getHost()).build());
        }
        OkHttpClient client = CLIENT.newBuilder().cookieJar(cookies)
                .connectTimeout(input.timeout(), TimeUnit.MILLISECONDS)
                .readTimeout(input.timeout(), TimeUnit.MILLISECONDS)
                .followRedirects(input.followRedirects()).followSslRedirects(input.followRedirects()).build();
        try (Response response = humanPolicy ? HumanRequestExecutor.executeOkHttp(client, request.build())
                : CancelableNetworkTask.execute(client.newCall(request.build()))) {
            CancelableNetworkTask.checkCanceled();
            String url = response.request().url().toString();
            if (!input.ignoreHttpErrors() && response.code() >= 400) {
                throw new HttpStatusException("HTTP error fetching URL", response.code(), url);
            }
            String type = response.header("Content-Type", "");
            if (!input.ignoreContentType() && !type.isEmpty()
                    && !type.toLowerCase(java.util.Locale.ROOT).matches("(?:text/.*|application/(?:[\\w.+-]*\\+)?xml)(?:;.*)?")) {
                throw new UnsupportedMimeTypeException("Unhandled content type", type, url);
            }
            if (response.body() == null) throw new IOException("Empty HTTP response");
            okio.BufferedSource source = response.body().source();
            int limit = input.maxBodySize();
            byte[] bytes;
            if (limit > 0) {
                source.request(limit);
                bytes = source.readByteArray(Math.min(limit, source.getBuffer().size()));
            } else bytes = source.readByteArray();
            CancelableNetworkTask.checkCanceled();
            Charset charset = response.body().contentType() == null ? null : response.body().contentType().charset(null);
            Parser parser = type.toLowerCase(java.util.Locale.ROOT).contains("xml") ? Parser.xmlParser() : input.parser();
            return Jsoup.parse(new ByteArrayInputStream(bytes), charset == null ? null : charset.name(), url, parser);
        }
    }

    private static final class Cookies implements CookieJar {
        final List<Cookie> values = new ArrayList<>();
        @Override public void saveFromResponse(HttpUrl url, List<Cookie> received) {
            for (Cookie cookie : received) {
                values.removeIf(old -> old.name().equals(cookie.name()) && old.domain().equals(cookie.domain())
                        && old.path().equals(cookie.path()));
                values.add(cookie);
            }
        }
        @Override public List<Cookie> loadForRequest(HttpUrl url) {
            List<Cookie> matching = new ArrayList<>();
            for (Cookie cookie : values) if (cookie.expiresAt() > System.currentTimeMillis() && cookie.matches(url)) matching.add(cookie);
            return matching;
        }
    }
}
