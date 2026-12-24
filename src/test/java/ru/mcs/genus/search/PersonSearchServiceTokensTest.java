package ru.mcs.genus.search;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PersonSearchServiceTokensTest {

    @Test
    void normalizesCaseYoAndWhitespace() {
        assertEquals(List.of("федор", "орлов"), PersonSearchService.tokens("  Фёдор   ОРЛОВ "));
    }

    @Test
    void emptyAndNullGiveNoTokens() {
        assertEquals(List.of(), PersonSearchService.tokens(""));
        assertEquals(List.of(), PersonSearchService.tokens(null));
    }

    @Test
    void tooManyWordsAreCapped() {
        assertEquals(6, PersonSearchService.tokens("a b c d e f g h").size());
    }

    @Test
    void overlongQueryIsRejected() {
        assertThrows(RuntimeException.class, () -> PersonSearchService.tokens("x".repeat(101)));
    }

    @Test
    void likeSpecialCharactersAreEscaped() {
        assertEquals("100\\%", SearchRepository.escapeLike("100%"));
        assertEquals("a\\_b", SearchRepository.escapeLike("a_b"));
        assertEquals("a\\\\b", SearchRepository.escapeLike("a\\b"));
    }
}
