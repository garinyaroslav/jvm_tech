package app.web;

import static jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST;
import static jakarta.servlet.http.HttpServletResponse.SC_CREATED;
import static jakarta.servlet.http.HttpServletResponse.SC_METHOD_NOT_ALLOWED;
import static jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND;
import static jakarta.servlet.http.HttpServletResponse.SC_NO_CONTENT;
import static jakarta.servlet.http.HttpServletResponse.SC_OK;
import static jakarta.servlet.http.HttpServletResponse.SC_SERVICE_UNAVAILABLE;
import static jakarta.servlet.http.HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import app.model.Client;
import app.service.ClientService;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class ClientApiServlet extends HttpServlet {
    private final ClientService clients;
    private final ObjectMapper json = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    public ClientApiServlet(ClientService clients) {
        this.clients = clients;
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (isCollection(request)) {
            writeJson(response, SC_OK, clients.findAll());
            return;
        }
        if ("/analyze".equals(request.getPathInfo())) {
            try {
                writeJson(response, SC_OK, clients.analyzeClients());
            } catch (IllegalStateException e) {
                if (e.getCause() instanceof InterruptedException) {
                    error(response, SC_SERVICE_UNAVAILABLE, "Анализ прерван");
                } else {
                    throw e;
                }
            }
            return;
        }
        Long id = readId(request, response);
        if (id == null)
            return;

        var client = clients.findById(id);
        if (client.isPresent()) {
            writeJson(response, SC_OK, client.get());
        } else {
            error(response, SC_NOT_FOUND, "Клиент не найден");
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!isCollection(request)) {
            methodNotAllowed(response, "/analyze".equals(request.getPathInfo())
                    ? "GET, HEAD, OPTIONS"
                    : "GET, HEAD, PUT, DELETE, OPTIONS");
            return;
        }
        if (!requireJson(request, response))
            return;

        try {
            Client created = clients.create(readClient(request));
            response.setHeader("Location", request.getContextPath() + "/api/clients/" + created.id());
            writeJson(response, SC_CREATED, created);
        } catch (IllegalArgumentException e) {
            error(response, SC_BAD_REQUEST, e.getMessage());
        }
    }

    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Long id = readWritableId(request, response);
        if (id == null || !requireJson(request, response))
            return;

        try {
            var updated = clients.update(id, readClient(request));
            if (updated.isPresent()) {
                writeJson(response, SC_OK, updated.get());
            } else {
                error(response, SC_NOT_FOUND, "Клиент не найден");
            }
        } catch (IllegalArgumentException e) {
            error(response, SC_BAD_REQUEST, e.getMessage());
        }
    }

    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Long id = readWritableId(request, response);
        if (id == null)
            return;
        if (clients.delete(id)) {
            response.setStatus(SC_NO_CONTENT);
        } else {
            error(response, SC_NOT_FOUND, "Клиент не найден");
        }
    }

    private Long readWritableId(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (isCollection(request) || "/analyze".equals(request.getPathInfo())) {
            methodNotAllowed(response, isCollection(request)
                    ? "GET, HEAD, POST, OPTIONS"
                    : "GET, HEAD, OPTIONS");
            return null;
        }
        return readId(request, response);
    }

    private Long readId(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String path = request.getPathInfo();
        if (path == null || path.length() < 2 || path.indexOf('/', 1) >= 0) {
            error(response, SC_NOT_FOUND, "Маршрут не найден");
            return null;
        }
        try {
            long id = Long.parseLong(path.substring(1));
            if (id > 0)
                return id;
        } catch (NumberFormatException ignored) {
        }

        error(response, SC_BAD_REQUEST, "ID должен быть положительным целым числом");
        return null;
    }

    private static boolean isCollection(HttpServletRequest request) {
        return request.getPathInfo() == null || "/".equals(request.getPathInfo());
    }

    private boolean requireJson(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String contentType = request.getContentType();
        if (contentType != null && contentType.split(";", 2)[0].strip()
                .toLowerCase(Locale.ROOT).equals("application/json")) {
            return true;
        }
        error(response, SC_UNSUPPORTED_MEDIA_TYPE, "Ожидается Content-Type: application/json");
        return false;
    }

    private Client readClient(HttpServletRequest request) throws IOException {
        try {
            return json.readValue(request.getInputStream(), Client.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Некорректный JSON");
        }
    }

    private void methodNotAllowed(HttpServletResponse response, String allow) throws IOException {
        response.setHeader("Allow", allow);
        error(response, SC_METHOD_NOT_ALLOWED, "Метод не поддерживается для этого маршрута");
    }

    private void error(HttpServletResponse response, int status, String message) throws IOException {
        writeJson(response, status, Map.of("error", message));
    }

    private void writeJson(HttpServletResponse response, int status, Object data) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        json.writeValue(response.getWriter(), data);
    }
}
