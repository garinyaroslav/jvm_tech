package app.dao;

import java.util.List;
import java.util.Optional;

import app.model.Client;

public interface ClientDao {
    List<Client> findAll();

    Optional<Client> findById(Long id);

    Client save(Client client);

    boolean deleteById(Long id);
}
