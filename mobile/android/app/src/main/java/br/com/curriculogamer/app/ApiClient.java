package br.com.curriculogamer.app;

import android.net.Uri;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

final class ApiClient {
    private static final String SITE = "https://curriculogamer.com.br";
    private static final String API = SITE + "/api/mobile/v1";

    static final class HttpError extends IOException {
        final int status;

        HttpError(int status) {
            super(status == 404
                ? "Este recurso ainda não está disponível no servidor."
                : "O servidor retornou HTTP " + status + ".");
            this.status = status;
        }
    }

    Uri loginUrl(String client, String state, String challenge) {
        return Uri.parse(SITE + "/app/android/autorizar").buildUpon()
            .appendQueryParameter("client", client)
            .appendQueryParameter("state", state)
            .appendQueryParameter("challenge", challenge)
            .build();
    }

    String catalogPath(String query, boolean subtitles, boolean dubbed, int page) {
        Uri.Builder path = Uri.parse("/catalogo").buildUpon()
            .appendQueryParameter("page", Integer.toString(page));
        if (!query.isEmpty()) path.appendQueryParameter("q", query);
        if (subtitles) path.appendQueryParameter("sub", "1");
        if (dubbed) path.appendQueryParameter("dub", "1");
        return path.toString();
    }

    JSONObject get(String path, String token) throws IOException, JSONException {
        return request("GET", path, token, null);
    }

    JSONObject request(String method, String path, String token, JSONObject payload)
        throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(API + path).openConnection();
        try {
            connection.setRequestMethod(method);
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(16000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", "application/json");
            if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token);
            if (payload != null) {
                byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(bytes);
                }
            }

            int status = connection.getResponseCode();
            if (status != 200) throw new HttpError(status);
            String type = connection.getContentType();
            if (type == null || !type.startsWith("application/json")) {
                throw new IOException("O catálogo não recebeu dados em JSON.");
            }

            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (data.size() + count > 4 * 1024 * 1024) {
                        throw new IOException("A resposta do servidor excedeu o tamanho esperado.");
                    }
                    data.write(buffer, 0, count);
                }
                return new JSONObject(data.toString(StandardCharsets.UTF_8.name()));
            }
        } finally {
            connection.disconnect();
        }
    }
}
