-- Core catalog schema. Design notes: docs/architecture-plan.md, section 2.

CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Category tree (adjacency list). The tree is small (~500 nodes) and cached in the application,
-- so subtree and path resolution happen in memory, not via recursive SQL.
CREATE TABLE category (
    id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    parent_id BIGINT REFERENCES category (id),
    name      VARCHAR(200) NOT NULL,
    CONSTRAINT uq_category_sibling_name UNIQUE NULLS NOT DISTINCT (parent_id, name)
);
CREATE INDEX idx_category_parent ON category (parent_id);

CREATE TABLE attribute (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code         VARCHAR(100) NOT NULL UNIQUE,
    name         VARCHAR(200) NOT NULL,
    type         VARCHAR(20)  NOT NULL CHECK (type IN ('TEXT', 'NUMBER', 'BOOLEAN', 'DICTIONARY')),
    multi_valued BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT chk_boolean_single_valued CHECK (NOT (type = 'BOOLEAN' AND multi_valued))
);

-- Attributes a category defines; they apply to the category and all of its descendants.
-- "required" lives on the binding so the same attribute can be required in one branch
-- and optional in another.
CREATE TABLE category_attribute (
    category_id  BIGINT  NOT NULL REFERENCES category (id),
    attribute_id BIGINT  NOT NULL REFERENCES attribute (id),
    required     BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (category_id, attribute_id)
);
CREATE INDEX idx_category_attribute_attribute ON category_attribute (attribute_id);

-- Allowed values of a DICTIONARY attribute. Uniqueness is enforced on a normalized form
-- (trimmed, collapsed whitespace, lower-cased) so "Znak" and " znak " cannot coexist.
CREATE TABLE dictionary_value (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    attribute_id     BIGINT       NOT NULL REFERENCES attribute (id),
    value            VARCHAR(300) NOT NULL,
    value_normalized VARCHAR(300) NOT NULL,
    CONSTRAINT uq_dictionary_value UNIQUE (attribute_id, value_normalized)
);
-- Autocomplete over tens of thousands of values ("contains" search).
CREATE INDEX idx_dictionary_value_trgm ON dictionary_value USING gin (value_normalized gin_trgm_ops);

CREATE TABLE product (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ean         VARCHAR(13)  NOT NULL,
    -- Polish collation so that sorting by name puts "Ł" after "L", not after "Z".
    name        VARCHAR(300) COLLATE "pl-x-icu" NOT NULL,
    category_id BIGINT       NOT NULL REFERENCES category (id),
    status      VARCHAR(10)  NOT NULL CHECK (status IN ('DRAFT', 'ACTIVE')),
    -- Optimistic locking: every write does UPDATE ... WHERE version = :expected.
    version     BIGINT       NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_product_ean UNIQUE (ean),
    CONSTRAINT chk_product_ean_format CHECK (ean ~ '^([0-9]{8}|[0-9]{13})$')
);
CREATE INDEX idx_product_category ON product (category_id);
-- Sort indexes; id is the tie-breaker that keeps pagination stable.
CREATE INDEX idx_product_updated_at ON product (updated_at DESC, id DESC);
CREATE INDEX idx_product_name ON product (name, id);
-- "Name contains" search.
CREATE INDEX idx_product_name_trgm ON product USING gin (name gin_trgm_ops);
-- EAN prefix search (LIKE '590%'); the unique index cannot serve LIKE under a non-C collation.
CREATE INDEX idx_product_ean_prefix ON product (ean text_pattern_ops);

-- Attribute values (typed EAV). Exactly one typed column is set per row;
-- multi-valued attributes use several rows distinguished by position.
CREATE TABLE product_attribute_value (
    product_id          BIGINT   NOT NULL REFERENCES product (id) ON DELETE CASCADE,
    attribute_id        BIGINT   NOT NULL REFERENCES attribute (id),
    position            SMALLINT NOT NULL DEFAULT 0,
    text_value          TEXT,
    number_value        NUMERIC,
    bool_value          BOOLEAN,
    dictionary_value_id BIGINT REFERENCES dictionary_value (id),
    PRIMARY KEY (product_id, attribute_id, position),
    CONSTRAINT chk_exactly_one_value
        CHECK (num_nonnulls(text_value, number_value, bool_value, dictionary_value_id) = 1)
);
-- Filter "all products of publisher X" and FK lookups on dictionary_value.
CREATE INDEX idx_pav_dictionary_value ON product_attribute_value (dictionary_value_id, product_id)
    WHERE dictionary_value_id IS NOT NULL;
