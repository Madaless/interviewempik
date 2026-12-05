# Katalog produktów

Zadanie rekrutacyjne: katalog produktów z drzewem kategorii, dziedziczonymi atrybutami, słownikami i zmianą masową.

> README w budowie. Decyzje architektoniczne: [docs/architecture-plan.md](docs/architecture-plan.md).

## Uruchomienie

```bash
docker compose up --build
```

| Usługa | Adres |
|---|---|
| Aplikacja | http://localhost:3000 |
| API (Swagger UI) | http://localhost:8081/api/docs |
| PostgreSQL | `localhost:5433`, baza/użytkownik/hasło `catalog` |

Porty można zmienić zmiennymi `FRONTEND_PORT`, `BACKEND_PORT`, `POSTGRES_PORT`.

## Rozwój lokalny

```bash
docker compose up -d postgres            # sama baza
cd backend && ./mvnw spring-boot:run     # API na :8080
cd frontend && npm install && npm run dev  # UI na :5173, /api proxowane na :8080
```

## Testy

```bash
cd backend && ./mvnw test     # wymaga działającego Dockera (Testcontainers)
cd frontend && npm test
```
