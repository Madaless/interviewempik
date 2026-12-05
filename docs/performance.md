# Wydajność listy produktów

Pomiary na danych z generatora: 200 000 produktów, 500 kategorii, 300 atrybutów, 50 000 wartości słownikowych,
~3,9 mln wartości atrybutów (średnio ~19-20 na produkt). PostgreSQL 16 w Dockerze na laptopie. Rozgrzana baza,
czas całego żądania HTTP (strona 50 produktów + `count(*)` + kompletność), mierzony `curl` bezpośrednio na backendzie.

| Zapytanie | Wyników | Czas |
|---|---:|---:|
| bez filtrów, najnowsze | 200 000 | 38 ms |
| bez filtrów, po nazwie | 200 000 | 49 ms |
| `status=DRAFT` | 55 150 | 34 ms |
| `q=lampa` (fragment nazwy) | 4 274 | 30 ms |
| `q=zegarek`, po nazwie | 4 364 | 42 ms (przed poprawką ~300 ms, niżej) |
| `q=590700` (prefiks EAN) | 127 | 20 ms |
| kategoria z podkategoriami, po nazwie | 27 059 | 16 ms |
| najpopularniejsza marka | 16 822 | 44 ms |
| marka + DRAFT, po nazwie | 3 590 | 73 ms |
| wydawnictwo + kategoria „Książki” | 919 | 25 ms |
| `q=ka` (2 znaki, bez indeksu trigramowego) | 57 112 | 107 ms |
| strona 3000 (OFFSET 150 000) | 200 000 | 123 ms |

## Co pokazał `EXPLAIN ANALYZE`

- **Domyślna lista** to Index Only Scan po `(updated_at DESC, id DESC)`: 0,1 ms, bez sortowania.
- **Filtr słownikowy** to Nested Loop Semi Join: idzie indeksem daty i dla każdego produktu sprawdza indeks
  `(dictionary_value_id, product_id)`. Dla najpopularniejszej marki to 4,5 ms.
- **Prefiks EAN** to Index Scan po `ean text_pattern_ops`. Domyślny unikalny indeks nie obsługuje `LIKE` przy kolacji innej niż C.
- **`count(*)` całej tabeli** to równoległy Index Only Scan, ~20 ms. Dlatego **nie ograniczam licznika** (np. „10 000+”),
  mimo że plan to zakładał. Przy tym wolumenie dokładna liczba jest tania, a potrzebna przy zmianie masowej
  („zmienisz 16 822 produkty”). Przy wolumenie liczonym w milionach to byłby pierwszy kandydat do zmiany.

## Znaleziony i poprawiony problem: wyszukiwanie + sortowanie po nazwie

`q=zegarek&sort=name,asc` trwało **265 ms** w samej bazie. Planer wybierał indeks `(name, id)` i filtrował
w kolejności alfabetycznej, zakładając, że pasujące produkty są równo rozłożone. Tymczasem nazwy z tym samym słowem
leżą obok siebie (wszystkie „Zegarek …” są pod „Z”), więc skanował prawie całą tabelę. Statystyki tej korelacji
nie widzą.

Poprawka (`ProductListRepository.findPage`): przy wyszukiwaniu tekstowym od 3 znaków **i** sortowaniu po nazwie
najpierw wybieram dopasowania indeksem trigramowym (CTE `MATERIALIZED`), a potem sortuję tylko je: **14 ms**.
Poprawka jest warunkowa, bo przy bardzo częstych fragmentach (np. 38 tys. dopasowań) zwykły plan jest szybszy
(1 ms zamiast 69 ms), a przy krótszych zapytaniach indeks trigramowy nie działa w ogóle.

## Świadomie zaakceptowane

- **Wyszukiwanie 1–2 znaków** robi sekwencyjny skan przy liczeniu wyników (~100 ms). `pg_trgm` potrzebuje 3 znaków.
  Alternatywa to minimalna długość zapytania w UI albo osobny indeks na prefiksy słów.
- **Głębokie strony** (OFFSET 150 000) to ~120 ms. Paginacja z numerami stron jest wymaganiem, a nikt nie przegląda
  strony 3000. Gdyby było trzeba: paginacja kursorowa (keyset) po `(updated_at, id)`.

## Generator

Pełny wolumen ładuje się przez `COPY` w ~90 s (w jednej transakcji, razem z budową indeksów). Rozkład:

- drzewo kategorii o głębokości 1–6: 12 / 86 / 165 / 141 / 76 / 20 kategorii na poziom;
- ~73% produktów ACTIVE;
- wartości na produkt: p10 = 12, mediana 19, p90 = 28;
- słowniki o rozkładzie Zipfa: najpopularniejsza marka ma ~8% produktów, a większość z 20 tys. wydawnictw występuje rzadko.

## Zmiana masowa

Ten sam zestaw danych, backend w Dockerze. Ustawienie atrybutu „Marka” wszystkim produktom kategorii
„Elektronika” z podkategoriami (27 059 produktów, partie po 1000):

| Etap | Czas |
|---|---:|
| zlecenie: walidacja + zamrożenie selekcji (`INSERT … SELECT` z filtrem listy) | 0,7 s |
| przetwarzanie, pierwsza wersja (wynik każdego produktu osobnym `UPDATE` w batchu) | ~15 s |
| przetwarzanie po zmianie (jeden `UPDATE … WHERE product_id IN (…)` na rodzaj wyniku, najwyżej 5 na partię) | ~6 s (z czekaniem do 1 s na worker) |

Daje to ok. 4 500 produktów na sekundę, czyli pełne 200 tys. w niecałą minutę. Partia trzyma blokady
na 1000 wierszach przez ok. 200 ms, więc zapis z formularza czeka na nią najwyżej tyle.
