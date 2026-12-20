package app.web;

import java.io.IOException;
import java.util.Locale;

import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import app.service.ClientService;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class ClientPageServlet extends HttpServlet {
    private final ClientService clients;
    private final TemplateEngine templates;

    public ClientPageServlet(ClientService clients, TemplateEngine templates) {
        this.clients = clients;
        this.templates = templates;
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        var model = new Context(Locale.forLanguageTag("ru"));
        model.setVariable("clients", clients.findAll());

        response.setContentType("text/html;charset=UTF-8");
        templates.process("clients", model, response.getWriter());
    }
}
