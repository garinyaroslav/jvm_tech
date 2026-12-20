## Цель работы

Разработать веб-приложение на Jakarta Servlet API со встроенным Eclipse Jetty. Реализовать HTML-страницу, REST API и исследовать параллельную обработку запросов.

## Алгоритм работы

1. `Main` запускает Jetty 12.1, регистрирует сервлеты и фильтр, добавляет три демонстрационные записи.
2. `ClientServiceImpl` проверяет имя и email и обращается к `ClientDao`. В `InMemoryClientDao` записи хранятся в `ConcurrentHashMap`, идентификаторы назначает `AtomicLong`. Данные существуют до остановки сервера.
3. `ClientPageServlet` выводит список через Thymeleaf. `ClientApiServlet` обрабатывает CRUD и использует Jackson для JSON. `HelloServlet` демонстрирует чтение параметра `name`.
4. `LoggingFilter` сохраняет время начала в запросе, увеличивает счётчики в `HttpSession` и `ServletContext`, записывает метод, путь, поток и время завершения.
5. `GET /api/clients/analyze` имитирует анализ с задержкой в 1200 мс. Параллельные запросы обслуживаются потоками Jetty.

### REST API

| Метод | Путь | Результат |
| --- | --- | --- |
| GET | `/api/clients` | `200`, список |
| GET | `/api/clients/{id}` | `200`, клиент или `404` |
| POST | `/api/clients` | `201`, новый клиент и заголовок `Location` |
| PUT | `/api/clients/{id}` | `200`, обновлённый клиент или `404` |
| DELETE | `/api/clients/{id}` | `204` или `404` |
| GET | `/api/clients/analyze` | `200`, список после анализа |
