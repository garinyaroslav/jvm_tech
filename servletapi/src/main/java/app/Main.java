package app;

import java.util.EnumSet;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import app.dao.InMemoryClientDao;
import app.model.Client;
import app.service.ClientService;
import app.service.ClientServiceImpl;
import app.web.ClientApiServlet;
import app.web.ClientPageServlet;
import app.web.LoggingFilter;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;

public class Main {
    public static void main(String[] args) throws Exception {
        ClientService clients = new ClientServiceImpl(new InMemoryClientDao());
        clients.create(new Client(null, "Анна Смирнова", "anna@example.org"));
        clients.create(new Client(null, "Иван Кузнецов", "ivan@example.org"));
        clients.create(new Client(null, "Мария Орлова", "maria@example.org"));

        var resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        resolver.setTemplateMode("HTML");
        var templates = new TemplateEngine();
        templates.setTemplateResolver(resolver);

        var context = new ServletContextHandler("/", ServletContextHandler.SESSIONS);
        context.getServletContext().setAttribute(LoggingFilter.APPLICATION_COUNT, new AtomicInteger());
        context.addEventListener(new HttpSessionListener() {
            @Override
            public void sessionCreated(HttpSessionEvent event) {
                event.getSession().setAttribute(LoggingFilter.SESSION_COUNT, new AtomicInteger());
            }
        });
        context.addFilter(LoggingFilter.class, "/*", EnumSet.of(DispatcherType.REQUEST));
        context.addServlet(new ClientPageServlet(clients, templates), "/clients");
        context.addServlet(new ClientApiServlet(clients), "/api/clients/*");

        var server = new Server();
        var connector = new ServerConnector(server);
        connector.setHost("localhost");
        connector.setPort(8080);
        server.addConnector(connector);
        server.setHandler(context);
        server.setStopAtShutdown(true);
        server.start();
        System.out.println("Server url: http://localhost:8080");
        server.join();
    }
}
