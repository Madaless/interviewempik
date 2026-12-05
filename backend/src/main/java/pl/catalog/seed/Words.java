package pl.catalog.seed;

import java.util.List;
import java.util.random.RandomGenerator;

/** Word lists and name builders for synthetic, Polish-looking catalog data. */
final class Words {

    static final List<String> ROOT_CATEGORIES = List.of(
            "Książki", "Elektronika", "Odzież", "Dom i ogród", "Sport i turystyka", "Zabawki",
            "Zdrowie i uroda", "Motoryzacja", "Muzyka", "Filmy", "Biuro i papiernictwo", "Zwierzęta");

    static final List<String> CATEGORY_NOUNS = List.of(
            "Akcesoria", "Literatura", "Kryminał", "Poradniki", "Komputery", "Laptopy", "Telefony", "Audio",
            "Oświetlenie", "Meble", "Dekoracje", "Narzędzia", "Ogród", "Kuchnia", "Łazienka", "Rowery",
            "Bieganie", "Turystyka", "Klocki", "Lalki", "Gry", "Puzzle", "Kosmetyki", "Perfumy", "Suplementy",
            "Opony", "Części", "Płyty", "Instrumenty", "Seriale", "Dokumenty", "Zeszyty", "Długopisy",
            "Karma", "Zabawki", "Obuwie", "Kurtki", "Koszule", "Spodnie", "Bielizna", "Zegarki", "Biżuteria",
            "Fantastyka", "Romans", "Historia", "Nauka", "Dla dzieci", "Komiksy", "Albumy", "Podręczniki",
            "Monitory", "Drukarki", "Kable", "Ładowarki", "Głośniki", "Słuchawki", "Aparaty", "Drony",
            "Namioty", "Plecaki", "Śpiwory", "Rolki", "Narty", "Fitness", "Pływanie", "Wędkarstwo");

    static final List<String> PRODUCT_NOUNS = List.of(
            "Lampa", "Książka", "Kubek", "Plecak", "Kurtka", "Słuchawki", "Głośnik", "Zegarek", "Krzesło",
            "Stolik", "Rower", "Namiot", "Klocki", "Puzzle", "Krem", "Szampon", "Opona", "Płyta", "Gitara",
            "Zeszyt", "Długopis", "Karma", "Smycz", "Koszulka", "Buty", "Torba", "Telefon", "Laptop",
            "Monitor", "Kabel", "Ładowarka", "Drukarka", "Kamera", "Patelnia", "Garnek", "Poduszka", "Koc",
            "Ręcznik", "Wiertarka", "Młotek", "Piłka", "Hantle", "Mata", "Okulary", "Portfel", "Pasek");

    static final List<String> FIRST_NAMES = List.of(
            "Anna", "Jan", "Maria", "Piotr", "Katarzyna", "Tomasz", "Agnieszka", "Paweł", "Magdalena", "Michał",
            "Joanna", "Krzysztof", "Ewa", "Andrzej", "Zofia", "Marek", "Olga", "Wojciech", "Hanna", "Jakub");

    static final List<String> LAST_NAMES = List.of(
            "Nowak", "Kowalski", "Wiśniewska", "Wójcik", "Kowalczyk", "Kamińska", "Lewandowski", "Zielińska",
            "Szymański", "Woźniak", "Dąbrowska", "Kozłowski", "Jankowska", "Mazur", "Kwiatkowski", "Krawczyk",
            "Piotrowska", "Grabowski", "Nowakowska", "Pawłowski", "Michalska", "Król", "Wieczorek", "Jabłoński");

    static final List<String> COLORS = List.of(
            "Czarny", "Biały", "Szary", "Grafitowy", "Srebrny", "Złoty", "Czerwony", "Bordowy", "Różowy",
            "Pomarańczowy", "Żółty", "Beżowy", "Brązowy", "Zielony", "Oliwkowy", "Miętowy", "Niebieski",
            "Granatowy", "Błękitny", "Turkusowy", "Fioletowy", "Liliowy", "Kremowy", "Ecru", "Wielokolorowy");

    static final List<String> SIZES = List.of(
            "XXS", "XS", "S", "M", "L", "XL", "XXL", "3XL", "34", "36", "38", "40", "42", "44", "46", "48",
            "Uniwersalny", "Dziecięcy 104", "Dziecięcy 116", "Dziecięcy 128", "Dziecięcy 140");

    static final List<String> LANGUAGES = List.of(
            "polski", "angielski", "niemiecki", "francuski", "hiszpański", "włoski", "czeski", "słowacki",
            "ukraiński", "rosyjski", "szwedzki", "norweski", "duński", "niderlandzki", "portugalski",
            "japoński", "chiński", "koreański", "węgierski", "litewski");

    static final List<String> MATERIALS = List.of(
            "Bawełna", "Poliester", "Wełna", "Len", "Jedwab", "Skóra naturalna", "Ekoskóra", "Drewno",
            "Drewno dębowe", "Sklejka", "Metal", "Stal nierdzewna", "Aluminium", "Szkło", "Ceramika",
            "Porcelana", "Plastik", "Silikon", "Guma", "Kamień", "Bambus", "Rattan", "Wiskoza", "Akryl");

    /** Attribute names for generic attributes; a number is appended when a name is reused. */
    static final List<String> ATTRIBUTE_NAMES = List.of(
            "Waga", "Wysokość", "Szerokość", "Głębokość", "Pojemność", "Moc", "Napięcie", "Gwarancja",
            "Kraj produkcji", "Model", "Kolekcja", "Seria", "Wiek dziecka", "Liczba elementów", "Wodoodporność",
            "Typ złącza", "Rozdzielczość", "Przekątna", "Czas pracy", "Pojemność baterii", "Klasa energetyczna",
            "Sezon", "Krój", "Wzór", "Fason", "Rodzaj zapięcia", "Oprawa", "Rok wydania",
            "Tłumacz", "Ilustrator", "Wydanie", "Nośnik", "Czas trwania", "Reżyser", "Wykonawca", "Gatunek",
            "Format", "Gramatura", "Rozmiar opakowania", "Składniki", "Przeznaczenie", "Typ skóry", "Zapach",
            "Średnica", "Długość", "Typ montażu", "Certyfikat", "Normy", "Zestaw zawiera");

    private static final List<String> SYLLABLES = List.of(
            "ka", "lo", "mi", "ra", "to", "ven", "dor", "sa", "ni", "pol", "tek", "ma", "ri", "zen", "bor",
            "lex", "tor", "vi", "no", "sta", "gra", "fi", "kor", "mar", "tes", "lu", "do", "ber", "wi", "ko",
            "nar", "pe", "ro", "sil", "ta", "us", "va", "le", "mo", "zo");

    private Words() {
    }

    static <T> T pick(List<T> list, RandomGenerator random) {
        return list.get(random.nextInt(list.size()));
    }

    /** A pronounceable made-up word, e.g. "Kalimor", used for brands, publishers and product lines. */
    static String brandWord(RandomGenerator random) {
        int syllables = 2 + random.nextInt(2);
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < syllables; i++) {
            word.append(pick(SYLLABLES, random));
        }
        return Character.toUpperCase(word.charAt(0)) + word.substring(1);
    }

    static String personName(RandomGenerator random) {
        return pick(FIRST_NAMES, random) + " " + pick(LAST_NAMES, random);
    }
}
