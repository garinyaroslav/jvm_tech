package app.service;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.regex.Pattern;

import app.dao.ClientDao;
import app.model.Client;

public class ClientServiceImpl implements ClientService {
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");
    private static final long ANALYSIS_DELAY_MS = 1200;

    private final ClientDao dao;

    public ClientServiceImpl(ClientDao dao) {
        this.dao = dao;
    }

    @Override
    public List<Client> findAll() {
        return dao.findAll();
    }

    @Override
    public Optional<Client> findById(Long id) {
        return dao.findById(id);
    }

    @Override
    public Client create(Client client) {
        return dao.save(validate(null, client));
    }

    @Override
    public Optional<Client> update(Long id, Client client) {
        Client validated = validate(id, client);
        try {
            return Optional.of(dao.save(validated));
        } catch (NoSuchElementException e) {
            return Optional.empty();
        }
    }

    @Override
    public boolean delete(Long id) {
        return dao.deleteById(id);
    }

    @Override
    public List<Client> analyzeClients() {
        try {
            Thread.sleep(ANALYSIS_DELAY_MS);
            return dao.findAll();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Анализ клиентов прерван", e);
        }
    }

    private static Client validate(Long id, Client input) {
        if (input == null || input.name() == null || input.name().isBlank()) {
            throw new IllegalArgumentException("Укажите имя клиента");
        }
        String name = input.name().strip();
        String email = input.email() == null ? "" : input.email().strip();
        if (name.length() > 120) {
            throw new IllegalArgumentException("Имя должно содержать не более 120 символов");
        }
        if (email.length() > 254 || !EMAIL.matcher(email).matches()) {
            throw new IllegalArgumentException("Укажите корректный email");
        }
        return new Client(id, name, email);
    }
}
