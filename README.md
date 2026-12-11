# Katalog produktów

Katalog produktów z drzewem kategorii o dowolnej głębokości, atrybutami dziedziczonymi przez podkategorie,
dużymi słownikami, listą z filtrami, dynamicznym formularzem i zmianą masową.
Backend: Java 25 + Spring Boot 4 + PostgreSQL 16. Frontend: React 19 + TypeScript.

## Uruchomienie

```bash
docker compose up --build
```

Przy pierwszym starcie backend generuje dane: 200 tys. produktów, 500 kategorii, 300 atrybutów i 50 tys. wartości
słownikowych. Zajmuje to około minuty, a lista jest pusta, dopóki generator nie skończy (postęp widać w logach backendu).
Kolejne starty używają istniejących danych. Dane od nowa (deterministycznie, te same): `docker compose down -v`.

| Usługa | Adres |
|---|---|
| Aplikacja | http://localhost:3000 |
| API (Swagger UI) | http://localhost:8081/api/docs |
| PostgreSQL | `localhost:5433`, baza/użytkownik/hasło `catalog` |

Porty zmienia się zmiennymi `FRONTEND_PORT`, `BACKEND_PORT`, `POSTGRES_PORT`.

### Rozwój lokalny

```bash
docker compose up -d postgres                    # sama baza
cd backend && ./mvnw spring-boot:run             # API na :8080 (wymaga JDK 25)
cd frontend && npm install && npm run dev        # UI na :5173, /api proxowane na :8080
```

Frontend z backendem z compose: `API_URL=http://localhost:8081 npm run dev`.

### Testy

```bash
cd backend && ./mvnw test       # 84 testy, JDK 25 + Docker (Testcontainers, prawdziwy PostgreSQL)
cd frontend && npm test         # 49 testów (Vitest + Testing Library)
```

Bez lokalnego JDK 25: `backend/mvnw-docker.sh test` uruchamia Mavena w kontenerze.

---

## Co jest zrobione

| Wymaganie | Gdzie |
|---|---|
| Lista: nazwa, EAN, pełna ścieżka kategorii, status, kompletność (7/9), data modyfikacji | `ProductListService`, `ProductListPage` |
| Wyszukiwanie po fragmencie nazwy lub EAN, filtry: kategoria z podkategoriami, status, wartość słownikowa | `ProductFilterSql` |
| Sortowanie po nazwie i dacie, paginacja, stan w URL (odświeżenie, link do wysłania) | `listState.ts` |
| Formularz budowany z atrybutów kategorii (z dziedziczonymi) i walidacja | `ProductValidator`, `ProductForm` |
| Dodawanie wartości słownika z poziomu formularza, bez duplikatów | `DictionaryService`, `DictionarySelect` |
| Polityka zmiany kategorii | [niżej](#zmiana-kategorii-produktu) |
| Równoczesna edycja przez dwie osoby | [niżej](#równoczesna-edycja) |
| Zmiana masowa na zaznaczonych albo na wszystkich pasujących do filtrów, z raportem | pakiet `bulk`, `BulkJobPage` |
| Niezmiennik: produkt ACTIVE nigdy nie ma pustego wymaganego atrybutu, także po zmianie masowej | `ProductRules` |
| Generator danych o realistycznych rozkładach | pakiet `seed` |

---

## Architektura

```
przeglądarka ──► nginx (:3000) ──/api──► Spring Boot (:8080) ──► PostgreSQL
                 statyczny SPA            │
                                          ├─ HTTP: listy, formularz, słowniki, zlecenie zmiany masowej
                                          └─ worker w tle: zmiany masowe partiami (polling bazy)
```

Backend jest podzielony **po funkcjonalnościach**, nie po warstwach:

| Pakiet | Odpowiedzialność |
|---|---|
| `schema` | Kategorie i atrybuty jako niemutowalny snapshot w pamięci (`CatalogSchema`): ścieżki, poddrzewa, atrybuty efektywne |
| `dictionary` | Wyszukiwanie w słownikach (50 tys. wartości) i bezpieczne przy wyścigu „pobierz albo utwórz” |
| `product` | Zapis z walidacją i optymistycznym blokowaniem, lista z filtrami, **`ProductRules`** (kompletność i niezmiennik ACTIVE) |
| `bulk` | Zlecanie i wykonywanie zmian masowych |
| `seed` | Generator danych |
| `common` | Błędy API (RFC 7807) |

Frontend: `api/` (klient i hooki TanStack Query), `components/` (pola współdzielone przez formularz i zmianę
masową), `features/products/{list,form}`, `features/bulk`. Logika bez Reacta (stan listy, model formularza,
łączenie zmian, model zmiany masowej) leży w osobnych plikach `*.ts` i ma testy jednostkowe.

### API

| | |
|---|---|
| `GET /api/categories`, `GET /api/categories/{id}/attributes`, `GET /api/attributes` | drzewo kategorii, atrybuty efektywne kategorii |
| `GET /api/products?q&categoryId&status&attributeId&dictionaryValueId&sort&page&size` | lista |
| `GET`, `POST /api/products`, `PUT /api/products/{id}` | produkt; `PUT` wymaga `version` |
| `GET`, `POST /api/attributes/{id}/dictionary-values`, `GET …/{valueId}` | słownik: wyszukiwanie, dodanie, odczyt |
| `POST /api/bulk-changes`, `GET /api/bulk-changes/{id}`, `GET …/{id}/skipped` | zmiana masowa: zlecenie (202), postęp, pominięte |

Błędy mają format RFC 7807 ze stałym `code` (`VALIDATION_FAILED` 422, `VERSION_CONFLICT` 409, `NOT_FOUND` 404,
`INTERNAL_ERROR` 500), listą `errors[{field, message}]` mapowaną na pola formularza (np. zajęty EAN to błąd pola
`ean`, pilnowany też unikalnym indeksem) i, przy konflikcie, aktualnym stanem zasobu.

---

## Model danych

```
category                (id, parent_id, name)                   UNIQUE (parent_id, name)
attribute               (id, code, name, type, multi_valued)     type: TEXT | NUMBER | BOOLEAN | DICTIONARY
category_attribute      (category_id, attribute_id, required)
dictionary_value        (id, attribute_id, value, value_normalized)   UNIQUE (attribute_id, value_normalized)
product                 (id, ean UNIQUE, name, category_id, status, version, created_at, updated_at)
product_attribute_value (product_id, attribute_id, position,
                         text_value | number_value | bool_value | dictionary_value_id)   CHECK: dokładnie jedna
bulk_job, bulk_job_item zmiany masowe i wynik dla każdego produktu
```

Pełny schemat z indeksami: [`V1__catalog_schema.sql`](backend/src/main/resources/db/migration/V1__catalog_schema.sql),
[`V4__bulk_change.sql`](backend/src/main/resources/db/migration/V4__bulk_change.sql).

---

## Decyzje i alternatywy

### Czysty JDBC zamiast JPA/Hibernate

Najtrudniejsze części zadania, czyli zmiana masowa na dziesiątkach tysięcy produktów, lista z dynamicznymi
filtrami po EAV i generator ładujący 4 mln wierszy, nie pasują do schematu „wczytaj encje, zmień, flush”.
Szybka zmiana masowa w JPA to i tak natywny SQL obok persistence context (i ręczne `@Version`), a wartości jako
`@OneToMany` grożą N+1 i zapisem wiersz po wierszu. JPA zostałoby tylko do zapisu pojedynczego produktu.
`NamedParameterJdbcTemplate` daje pełną kontrolę nad SQL, który da się sprawdzić `EXPLAIN`.
**Koszt:** ręczne mapowanie i optymistyczne blokowanie (`UPDATE … WHERE version = :expected`). Przy 8 tabelach jest
akceptowalny. **Alternatywy:** jOOQ (typowany SQL, pierwszy wybór przy rozroście projektu, kosztem generowania kodu
w buildzie) i Spring Data JDBC (prosty agregat, ale drugi styl dostępu do danych). Szerzej:
[docs/architecture-plan.md](docs/architecture-plan.md#dlaczego-czysty-jdbc-a-nie-hibernate).

### EAV z typowanymi kolumnami zamiast JSONB

Każda wartość to wiersz z jedną z czterech typowanych kolumn (CHECK pilnuje, że dokładnie jedną). Wartość
słownikowa to klucz obcy, więc nie da się zapisać nieistniejącej wartości, a filtr „produkty wydawnictwa X” korzysta
z indeksu `(dictionary_value_id, product_id)`. Atrybut wielowartościowy to kilka wierszy z `position`.
**Alternatywa:** JSONB na produkcie daje tańszy odczyt formularza (jeden wiersz), ale bez integralności słowników,
z trudniejszym filtrem i aktualizacją masową. Przy ~4 mln wierszy EAV z dobrymi indeksami wystarcza z zapasem.

### Definicja katalogu w pamięci

Kategorie i atrybuty, czyli kilkaset wierszy, które rzadko się zmieniają, są wczytywane do niemutowalnego snapshotu
`CatalogSchema`. Atrybuty efektywne kategorii (własne plus wszystkich przodków), ścieżka „A > B > C” i poddrzewo
dla filtra są liczone raz, a nie rekurencyjnym CTE w każdym zapytaniu. Gdy atrybut jest zadeklarowany na kilku
poziomach, wymagalność łączy się przez OR (podkategoria może zaostrzyć wymaganie, ale nie poluzować).
**Kompromis:** cache jest per instancja. Dziś definicji nie zmienia się w aplikacji, więc to nie problem. Przy
edycji kategorii z wielu instancji trzeba go unieważniać (np. `LISTEN/NOTIFY`).

### `required` na powiązaniu kategoria–atrybut

„Autor” może być wymagany w Książkach i opcjonalny w Prasie. To uogólnienie zdania „atrybut może być wymagany”,
które nic nie kosztuje.

### Jedno miejsce reguły ACTIVE

`ProductRules` liczy kompletność i rozstrzyga, czy produkt spełnia swój status. Korzystają z niej lista (kolumna
7/9), walidacja zapisu z formularza i każdy produkt zmiany masowej. Frontend liczy to samo na żywo (licznik
kompletności, blokada przełącznika „Aktywny”), ale decyduje serwer. Zapis z formularza łamiący regułę dostaje 422
z błędem przy każdym brakującym polu: produkt nie jest po cichu cofany do szkicu, bo o publikacji decyduje
człowiek. Zmiana masowa pomija taki produkt i podaje powód.

### Zmiana kategorii produktu

Wartości atrybutów, których nowa kategoria nie przewiduje, są **usuwane przy zapisie**. Wcześniej:

- formularz trzyma je w pamięci, więc powrót do poprzedniej kategorii przed zapisem je przywraca;
- przed zapisem użytkownik widzi listę „te wartości zostaną usunięte” i musi to potwierdzić;
- API odrzuca (422) wartości atrybutów spoza kategorii, zamiast je po cichu ignorować, bo klient wysyłający
  takie pole ma błąd.

**Alternatywa:** zachowywać „osierocone” wartości w ukryciu. Odrzucona, bo nieaktualne dane wypływałyby
nieoczekiwanie przy kolejnej zmianie kategorii, a lista i filtry musiałyby je odróżniać.
Jeśli nowa kategoria wymaga atrybutów, których produkt nie ma, a produkt jest aktywny, zapis zwraca 422 (reguła
wyżej). Trzeba je uzupełnić albo zmienić status na szkic.

### Równoczesna edycja

Optymistyczne blokowanie: każdy produkt ma `version`, `PUT` musi ją podać, a zapis to
`UPDATE … WHERE id = ? AND version = ?`. Przy nieaktualnej wersji API zwraca 409 z **aktualnym stanem** produktu.
Formularz pokazuje wtedy obok siebie „ich zmiany” i „twoje zmiany” i proponuje:

- **połączenie** (3-way merge względem wersji, od której zaczęła się edycja): na stan zapisany przez drugą osobę
  nakładane są tylko pola zmienione przez tego użytkownika, więc nic, czego nie dotknął, nie zostanie cofnięte.
  Pola zmienione przez obie strony są wyróżnione. Wynik trafia do formularza do sprawdzenia, a nie prosto do bazy;
- **odrzucenie własnych zmian** i wczytanie zapisanej wersji.

Zmiana masowa również podbija wersję, więc formularz otwarty przed nią dostaje ten sam konflikt i niczego nie
nadpisze. **Alternatywy:** blokada pesymistyczna („produkt edytuje Anna”) wymaga wygasania blokad i zostawia
osierocone blokady. „Ostatni wygrywa” gubi dane.

### Słowniki bez duplikatów

Unikalność egzekwuje baza: `UNIQUE (attribute_id, value_normalized)`, gdzie normalizacja to NFC, zwinięte
białe znaki i małe litery. „Znak”, „ znak ” i „ZNAK” to ta sama wartość. Dodanie to
`INSERT … ON CONFLICT DO NOTHING` i odczyt istniejącej, więc dwie osoby dodające tę samą wartość naraz dostaną ten
sam wpis (test z 16 równoległymi żądaniami). API zwraca 201 dla nowej wartości i 200 dla istniejącej, a UI
informuje, że wybrano istniejącą. 50 tys. wartości nigdy nie trafia do przeglądarki: lista podpowiedzi jest
wyszukiwana na serwerze (prefiks dla 1–2 znaków, fragment przez indeks trigramowy od 3).

### Lista: wydajność

Każdy filtr jest dobrany pod indeks (`ProductFilterSql`):

- same cyfry to prefiks EAN (`text_pattern_ops`), inny tekst to `ILIKE` po indeksie trigramowym;
- kategoria to poddrzewo z pamięci i `IN (…)`;
- wartość słownikowa to semi-join `EXISTS`;
- sortowanie korzysta z indeksów `(updated_at, id)` i `(name, id)`, z `id` jako rozstrzygnięciem dla stabilnej paginacji;
- kompletność i ścieżka są liczone tylko dla 50 produktów strony, jednym zapytaniem.

Typowe zapytania przy 200 tys. produktów trwają 15–75 ms. `EXPLAIN ANALYZE` znalazł jeden zły plan (wyszukiwanie
plus sortowanie po nazwie, 265 ms) i poprawka sprowadziła go do 14 ms. Pomiary, plany i świadome kompromisy:
[docs/performance.md](docs/performance.md).

### Stan listy w URL

URL jest jedynym źródłem prawdy o filtrach, sortowaniu i stronie: stan przetrwa odświeżenie i można go wysłać
jako link, a przycisk „wstecz” działa zgodnie z oczekiwaniem. Ręcznie popsuty link wraca do wartości domyślnych,
a nie wywraca strony. Zmiana filtra cofa na stronę 1. Zaznaczenie wierszy celowo nie trafia do URL, bo to krok
akcji, a nie widok.

### Zmiana masowa

1. **Zlecenie** (`POST /api/bulk-changes`, 202): atrybut i wartości są walidowane raz, tym samym walidatorem co
   formularz. Selekcja to albo zaznaczone id (do 10 tys.), albo **filtry listy**, czyli ten sam `ProductFilterSql`,
   więc „wszystkie pasujące” znaczy dokładnie to, co widać na liście. Przeglądarka nie musi znać 27 tys. id.
2. **Zamrożenie selekcji:** pasujące produkty są zapisywane w `bulk_job_item` w chwili zlecenia, jednym
   `INSERT … SELECT`. Zmiana obejmuje to, co użytkownik widział, a nie produkty, które zaczęły pasować w trakcie.
3. **Wykonanie w tle**, partiami po 1000, każda w osobnej transakcji: blokada wierszy (`FOR UPDATE`, zawsze
   w kolejności id, więc bez zakleszczeń z formularzem), decyzja dla każdego produktu przez `ProductRules`,
   set-based zapis wartości, podbicie wersji, zapis wyniku. Produkt edytowany w formularzu czeka najwyżej na
   jedną partię.
4. **Wynik dla każdego produktu:** zmieniony, bez zmian (miał już tę wartość, więc wersja nie rośnie)
   albo pominięty z powodem: kategoria nie ma atrybutu albo aktywny produkt straciłby wymagany atrybut.
   UI pokazuje postęp, liczniki, powody i listę pominiętych z linkami.
5. **Odporność:** stan jest w bazie, nie w pamięci. Worker zbiera zadania przez `FOR UPDATE SKIP LOCKED`, więc
   kilka instancji nie weźmie tego samego zadania. Zadanie, którego worker zamilkł (brak sygnału życia przez
   2 minuty), przejmuje inny i kontynuuje od pierwszego produktu bez wyniku. Zrobione partie zostają zrobione.

Wydajność: 27 tys. produktów w 6 s (ok. 4 500/s), czyli 200 tys. w niecałą minutę.
**Alternatywy:** jedno wielkie `UPDATE` jest szybsze, ale trzyma blokady na całej selekcji, nie raportuje
postępu i trudno w nim stosować regułę dla każdego produktu. Kolejka zewnętrzna (RabbitMQ, Kafka) to przy tej
skali dodatkowa infrastruktura bez zysku: tabela z `SKIP LOCKED` daje te same gwarancje. Spring Batch to
przerost formy.

### Generator danych

Działa przy starcie, gdy baza jest pusta. Jest deterministyczny (każdy produkt ma własne ziarno, więc wynik nie
zależy od kolejności) i ładuje dane przez `COPY` w jednej transakcji, a indeksy powstają raz. Rozkłady:

- drzewo o nierównej głębokości 1–6;
- 300 atrybutów, w tym wspólne dla gałęzi i specyficzne dla liści;
- słowniki o rozkładzie Zipfa: kilka dużych marek i wydawnictw oraz długi ogon;
- około 19 wartości na produkt (p10 = 12, p90 = 28);
- około 73% produktów aktywnych i kompletnych, reszta to szkice, część niekompletna.

Szczegóły: [docs/performance.md](docs/performance.md#generator).

---

## Testy

- **Backend (84):** testy integracyjne API na prawdziwym PostgreSQL (Testcontainers), bo SQL na H2 kłamie: inne
  indeksy, brak `pg_trgm`, inne zachowanie `ON CONFLICT`. Obejmują:
  - tworzenie i edycję produktu, 409 przy nieaktualnej wersji, 422 przy złamanej regule ACTIVE, zmianę kategorii;
  - każdy filtr listy i sortowanie;
  - słowniki, w tym wyścig 16 równoległych dodań;
  - zmianę masową: pominięcia z powodem, zamrożenie selekcji, „bez zmian”, przejęcie zadania po martwym workerze,
    konflikt z formularzem.

  Zmiana masowa w testach działa na partiach po 2 produkty, więc kilka produktów to już kilka partii.
  Do tego testy jednostkowe dziedziczenia atrybutów, walidatora, EAN i normalizacji słownika.
- **Frontend (49):** logika bez Reacta, czyli serializacja stanu listy do URL (z popsutymi linkami), walidacja
  i budowanie żądania formularza, łączenie zmian przy konflikcie, model zmiany masowej. Do tego testy komponentów
  na podstawionym API: formularz (pola z kategorii, blokada zapisu aktywnego produktu z pustym wymaganym polem,
  ostrzeżenie i potwierdzenie przed usunięciem wartości spoza kategorii, wysłanie wersji, okno konfliktu po 409)
  oraz samo okno konfliktu.

**CI** (GitHub Actions, [`ci.yml`](.github/workflows/ci.yml)) przy każdym pushu uruchamia testy backendu na JDK 25
z prawdziwym PostgreSQL, lint, testy i build frontendu oraz build obrazów Dockera.

Brakuje testów E2E (Playwright). Przepływy przetestowałem ręcznie w przeglądarce na pełnych danych: lista i link,
formularz, konflikt i łączenie, zmiana kategorii, zmiana masowa.

---

## Uproszczenia i ograniczenia

- **Brak edycji kategorii i atrybutów w UI.** Model definiuje generator. Otwarta kwestia na przyszłość: co ma się
  stać z aktywnymi produktami, gdy kategoria dostanie nowy wymagany atrybut. Propozycja: taka zmiana nie
  modyfikuje produktów, tylko pokazuje listę aktywnych, które przestałyby spełniać regułę, i pozwala je masowo
  cofnąć do szkicu albo uzupełnić zmianą masową, której reguła już tego pilnuje.
- **Brak usuwania produktów.** Zmiana masowa obsługuje jednak produkt usunięty w trakcie (pomija go z powodem).
- **Zmiana masowa umie tylko „ustaw” i „wyczyść”.** Dla atrybutów wielowartościowych „ustaw” zastępuje wszystkie
  wartości. Brakuje „dodaj do istniejących” i zmiany statusu masowo.
- **Brak logowania, uprawnień, audytu zmian i historii zmian masowych w UI.** Zadanie widać pod jego adresem
  `/bulk-changes/{id}`, ale nie ma listy zadań.
- **Wyszukiwanie 1–2 znaków** nie ma indeksu (`pg_trgm` potrzebuje 3) i trwa około 100 ms przez liczenie wyników.
- **Paginacja offsetowa:** głębokie strony (np. 3000.) trwają około 120 ms. Numery stron są wymaganiem, a nikt nie
  przegląda strony 3000.
- **Lista nie odświeża się sama**, gdy ktoś inny coś zmieni. Odświeża się po każdej akcji i zmianie widoku.

## Następne kroki

1. Edycja definicji katalogu z obsługą wpływu na aktywne produkty (wyżej) i unieważnianiem cache między
   instancjami (`LISTEN/NOTIFY`).
2. Testy E2E (Playwright) dla trzech głównych przepływów: lista z linkiem, edycja z konfliktem, zmiana masowa.
3. Zmiana masowa: „dodaj wartość” dla atrybutów wielowartościowych, zmiana statusu, lista ostatnich zadań,
   anulowanie trwającego zadania i podgląd przed uruchomieniem („412 produktów zostanie pominiętych, bo…”).
4. Audyt zmian (kto, co, kiedy) i z nim uprawnienia.
5. Przy większym wolumenie: paginacja kursorowa (keyset), przybliżony licznik wyników, osobny indeks dla
   krótkich zapytań, a przy wyszukiwaniu pełnotekstowym z odmianą słów Elasticsearch albo `tsvector`.
6. jOOQ zamiast ręcznego SQL, gdy model urośnie.

## Odstępstwa od pierwotnego planu

Plan powstał przed implementacją ([docs/architecture-plan.md](docs/architecture-plan.md)) i w trzech miejscach
zmienił się po drodze:

- **Licznik wyników nie jest ograniczony** („10 000+”). Pomiar pokazał, że dokładny `count(*)` kosztuje około
  20 ms, a dokładna liczba jest potrzebna przy zmianie masowej („zmienisz 16 822 produkty”).
- **Zmiana masowa nie działa w puli wątków w procesie**, tylko przez worker odpytujący tabelę z `SKIP LOCKED`.
  Daje to wznawianie po restarcie i obsługę wielu instancji bez dodatkowego kosztu, a plan odkładał to na później.
- **Wynik zapisywany jest dla każdego produktu** (`bulk_job_item`), a nie tylko jako lista problemów. Te same
  wiersze służą do zamrożenia selekcji, wznawiania i raportu.
- Drobniejsze: kategorie i atrybuty to jeden pakiet `schema` (jeden snapshot zamiast dwóch modułów), a parametry
  URL listy nazywają się tak jak w API (`categoryId`, `dictionaryValueId`), więc link mapuje się na zapytanie 1:1.

## Praca z AI

Projekt powstał z Claude Code (model Claude Opus) jako asystentem, w sześciu etapach. Każdy kończył się commitami
i przeglądem przed przejściem dalej:

1. szkielet;
2. domena i API;
3. generator i lista;
4. interfejs;
5. zmiana masowa;
6. README.

Plan architektury AI przygotowało na początku, a decyzje w nim przeszły przegląd. Dwie z nich zapadły w dyskusji:
czysty JDBC po porównaniu z Hibernate i Java 25 zamiast pierwotnie proponowanej 21.

**Co AI robiło:** pisało kod i testy, uruchamiało je (Maven w kontenerze z JDK 25, Testcontainers), mierzyło
zapytania przez `EXPLAIN ANALYZE` i sprawdzało każdy przepływ w przeglądarce na pełnych danych: klikanie,
zrzuty ekranu, symulowanie drugiego użytkownika przez API.

**Gdzie się myliło i jak to wyszło na jaw:**

- **Testy:** zgubiona spacja w składanym SQL (`TRUEAND EXISTS`) dawała 500 przy filtrze słownikowym. Złapały to
  testy integracyjne.
- **Weryfikacja wyników:** wcześniej AI zaraportowało czas tego zapytania jako „11 ms”, choć zmierzyło szybką
  odpowiedź z błędem. Pomiar trzeba było poprawić. Lekcja: wynik pomiaru sprawdzać razem ze statusem odpowiedzi.
- **`EXPLAIN`, nie intuicja:** zapytanie „wyszukaj i sortuj po nazwie” trwało 265 ms, bo planer zakładał równy
  rozkład pasujących nazw. Poprawka jest warunkowa, bo przy częstych frazach pierwotny plan jest lepszy.
- **Przeglądarka, a nie same testy:**
  - kategoria z udostępnionego linku pokazywała się jako „2” zamiast nazwy;
  - błąd pola nie znikał po jego poprawieniu.

  Wszystkie testy jednostkowe przy tych błędach przechodziły. Podobny błąd w zmianie masowej (odznaczenie wiersza
  w trybie „wszystkie pasujące” czyściło całe zaznaczenie) wyszedł przy przeglądzie własnego kodu.
- **Pierwsza wersja generatora** dawała 16 wartości na produkt zamiast ~20 i ścieżki typu „Długopisy > Długopisy”.
  Znalazło to sprawdzenie statystyk wygenerowanych danych, a nie test.
- **Nowe wersje bibliotek** (Spring Boot 4, Mantine 9, Testcontainers 2) miały API inne niż to, które AI pamiętało.
  Każdą zmianę trzeba było sprawdzić kompilacją, a nie wiedzą.

**Wniosek:** AI przyspiesza pisanie kodu i testów, a najwięcej wartości dało tam, gdzie miało możliwość
samodzielnej weryfikacji: testy na prawdziwej bazie, `EXPLAIN`, przeglądarka. Twierdzenia bez pokrycia w pomiarze
były najsłabszym punktem. Decyzje o kompromisach (co upraszczamy, jaka polityka zmiany kategorii) przechodziły
przez człowieka.
