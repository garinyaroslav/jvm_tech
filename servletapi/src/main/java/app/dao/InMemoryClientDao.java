package app.dao;

import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import app.model.Client;

public class InMemoryClientDao implements ClientDao {
    private final ConcurrentHashMap<Long, Client> clients = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();

    @Override
    public List<Client> findAll() {
        return clients.values().stream()
                .sorted(Comparator.comparing(Client::id))
                .toList();
    }

    @Override
    public Optional<Client> findById(Long id) {
        return Optional.ofNullable(clients.get(id));
    }

    @Override
    public Client save(Client client) {
        if (client.id() == null) {
            long id = ids.incrementAndGet();
            Client created = new Client(id, client.name(), client.email());
            clients.put(id, created);
            return created;
        }

        Client updated = clients.computeIfPresent(client.id(), (id, current) -> client);
        if (updated == null) {
            throw new NoSuchElementException("Клиент не найден");
        }
        return updated;
    }

    @Override
    public boolean deleteById(Long id) {
        return clients.remove(id) != null;
    }
}
