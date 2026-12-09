package br.com.curriculogamer.app;

import android.net.Uri;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

final class ApiClient {
    private static final String SITE = "https://curriculogamer.com.br";
    private static final String API = SITE + "/api/mobile/v1";
    private volatile String siteVersion;

    static final class HttpError extends IOException {
        final int status;
        final JSONObject errors;

        HttpError(int status) {
            this(status, null, null);
        }

        HttpError(int status, String detail, JSONObject errors) {
            super(detail != null && !detail.isEmpty() ? detail : defaultMessage(status));
            this.status = status;
            this.errors = errors == null ? new JSONObject() : errors;
        }

        /** Primeira mensagem de validação de um campo, ou vazio. */
        String field(String name) {
            org.json.JSONArray list = errors.optJSONArray(name);
            return list == null || list.length() == 0 ? "" : list.optString(0, "");
        }

        private static String defaultMessage(int status) {
            return switch (status) {
                case 403 -> "Sua conta não tem permissão para esta ação.";
                case 404 -> "Este recurso ainda não está disponível no servidor.";
                case 419, 401 -> "Sua sessão expirou. Entre novamente.";
                case 422 -> "Revise os dados informados.";
                case 429 -> "Muitas tentativas seguidas. Aguarde um instante.";
                default -> "O servidor retornou HTTP " + status + ".";
            };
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

    JSONObject comments(int gameId, int page) throws IOException, JSONException {
        HttpURLConnection connection = connect(SITE + "/jogos/" + gameId + "/comentarios?page=" + page, "GET");
        try {
            return new JSONObject(new String(jsonBody(connection), StandardCharsets.UTF_8));
        } finally {
            connection.disconnect();
        }
    }

    JSONObject siteSettings() throws IOException, JSONException {
        return publicPage("/", "Home/Index", "site").getJSONObject("site");
    }

    JSONObject chronology(int userId, int chronologyId) throws IOException, JSONException {
        return publicPage("/curriculo/" + userId + "/cronologias/" + chronologyId, "Chronologies/Show",
            "chronology,progress,steps,subject");
    }

    JSONObject catalog(String path) throws IOException, JSONException {
        try {
            return get(path, null);
        } catch (HttpError error) {
            if (error.status != 404) throw error;
        }

        String query = URI.create(path).getRawQuery();
        String version = siteVersion;
        if (version == null) version = refreshSiteVersion();
        try {
            return publishedPage("/?" + query, "Home/Index", "games", version).getJSONObject("games");
        } catch (HttpError error) {
            if (error.status != 409) throw error;
            return publishedPage("/?" + query, "Home/Index", "games", refreshSiteVersion()).getJSONObject("games");
        }
    }

    void checkLogin(String destination) throws IOException {
        HttpURLConnection connection = connect(destination, "GET");
        try {
            connection.setRequestProperty("Accept", "text/html");
            int status = connection.getResponseCode();
            String location = connection.getHeaderField("Location");
            if (status == 302 && location != null) {
                URL redirect = new URL(connection.getURL(), location);
                if (connection.getURL().getHost().equals(redirect.getHost())
                    && "https".equals(redirect.getProtocol())
                    && "/auth/redirect/google".equals(redirect.getPath())) return;
            }
            if (status >= 400) throw new HttpError(status);
            throw new IOException("O servidor não confirmou o endereço de autorização.");
        } finally {
            connection.disconnect();
        }
    }

    JSONObject request(String method, String path, String token, JSONObject payload)
        throws IOException, JSONException {
        HttpURLConnection connection = connect(API + path, method);
        try {
            if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token);
            // Alguns servidores recusam POST/PUT sem corpo; envia um objeto vazio.
            if (payload == null && ("POST".equals(method) || "PUT".equals(method))) payload = new JSONObject();
            if (payload != null) {
                byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(bytes);
                }
            }

            return new JSONObject(new String(jsonBody(connection), StandardCharsets.UTF_8));
        } finally {
            connection.disconnect();
        }
    }

    private JSONObject publicPage(String path, String component, String fields) throws IOException, JSONException {
        String version = siteVersion;
        if (version == null) version = refreshSiteVersion();
        try {
            return publishedPage(path, component, fields, version);
        } catch (HttpError error) {
            if (error.status != 409) throw error;
            return publishedPage(path, component, fields, refreshSiteVersion());
        }
    }

    private JSONObject publishedPage(String path, String component, String fields, String version)
        throws IOException, JSONException {
        HttpURLConnection connection = connect(SITE + path, "GET");
        try {
            connection.setRequestProperty("X-Inertia", "true");
            connection.setRequestProperty("X-Inertia-Version", version);
            connection.setRequestProperty("X-Inertia-Partial-Component", component);
            connection.setRequestProperty("X-Inertia-Partial-Data", fields);
            JSONObject data = new JSONObject(new String(jsonBody(connection), StandardCharsets.UTF_8));
            return data.getJSONObject("props");
        } finally {
            connection.disconnect();
        }
    }

    private String refreshSiteVersion() throws IOException {
        HttpURLConnection connection = connect(SITE + "/build/manifest.json", "GET");
        try {
            connection.setRequestProperty("Cache-Control", "no-cache");
            byte[] hash = MessageDigest.getInstance("MD5").digest(jsonBody(connection));
            StringBuilder version = new StringBuilder(32);
            for (byte value : hash) version.append(String.format(Locale.ROOT, "%02x", value & 0xff));
            siteVersion = version.toString();
            return siteVersion;
        } catch (NoSuchAlgorithmException error) {
            throw new IOException("Não foi possível verificar a versão do catálogo.", error);
        } finally {
            connection.disconnect();
        }
    }

    private HttpURLConnection connect(String address, String method) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(30000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept", "application/json");
        return connection;
    }

    private HttpError failure(HttpURLConnection connection, int status) {
        String type = connection.getContentType();
        if (type == null || !type.startsWith("application/json")) return new HttpError(status);
        try (InputStream input = connection.getErrorStream()) {
            if (input == null) return new HttpError(status);
            byte[] bytes = readLimited(input, 256 * 1024);
            JSONObject body = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            String message = body.optString("message", "");
            JSONObject errors = body.optJSONObject("errors");
            // Mensagens técnicas do framework não ajudam no app.
            if (message.startsWith("SQLSTATE") || message.equals("Server Error")) message = "";
            if (errors != null && errors.length() > 0) {
                org.json.JSONArray first = errors.optJSONArray(errors.keys().next());
                if (first != null && first.length() > 0) message = first.optString(0, message);
            }
            return new HttpError(status, message, errors);
        } catch (IOException | JSONException | RuntimeException unreadable) {
            return new HttpError(status);
        }
    }

    private static byte[] readLimited(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (data.size() + count > limit) {
                throw new IOException("A resposta do servidor excedeu o tamanho esperado.");
            }
            data.write(buffer, 0, count);
        }
        return data.toByteArray();
    }

    private byte[] jsonBody(HttpURLConnection connection) throws IOException {
        int status = connection.getResponseCode();
        if (status != 200) throw failure(connection, status);
        String type = connection.getContentType();
        if (type == null || !type.startsWith("application/json")) {
            throw new IOException("O servidor não retornou dados em JSON.");
        }
        try (InputStream input = connection.getInputStream()) {
            return readLimited(input, 4 * 1024 * 1024);
        }
    }
}
