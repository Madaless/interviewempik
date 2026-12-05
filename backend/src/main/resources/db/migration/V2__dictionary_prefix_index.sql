-- Short autocomplete queries (1-2 characters) cannot use the trigram index, which needs at least 3 characters.
-- They are served as prefix searches instead; text_pattern_ops makes LIKE 'ab%' indexable
-- regardless of the database collation.
CREATE INDEX idx_dictionary_value_prefix ON dictionary_value (attribute_id, value_normalized text_pattern_ops);
