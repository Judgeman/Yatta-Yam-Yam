package com.nameapp.service.menuimport;

import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.*;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;

/**
 * Downloads a restaurant's web page or PDF menu. Only public http(s) addresses are
 * fetched: the server must not be usable to look into the network it runs in
 * (localhost, private and link-local ranges are refused, also after redirects).
 */
@Component
public class WebPageFetcher {

    static final int MAX_BYTES = 20 * 1024 * 1024;
    private static final int MAX_REDIRECTS = 5;
    private static final String USER_AGENT =
            "Mozilla/5.0 (compatible; YattaYamYam/1.0; menu import)";

    private final HttpClient client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(10))
            .proxy(ProxySelector.getDefault())
            .build();

    /** A downloaded page or file. */
    public static class Page {
        private final String url;
        private final String contentType;
        private final byte[] body;

        Page(String url, String contentType, byte[] body) {
            this.url = url;
            this.contentType = contentType;
            this.body = body;
        }

        /** Final address after redirects. */
        public String getUrl() { return url; }
        /** Media type without parameters, lower case ("text/html"), or "" if unknown. */
        public String getContentType() { return contentType; }
        public byte[] getBody() { return body; }
    }

    public Page fetch(String address) {
        URI uri = parse(address);
        for (int redirects = 0; ; redirects++) {
            checkPublic(uri);
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(20))
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/pdf,image/*;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "de,en;q=0.8")
                    .GET()
                    .build();
            HttpResponse<InputStream> response;
            try {
                response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            } catch (IOException e) {
                throw new MenuImportException("The website could not be loaded (" + describe(e) + ").", e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new MenuImportException("Loading the website was interrupted.", e);
            }

            int status = response.statusCode();
            if (status >= 300 && status < 400) {
                closeQuietly(response.body());
                String location = response.headers().firstValue("Location").orElse(null);
                if (location == null || redirects >= MAX_REDIRECTS) {
                    throw new MenuImportException("The website redirects too often or to nowhere.");
                }
                uri = parse(uri.resolve(location.trim()).toString());
                continue;
            }
            if (status >= 400) {
                closeQuietly(response.body());
                throw new MenuImportException("The website answered with error " + status + ".");
            }

            String contentType = response.headers().firstValue("Content-Type").orElse("")
                    .split(";")[0].trim().toLowerCase(Locale.ROOT);
            return new Page(uri.toString(), contentType, readLimited(response.body()));
        }
    }

    private static URI parse(String address) {
        String trimmed = address == null ? "" : address.trim();
        if (trimmed.matches("^[a-zA-Z][a-zA-Z0-9+.-]*://.*") && !trimmed.matches("(?i)^https?://.*")) {
            throw new MenuImportException("Only http and https addresses can be loaded.");
        }
        if (!trimmed.matches("(?i)^https?://.*")) trimmed = "https://" + trimmed;
        try {
            URI uri = new URI(trimmed).normalize();
            if (uri.getHost() == null || uri.getHost().isBlank()) throw new URISyntaxException(trimmed, "no host");
            return uri;
        } catch (URISyntaxException e) {
            throw new MenuImportException("That doesn't look like a web address.");
        }
    }

    private static void checkPublic(URI uri) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new MenuImportException("Only http and https addresses can be loaded.");
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(uri.getHost());
        } catch (UnknownHostException e) {
            throw new MenuImportException("The website " + uri.getHost() + " could not be found.");
        }
        for (InetAddress address : addresses) {
            if (!isPublic(address)) {
                throw new MenuImportException("Addresses in a local or private network can't be loaded.");
            }
        }
    }

    static boolean isPublic(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        byte[] b = address.getAddress();
        if (b.length == 4) {
            int first = b[0] & 0xff;
            int second = b[1] & 0xff;
            if (first == 0) return false;                                   // 0.0.0.0/8
            if (first == 100 && second >= 64 && second <= 127) return false; // carrier-grade NAT
            if (first == 198 && (second == 18 || second == 19)) return false; // benchmarking
            if (first >= 224) return false;                                 // multicast, reserved
        } else if (b.length == 16) {
            if ((b[0] & 0xfe) == 0xfc) return false;                        // unique local fc00::/7
            boolean mapped = true;                                          // ::ffff:a.b.c.d
            for (int i = 0; i < 10; i++) if (b[i] != 0) mapped = false;
            if (mapped && (b[10] & 0xff) == 0xff && (b[11] & 0xff) == 0xff) {
                try {
                    return isPublic(InetAddress.getByAddress(new byte[]{b[12], b[13], b[14], b[15]}));
                } catch (UnknownHostException e) {
                    return false;
                }
            }
        }
        return true;
    }

    private static byte[] readLimited(InputStream in) {
        try (in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16 * 1024];
            int total = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > MAX_BYTES) {
                    throw new MenuImportException("The page is larger than 20 MB.");
                }
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new MenuImportException("The website could not be loaded (" + describe(e) + ").", e);
        }
    }

    private static String describe(IOException e) {
        if (e instanceof java.net.http.HttpTimeoutException) return "no answer in time";
        if (e instanceof java.net.ConnectException) return "no connection";
        return e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
    }

    private static void closeQuietly(InputStream in) {
        try {
            in.close();
        } catch (IOException ignored) {
        }
    }
}
