package com.mmm.sync;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Read-only feeds used by HUD workers, including the Java 8 LiteLoader runtime. */
public enum PublicWebsiteJson {
    UNEARTHED("/api/unearthed/event"),
    SUPPORTER_ROLES("/api/subscriber-roles");

    private final String path;
    PublicWebsiteJson(String path) { this.path = path; }

    public String read() throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL("https://www.mmmaniacs.com" + path).openConnection();
        try {
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(10000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", "application/json");
            int status = connection.getResponseCode();
            if (status != 200) throw new IOException("Public feed returned HTTP " + status);
            try (InputStream in = connection.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    if (out.size() + n > 2 * 1024 * 1024) throw new IOException("Public feed exceeds size limit");
                    out.write(buffer, 0, n);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }
}
