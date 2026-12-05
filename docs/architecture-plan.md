# Plan architektury: katalog produktów

> Plan spisany przed implementacją i zostawiony bez zmian jako zapis tego, od czego zaczynaliśmy. Stan faktyczny
> opisuje [README](../README.md), a różnice wypisuje sekcja
> [„Odstępstwa od pierwotnego planu”](../README.md#odstępstwa-od-pierwotnego-planu).

## 1. Stos technologiczny

| Warstwa | Wybór | Dlaczego | Rozważane alternatywy |
|---|---|---|---|
| Backend | Java 25 (LTS), Spring Boot 4, Spring MVC | Aktualny LTS i wspierana linia frameworka. Wątki wirtualne bez pinningu na `synchronized` (JEP 491), rekordy, sealed types | Java 21 + Boot 3.5 (linia 3.x bez darmowego wsparcia), Kotlin, Quarkus |
| Dostęp do danych | `NamedParameterJdbcTemplate` + ręczne repozytoria | Dynamiczne filtry, operacje masowe (`unnest`, `COPY`) i pełna kontrola nad SQL. EAV i JPA to typowe źródło N+1 | JPA/Hibernate, Spring Data JDBC, jOOQ (szczegóły niżej) |
| Baza | PostgreSQL 16 | `pg_trgm` do wyszukiwania fragmentu nazwy, częściowe indeksy, `COPY` w generatorze | MySQL, Elasticsearch (zbędny przy tej skali) |
| Migracje | Flyway | Wersjonowany schemat w repo | Liquibase |
| Frontend | Vite, React 19, TypeScript | Szybki dev-loop | Next.js (SSR niepotrzebny w narzędziu wewnętrznym) |
| Stan serwera | TanStack Query | Cache, invalidacja, polling statusu zadania masowego | Redux Toolkit Query, globalny store (niepotrzebny) |
| Stan listy | URL (`useSearchParams`) | Przetrwa odświeżenie i daje link do wysłania koledze **za darmo**, jedno źródło prawdy | localStorage (nie da się go udostępnić) |
| Formularze | react-hook-form + walidacja z backendu | Dynamiczne pola. Backend jest autorytetem, front robi tylko walidację „UX-ową” | Formik |
| UI | Mantine | Gotowa tabela, Combobox z asynchronicznym wyszukiwaniem, modale, powiadomienia | shadcn/ui (więcej ręcznej pracy) |
| Testy | JUnit 5, Testcontainers (prawdziwy Postgres), Vitest + Testing Library | Testy SQL na H2 kłamią | H2, mocki repozytoriów |
| Uruchomienie | `docker compose up`: postgres, backend, frontend (nginx + proxy `/api`) | Jedno polecenie | |

### Dlaczego czysty JDBC, a nie Hibernate

Najtrudniejsze części zadania to zmiana masowa na dziesiątkach tysięcy produktów, dynamiczna lista z filtrami po EAV i generator ładujący miliony wierszy. Żadna z nich nie pasuje do modelu „wczytaj encje → zmień → flush”:

- **Zmiana masowa** przez encje oznacza dziesiątki tysięcy obiektów w persistence context i dirty checking. Szybka wersja to JPQL lub natywny `UPDATE`, który omija persistence context i automatyczne `@Version`, czyli wersję i tak podbija się ręcznie.
- **Wartości atrybutów** jako `@OneToMany` z `orphanRemoval` dają pojedyncze `DELETE`/`INSERT` na element i ryzyko N+1. Bez sekwencji i dodatkowej konfiguracji batching nie działa.
- **Lista** to warunkowo składany SQL (`EXISTS`, `ILIKE` po indeksie trigramowym, ograniczony `count`). W Criteria API jest mniej czytelny i trudniej go weryfikować przez `EXPLAIN`.
- **Generator** i tak używa `COPY`.

JPA zostałoby więc tylko do zapisu pojedynczego produktu. To za mało, żeby płacić kosztem drugiego modelu dostępu do danych (persistence context, lazy loading, cache encji, który zmiana masowa SQL-em by unieważniała).

**Koszt tej decyzji:** optymistyczne blokowanie robimy ręcznie (`UPDATE … WHERE version = :expected`, 0 wierszy daje 409), a row mappery i SQL dla prostego CRUD piszemy sami. Model jest mały (6 tabel), więc to akceptowalne.

**Rozważane alternatywy:**
- *Spring Data JDBC* dla zapisu agregatu produktu: `@Version` za darmo, brak lazy loadingu. Odrzucony, bo przy każdym zapisie usuwa i wstawia wszystkie wartości (przy ~20 bez znaczenia) i dokłada drugi styl repozytoriów.
- *jOOQ*: typowany SQL to świetne dopasowanie, ale generowanie kodu ze schematu komplikuje build. To byłby pierwszy kandydat przy rozroście projektu.
- *Hibernate do zapisu i SQL do reszty*: do obrony, pod warunkiem że zmiana masowa nigdy nie wczytuje encji. Tu odrzucony dla spójności.

Struktura backendu: **pakiety po funkcjonalności** (`category`, `attribute`, `dictionary`, `product`, `bulk`, `common`), a nie po warstwach.

## 2. Model danych

```
category            (id, parent_id → category, name)
attribute           (id, code UNIQUE, name, type TEXT|NUMBER|BOOLEAN|DICTIONARY, multi_valued)
category_attribute  (category_id, attribute_id, required)            -- PK (category_id, attribute_id)
dictionary_value    (id, attribute_id, value, value_normalized)
                    UNIQUE (attribute_id, value_normalized)          -- „brak duplikatów” egzekwuje baza
                    GIN trigram na value_normalized                   -- autocomplete po 50k pozycji
product             (id, ean UNIQUE, name, category_id, status, version, updated_at)
product_attribute_value
                    (product_id, attribute_id, position,
                     text_value, number_value, bool_value, dictionary_value_id → dictionary_value)
                    PK (product_id, attribute_id, position)
                    INDEX (dictionary_value_id, product_id)           -- filtr „wydawnictwo X”
bulk_job            (id, status, attribute_id, payload, selection, total, processed, succeeded, skipped, failed, ...)
bulk_job_issue      (job_id, product_id, reason)                      -- dlaczego produkt pominięto
```

### Kluczowe decyzje modelu

1. **EAV z typowanymi kolumnami zamiast JSONB.** Klucz obcy do `dictionary_value` daje integralność, a filtr po wartości słownikowej to prosty indeks. Typ wartości jest wymuszony kolumną, nie konwencją. JSONB dałby jeden wiersz na produkt (tańszy odczyt formularza), ale bez integralności słownika i z trudniejszą aktualizacją masową. Przy ~4M wierszy EAV z dobrymi indeksami spokojnie wystarcza.
2. **`required` na powiązaniu kategoria–atrybut, nie na atrybucie.** „Autor” może być wymagany w Książkach, a opcjonalny w Prasie. To uogólnienie wymagania „atrybut może być wymagany”.
3. **Dziedziczenie atrybutów liczone w aplikacji.** Drzewo 500 kategorii trzymane jest w pamięci (`CategoryTree`), więc efektywne atrybuty kategorii to suma wzdłuż ścieżki do korzenia. Podobnie „kategoria z podkategoriami” to `category_id = ANY(:subtreeIds)` z indeksem. Kompromis: cache jest per instancja, więc przy wielu instancjach trzeba go invalidować (np. `LISTEN/NOTIFY`). Kategorie nie są edytowane w aplikacji, więc dziś to nie problem.
4. **Kompletność (7/9) liczona przy odczycie, tylko dla bieżącej strony** (50 produktów, jedno zapytanie po wartości). Zawsze jest aktualna i nie wymaga denormalizacji, która rozjeżdżałaby się przy zmianie definicji kategorii. Gdyby trzeba było sortować lub filtrować po kompletności, przejdziemy na kolumnę denormalizowaną.
5. **Unikalność słownika** przez `value_normalized` (trim, collapse spaces, lower). „Znak” i „ znak ” to ten sam wpis. Gwarancję daje constraint w bazie, a wyścig dwóch użytkowników kończy się zwróceniem istniejącej wartości.

## 3. Logika biznesowa: niezmiennik ACTIVE

Reguła „ACTIVE ⇒ komplet wymaganych atrybutów (z dziedziczonymi)” siedzi w **jednym miejscu**: `ProductRules` w domenie. Wołają ją **wszystkie** ścieżki zapisu (formularz, zmiana kategorii, zmiana masowa). Zapis, który by ją złamał:

- **formularz** zwraca 422 z błędami per pole. Nie degradujemy cicho do DRAFT, bo to użytkownik decyduje o publikacji.
- **zmiana masowa** pomija produkt i zapisuje powód w `bulk_job_issue`.

**Zmiana kategorii:** wartości atrybutów, których nowa kategoria nie przewiduje, są **usuwane przy zapisie**. Formularz trzyma je w pamięci do zapisu, więc powrót do poprzedniej kategorii je przywraca, a przed zapisem pokazuje ostrzeżenie „te wartości zostaną usunięte: …”. Alternatywa (ukryte „osierocone” wartości) grozi tym, że nieaktualne dane wypłyną po latach przy kolejnej zmianie kategorii.

**Współbieżna edycja:** optymistyczne blokowanie (`version`). `UPDATE … WHERE id = ? AND version = ?`, a przy 0 wierszy zwracamy 409 z aktualnym stanem. UI pokazuje dialog konfliktu („ktoś zmienił produkt”, różnice, wczytaj nowe albo nadpisz świadomie). Zmiana masowa też podbija `version`, więc konflikt formularz–bulk jest wykrywany tak samo.

**Walidacja:** EAN (8 albo 13 cyfr z sumą kontrolną GS1), typ wartości zgodny z typem atrybutu, jedna wartość dla atrybutu jednowartościowego, wartość słownikowa należąca do słownika *tego* atrybutu, atrybut przewidziany w kategorii. Błędy w formacie RFC 7807 (`ProblemDetail`) z listą błędów per pole, mapowane na pola formularza.

## 4. Lista produktów: wydajność

- Filtry w URL: `?q=&category=&status=&attr=&value=&sort=updatedAt,desc&page=3`.
- `q`: same cyfry dają dopasowanie EAN (prefiks, indeks btree), w pozostałych przypadkach `name ILIKE '%q%'` z indeksem GIN `pg_trgm`.
- Filtr słownikowy: `EXISTS` po indeksie `(dictionary_value_id, product_id)`.
- Sortowanie: indeksy `(updated_at DESC, id)` i `(name, id)`, z `id` jako tie-breakerem dla stabilnej paginacji.
- Paginacja offsetowa z numerami stron, bo tego oczekuje użytkownik. Kompromis: głębokie strony są wolniejsze, alternatywą jest keyset. `count(*)` ograniczony do 10 000, dalej UI pokazuje „10 000+”, bo dokładny count po dużym, filtrowanym zbiorze kosztuje najwięcej.
- Ścieżka kategorii i kompletność dociągane z cache i jednym zapytaniem dla strony, bez N+1.
- Cel: < 200 ms na typowe zapytanie przy 200k produktów. Zweryfikuję `EXPLAIN ANALYZE` i opiszę wyniki w README.

## 5. Zmiana masowa

- `POST /api/bulk-jobs` z wyborem `{ ids: [...] }` albo `{ filter: {...} }` (aktualne filtry listy) oraz `{ attributeId, values }`. Zwraca 202 i id zadania.
- Selekcja po filtrze jest **zamrażana w momencie zlecenia** (lista id), więc operacja dotyczy tego, co użytkownik widział, a nie produktów, które pojawią się w trakcie.
- Wykonanie asynchroniczne w puli wątków aplikacji, w paczkach po 1 000 produktów, każda w osobnej transakcji (`SELECT … FOR UPDATE` → walidacja reguł → set-based `DELETE` + `INSERT … SELECT unnest(...)` → `version + 1`). Postęp zapisywany po każdej paczce.
- Wynik: zmienione / pominięte (np. atrybut nie występuje w kategorii produktu, złamany niezmiennik ACTIVE) / błędy, z próbką powodów. UI odpytuje status, pokazuje pasek postępu i podsumowanie.
- Kompromis: kolejka w procesie. Po restarcie zadania `RUNNING` są oznaczane jako przerwane z liczbą przetworzonych. Następny krok to kolejka (np. tabela + `SKIP LOCKED` dla wielu instancji, albo broker). Spring Batch to tu przerost formy.

## 6. Generator danych

- Uruchamiany przy starcie backendu, jeśli baza jest pusta (profil `seed`, domyślnie włączony w compose). Deterministyczny (`Random(42)`), ładuje dane przez `COPY`, cel < 2 min.
- Rozkłady zbliżone do rzeczywistości: drzewo 500 kategorii o nierównej głębokości (1–6), 300 atrybutów (część wspólna dla korzeni, część specyficzna dla liści), 50 000 wartości w kilku słownikach (np. wydawnictwo 20k, marka 15k) o **rozkładzie Zipfa** (kilku dużych wydawców, długi ogon), ~20 wartości na produkt, mniej więcej 70% ACTIVE (kompletne) i 30% DRAFT (część niekompletnych).

## 7. Frontend: UX

- Lista: pasek filtrów (wyszukiwarka z debounce, drzewo kategorii, status, atrybut i wartość słownikowa z autocomplete), tabela z sortowaniem, zaznaczanie wierszy plus „zaznacz wszystkie N pasujących do filtrów”, paginacja.
- Formularz: pola generowane z efektywnych atrybutów kategorii, pogrupowane na „wymagane” i „opcjonalne”, każde z oznaczeniem pochodzenia („z kategorii Książki”). Combobox słownikowy z wyszukiwaniem po stronie serwera i opcją „+ Dodaj «X»”. Licznik kompletności na żywo, przełącznik ACTIVE zablokowany z podpowiedzią, czego brakuje.
- Stany ładowania, błędów, pusty wynik, dialog konfliktu edycji, ostrzeżenie o niezapisanych zmianach.

## 8. Testy

- **Jednostkowe (domena):** dziedziczenie atrybutów, `ProductRules`, walidacja wartości, EAN, normalizacja słownika.
- **Integracyjne (Testcontainers):** API produktu (tworzenie, edycja, 409 przy konflikcie, 422 przy złamanym niezmienniku, zmiana kategorii), filtry listy, duplikaty w słowniku (także równoległe), zadanie masowe (sukces i pominięcia).
- **Frontend (Vitest):** serializacja stanu listy do URL, dynamiczny formularz (pola wg typów, blokada ACTIVE).
- E2E (Playwright) świadomie pomijam i opiszę to w README jako następny krok.

## 9. Plan etapów (każdy kończy się commitami i przeglądem)

1. Szkielet: repo, compose, Spring Boot, Vite, migracje schematu.
2. Domena i API: kategorie, atrybuty, słowniki, CRUD produktu, reguły i optymistyczne blokowanie, testy.
3. Generator danych i lista z filtrami (wydajność, indeksy, `EXPLAIN`).
4. Frontend: lista z URL-state, formularz dynamiczny, dodawanie wartości słownika, konflikt edycji.
5. Zmiana masowa: backend i UI.
6. Domknięcie: testy frontu, README (decyzje, kompromisy, praca z AI).

## Świadomie pomijane lub upraszczane

- Zarządzanie kategoriami i atrybutami w UI (seed definiuje model). README opisze, co by się działo przy zmianie definicji, np. nowy wymagany atrybut a istniejące produkty ACTIVE.
- Logowanie i uprawnienia (zgodnie z treścią zadania), audyt zmian, i18n.
