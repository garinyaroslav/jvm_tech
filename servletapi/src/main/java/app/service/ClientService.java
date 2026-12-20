package app.service;

import java.util.List;
import java.util.Optional;

import app.model.Client;

public interface ClientService {
    List<Client> findAll();

    Optional<Client> findById(Long id);

    Client create(Client client);

    Optional<Client> update(Long id, Client client);

    boolean delete(Long id);

    List<Client> analyzeClients();
}
