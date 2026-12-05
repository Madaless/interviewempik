package pl.catalog.schema;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class CatalogSchemaTest {

    // Książki(1) > Literatura(2) > Kryminał(3);  Książki(1) > Poradniki(4);  Prasa(5)
    static final long BOOKS = 1, LITERATURE = 2, CRIME = 3, GUIDES = 4, PRESS = 5;
    static final long AUTHOR = 10, PUBLISHER = 11, SERIES = 12, ISSN = 13;

    final CatalogSchema schema = new CatalogSchema(
            List.of(
                    new Category(BOOKS, null, "Książki"),
                    new Category(LITERATURE, BOOKS, "Literatura"),
                    new Category(CRIME, LITERATURE, "Kryminał"),
                    new Category(GUIDES, BOOKS, "Poradniki"),
                    new Category(PRESS, null, "Prasa")),
            List.of(
                    new Attribute(AUTHOR, "author", "Autor", AttributeType.TEXT, true),
                    new Attribute(PUBLISHER, "publisher", "Wydawnictwo", AttributeType.DICTIONARY, false),
                    new Attribute(SERIES, "series", "Seria", AttributeType.TEXT, false),
                    new Attribute(ISSN, "issn", "ISSN", AttributeType.TEXT, false)),
            List.of(
                    new CategoryAttributeBinding(BOOKS, AUTHOR, true),
                    new CategoryAttributeBinding(BOOKS, PUBLISHER, false),
                    // Literature tightens the inherited, optional publisher to required.
                    new CategoryAttributeBinding(LITERATURE, PUBLISHER, true),
                    new CategoryAttributeBinding(CRIME, SERIES, false),
                    new CategoryAttributeBinding(PRESS, ISSN, true)));

    @Test
    void buildsFullPathLabel() {
        assertThat(schema.pathLabel(CRIME)).isEqualTo("Książki > Literatura > Kryminał");
        assertThat(schema.pathLabel(PRESS)).isEqualTo("Prasa");
    }

    @Test
    void subtreeContainsCategoryAndAllDescendants() {
        assertThat(schema.subtreeIds(BOOKS)).containsExactlyInAnyOrder(BOOKS, LITERATURE, CRIME, GUIDES);
        assertThat(schema.subtreeIds(CRIME)).containsExactly(CRIME);
        assertThat(schema.subtreeIds(999)).isEmpty();
    }

    @Test
    void leafInheritsAttributesOfAllAncestorsInRootFirstOrder() {
        assertThat(schema.effectiveAttributes(CRIME))
                .extracting(EffectiveAttribute::attributeId, EffectiveAttribute::required,
                        EffectiveAttribute::definedInCategoryId)
                .containsExactly(
                        tuple(AUTHOR, true, BOOKS),
                        tuple(PUBLISHER, true, BOOKS),   // origin stays the ancestor, requirement tightened below
                        tuple(SERIES, false, CRIME));
    }

    @Test
    void redeclarationOnlyAffectsThatBranch() {
        assertThat(schema.effectiveAttribute(GUIDES, PUBLISHER)).get()
                .extracting(EffectiveAttribute::required).isEqualTo(false);
        assertThat(schema.effectiveAttribute(GUIDES, SERIES)).isEmpty();
    }

    @Test
    void siblingTreesDoNotShareAttributes() {
        assertThat(schema.effectiveAttributes(PRESS)).extracting(EffectiveAttribute::attributeId).containsExactly(ISSN);
    }

    @Test
    void cyclicParentChainDoesNotHang() {
        var cyclic = new CatalogSchema(
                List.of(new Category(1, 2L, "A"), new Category(2, 1L, "B")), List.of(), List.of());

        assertThat(cyclic.path(1)).extracting(Category::id).containsExactly(2L, 1L);
    }
}
